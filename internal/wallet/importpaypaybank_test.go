package wallet

import (
	"strings"
	"testing"
	"time"
)

// payPayBankStatement is a statement as PayPay Bank writes it: money from
// the PayPay balance, a charge to it, and the rest of a week.
var payPayBankStatement = []string{
	`"操作日(年)","操作日(月)","操作日(日)","操作時刻(時)","操作時刻(分)","操作時刻(秒)","取引順番号","摘要","お支払金額","お預り金額","残高","メモ"`,
	`"2026","11","2","19","10","5","0000101","振込 ＰＡＹＰＡＹ","","3000","3000",""`,
	`"2026","11","3","8","41","12","0000101","振込 PayPay残高連携","","1500","4500",""`,
	`"2026","11","3","12","5","40","0000201","PayPay チャージ","1000","","3500",""`,
	`"2026","11","5","7","12","30","0000101","振込 ＰＡＹＰＡＹ","","20000","23500",""`,
	`"2026","11","5","7","13","2","0000201","振込 ＰＡＹＰＡＹ","","80000","103500",""`,
	`"2026","11","6","10","0","0","0000101","振込 ヤマダ タロウ","","5000","108500","割り勘"`,
	`"2026","11","6","11","0","0","0000201","振込手数料","145","","108355",""`,
}

func TestReadPayPayBank(t *testing.T) {
	t.Parallel()
	rows, err := readPayPayBank(shiftJIS(t, payPayBankStatement))
	if err != nil {
		t.Fatal(err)
	}
	if len(rows) != 7 {
		t.Fatalf("%d rows, want 7", len(rows))
	}
	first := rows[0]
	if want := time.Date(2026, 11, 2, 19, 10, 5, 0, jst); !first.at.Equal(want) || !first.day.Equal(time.Date(2026, 11, 2, 0, 0, 0, 0, jst)) {
		t.Errorf("first row at %v, day %v", first.at, first.day)
	}
	if first.in != 3000 || first.out != 0 || first.balance != 3000 || first.summary != "振込 ＰＡＹＰＡＹ" || first.key == "" {
		t.Errorf("first row %+v", first)
	}
	if rows[5].memo != "割り勘" {
		t.Errorf("memo %q", rows[5].memo)
	}
	// Two rows alike but for the time are two rows.
	if rows[3].key == rows[0].key {
		t.Error("rows share a key")
	}

	// Newest first reads the same; UTF-8 too.
	lines := []string{payPayBankStatement[0]}
	for i := len(payPayBankStatement) - 1; i > 0; i-- {
		lines = append(lines, payPayBankStatement[i])
	}
	again, err := readPayPayBank([]byte(strings.Join(lines, "\n")))
	if err != nil {
		t.Fatal(err)
	}
	for i := range rows {
		if again[i].key != rows[i].key {
			t.Errorf("row %d: key %s, want %s", i, again[i].key, rows[i].key)
		}
	}
}

func TestReadPayPayBankRefuses(t *testing.T) {
	t.Parallel()
	head := payPayBankStatement[0]
	for name, csv := range map[string]string{
		"MUFG's":          strings.Join(mufgStatement, "\n"),
		"balance off":     head + "\n" + payPayBankStatement[1] + "\n" + `"2026","11","3","8","41","12","0000101","振込 PayPay残高連携","","1500","9999",""`,
		"no such day":     head + "\n" + `"2026","2","30","0","0","0","0000101","振込 ＰＡＹＰＡＹ","","1","1",""`,
		"both amounts":    head + "\n" + `"2026","12","16","0","0","0","0000101","振込 ＰＡＹＰＡＹ","1","1","0",""`,
		"header only":     head,
		"time not a time": head + "\n" + `"2026","12","16","x","0","0","0000101","振込 ＰＡＹＰＡＹ","","1","1",""`,
	} {
		if _, err := readPayPayBank([]byte(csv)); err == nil {
			t.Errorf("%s: read", name)
		}
	}
	// And MUFG's reader doesn't take PayPay Bank's file.
	if _, err := readMUFG([]byte(strings.Join(payPayBankStatement, "\n"))); err == nil {
		t.Error("read as MUFG's")
	}
}

func TestClassifyPayPayBank(t *testing.T) {
	t.Parallel()
	rows, err := readPayPayBank([]byte(strings.Join(payPayBankStatement, "\n")))
	if err != nil {
		t.Fatal(err)
	}
	want := []mufgRecord{
		{kind: "transfer", role: MUFGPayPay, rule: true}, // 振込 ＰＡＹＰＡＹ: sent from the PayPay balance
		{kind: "transfer", role: MUFGPayPay, rule: true}, // 振込 PayPay残高連携
		{kind: "transfer", role: MUFGPayPay, rule: true}, // PayPay チャージ: a charge
		{kind: "transfer", role: MUFGPayPay, rule: true},
		{kind: "transfer", role: MUFGPayPay, rule: true},
		{kind: "income", group: "ヤマダ タロウ"},
		{kind: "expense", group: "振込手数料", suggest: "fee", rule: true},
	}
	for i, w := range want {
		if got := classifyPayPayBank(rows[i]); got != w {
			t.Errorf("row %d (%s): %+v, want %+v", i, rows[i].summary, got, w)
		}
	}
	// A transfer from the bank's side records the money moving each way.
	in := describeMUFG(rows[0], want[0])
	out := describeMUFG(rows[2], want[2])
	if in.FromRole != MUFGPayPay || in.ToRole != MUFGBank || out.FromRole != MUFGBank || out.ToRole != MUFGPayPay {
		t.Errorf("in %s → %s, out %s → %s", in.FromRole, in.ToRole, out.FromRole, out.ToRole)
	}
	if tr := mufgTransaction(rows[0], want[0], 1, 2); !tr.OccurredAt.Equal(rows[0].at) || tr.AccountID != 2 || *tr.ToAccountID != 1 {
		t.Errorf("transaction %+v", tr)
	}
}
