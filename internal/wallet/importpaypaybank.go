package wallet

import (
	"bytes"
	"crypto/sha256"
	"encoding/csv"
	"encoding/hex"
	"errors"
	"io"
	"slices"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"golang.org/x/text/encoding/japanese"
	"golang.org/x/text/width"
)

// PayPay Bank's statement (PayPay銀行 → 入出金明細 → CSV): one row per
// movement of money in the account, oldest first, in Shift_JIS.
//
//	"操作日(年)","操作日(月)","操作日(日)","操作時刻(時)","操作時刻(分)","操作時刻(秒)","取引順番号","摘要","お支払金額","お預り金額","残高","メモ"
//	"2026","11","2","19","10","5","0000101","振込 ＰＡＹＰＡＹ","","3000","3000",""
//	"2026","11","3","12","5","40","0000201","PayPay チャージ","1000","","3500",""
//
// Unlike MUFG's, each row has its time to the second, split over six
// columns, and 摘要 is all the text there is. Each row has an amount paid
// out or one paid in, and 残高, the balance after it (verifyMUFGBalances).
//
// The account is mostly money to and from PayPay: PayPay チャージ charges
// the PayPay balance from it, and 振込 ＰＡＹＰＡＹ or 振込 PayPay残高連携
// is money sent from the PayPay balance to it. Those are transfers, matched
// to the ones RudWallet has already, such as a withdrawal read from
// PayPay's notification, so neither side is counted twice.
// PAYPAYシヨウケン is money to or from PayPay証券, an investment account.
// Everything else is recorded by the shared statementBank import.

// payPayBankKeyPrefix starts the import_key of each imported row.
const payPayBankKeyPrefix = "ppb:"

// payPayBankRulePrefix marks what a PayPay Bank import remembers in
// source_rules (account for a role) and payee_rules (category for a payee).
const payPayBankRulePrefix = "paypaybank-csv:"

// PayPaySecurities is the role of the user's PayPay証券 account.
const PayPaySecurities = "paypay-securities"

var statementPayPayBank = statementBank{
	source: SourcePayPayBank, name: "PayPay Bank", keyPrefix: payPayBankKeyPrefix, rulePrefix: payPayBankRulePrefix,
	roles: []string{MUFGBank, MUFGPayPay, PayPaySecurities}, bankName: "PayPay Bank",
	bankWords: []string{"PayPay銀行", "PayPay Bank", "ペイペイ銀行", "ジャパンネット"},
	read:      readPayPayBank, classify: classifyPayPayBank,
}

var payPayBankHeader = []string{
	"操作日(年)", "操作日(月)", "操作日(日)", "操作時刻(時)", "操作時刻(分)", "操作時刻(秒)", "摘要", "お支払金額", "お預り金額", "残高",
}

// readPayPayBank reads a statement: Shift_JIS as PayPay Bank sends it, or
// UTF-8 if it was converted. Rows come oldest first, and their balances
// must add up.
func readPayPayBank(data []byte) ([]mufgRow, error) {
	data = bytes.TrimPrefix(data, []byte("\xEF\xBB\xBF"))
	if !utf8.Valid(data) {
		var err error
		if data, err = japanese.ShiftJIS.NewDecoder().Bytes(data); err != nil {
			return nil, invalid("the file is neither Shift_JIS nor UTF-8 text")
		}
	}
	r := csv.NewReader(bytes.NewReader(data))
	r.FieldsPerRecord = -1
	header, err := r.Read()
	if err != nil {
		return nil, invalid("the file is empty or not a CSV file")
	}
	col := map[string]int{}
	for i, h := range header {
		col[width.Fold.String(strings.TrimSpace(h))] = i
	}
	for _, need := range payPayBankHeader {
		if _, ok := col[need]; !ok {
			return nil, invalid("this doesn't look like a PayPay Bank statement (入出金明細): no %s column", need)
		}
	}
	// raw is a cell as written; get, with its widths folded, to read.
	raw := func(rec []string, name string) string {
		if i, ok := col[name]; ok && i < len(rec) {
			return strings.TrimSpace(rec[i])
		}
		return ""
	}
	get := func(rec []string, name string) string { return width.Fold.String(raw(rec, name)) }

	var rows []mufgRow
	for line := 2; ; line++ {
		rec, err := r.Read()
		if errors.Is(err, io.EOF) {
			break
		}
		if err != nil {
			return nil, invalid("line %d: unreadable row", line)
		}
		if len(rec) == 1 && strings.TrimSpace(rec[0]) == "" {
			continue
		}
		var n [6]int
		for i, name := range payPayBankHeader[:6] {
			if n[i], err = strconv.Atoi(get(rec, name)); err != nil {
				return nil, invalid("line %d: date or time %q not understood", line, get(rec, name))
			}
		}
		at := time.Date(n[0], time.Month(n[1]), n[2], n[3], n[4], n[5], 0, jst)
		if at.Year() != n[0] || int(at.Month()) != n[1] || at.Day() != n[2] || n[3] > 23 || n[4] > 59 || n[5] > 59 {
			return nil, invalid("line %d: no such date and time", line)
		}
		row := mufgRow{
			line: line, day: time.Date(n[0], time.Month(n[1]), n[2], 0, 0, 0, 0, jst), at: at,
			summary: raw(rec, "摘要"), memo: raw(rec, "メモ"),
		}
		var errs [3]error
		row.out, errs[0] = yen(get(rec, "お支払金額"))
		row.in, errs[1] = yen(get(rec, "お預り金額"))
		row.balance, errs[2] = signedYen(get(rec, "残高"))
		if errs[0] != nil || errs[1] != nil || errs[2] != nil {
			return nil, invalid("line %d: amount not understood", line)
		}
		if row.out == 0 && row.in == 0 {
			continue
		}
		if row.out > 0 && row.in > 0 {
			return nil, invalid("line %d: a row must have either お支払金額 or お預り金額", line)
		}
		row.key = payPayBankKey(row, get(rec, "取引順番号"))
		rows = append(rows, row)
	}
	if len(rows) == 0 {
		return nil, invalid("the statement has no rows")
	}
	if rows[0].at.After(rows[len(rows)-1].at) { // newest first
		slices.Reverse(rows)
	}
	return rows, verifyMUFGBalances(rows)
}

// payPayBankKey identifies a row across exports: its time to the second,
// its number in the day (取引順番号), its text, amounts and the balance after it.
func payPayBankKey(r mufgRow, seq string) string {
	sum := sha256.Sum256([]byte(strings.Join([]string{
		r.at.Format(time.DateTime), seq, normalizeMUFG(r.summary),
		strconv.FormatInt(r.out, 10), strconv.FormatInt(r.in, 10), strconv.FormatInt(r.balance, 10),
	}, "\x1f")))
	return payPayBankKeyPrefix + hex.EncodeToString(sum[:16])
}

// classifyPayPayBank reads what a row is: money to or from PayPay is a
// transfer; anything else is income or an expense by its direction, its
// category the one picked for its payee before (rule false: none yet).
func classifyPayPayBank(r mufgRow) mufgRecord {
	s := normalizeMUFG(r.summary)
	switch {
	case strings.Contains(s, "PAYPAY") && (strings.Contains(s, "シヨウケン") || strings.Contains(s, "ショウケン") || strings.Contains(s, "証券")):
		return mufgRecord{kind: "transfer", role: PayPaySecurities, rule: true}
	case strings.Contains(s, "PAYPAY") && strings.Contains(s, "チャージ"):
		return mufgRecord{kind: "transfer", role: MUFGPayPay, rule: true}
	// 振込 ＰＡＹＰＡＹ, 振込 PayPay残高連携: sent from the PayPay balance.
	case strings.HasPrefix(s, "振込") && r.in > 0 && strings.Contains(s, "PAYPAY"):
		return mufgRecord{kind: "transfer", role: MUFGPayPay, rule: true}
	}
	rec := mufgRecord{kind: "income", group: payPayBankPayee(r)}
	if r.out > 0 {
		rec.kind = "expense"
	}
	if strings.Contains(s, "手数料") {
		rec.suggest, rec.rule = "fee", true
	}
	return rec
}

// payPayBankPayee is who a row was paid to or by: 摘要 without the 振込
// that starts a transfer from or to a person.
func payPayBankPayee(r mufgRow) string {
	text := tidyMUFG(r.summary)
	if rest, ok := strings.CutPrefix(text, "振込 "); ok && rest != "" {
		text = rest
	}
	return clip(text, maxName)
}
