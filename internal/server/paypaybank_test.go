package server_test

import (
	"fmt"
	"strings"
	"testing"
	"time"

	"golang.org/x/text/encoding/japanese"

	"github.com/rudnam/wallet-app/internal/wallet"
)

// payPayBankCSV is a PayPay Bank statement, from nothing to ¥108,355:
// money from the PayPay balance, a charge back to it, a friend paying the
// user back, and a fee.
var payPayBankCSV = strings.Join([]string{
	`"操作日(年)","操作日(月)","操作日(日)","操作時刻(時)","操作時刻(分)","操作時刻(秒)","取引順番号","摘要","お支払金額","お預り金額","残高","メモ"`,
	`"2026","11","2","19","10","5","0000101","振込 ＰＡＹＰＡＹ","","3000","3000",""`,
	`"2026","11","3","8","41","12","0000101","振込 PayPay残高連携","","1500","4500",""`,
	`"2026","11","3","12","5","40","0000201","PayPay チャージ","1000","","3500",""`,
	`"2026","11","5","7","12","30","0000101","振込 ＰＡＹＰＡＹ","","20000","23500",""`,
	`"2026","11","5","7","13","2","0000201","振込 ＰＡＹＰＡＹ","","80000","103500",""`,
	`"2026","11","6","10","0","0","0000101","振込 ヤマダ タロウ","","5000","108500","割り勘"`,
	`"2026","11","6","11","0","0","0000201","振込手数料","145","","108355",""`,
}, "\r\n") + "\r\n"

func TestImportPayPayBank(t *testing.T) {
	t.Parallel()
	ts := newTestServer(t)
	c, other := newClient(t, ts), newClient(t, ts)
	c.signup("a@example.com")
	other.signup("b@example.com")
	account := func(name, kind string) int64 {
		t.Helper()
		var a wallet.Account
		if code := c.do("POST", "/api/accounts", map[string]any{"name": name, "kind": kind}, &a); code != 201 {
			t.Fatalf("create %s: %d", name, code)
		}
		return a.ID
	}
	bank := account("PayPay Bank", "bank")
	account("MUFG", "bank")
	payPay := account("PayPay Balance", "e_money")

	// The ¥20,000 sent from PayPay at 07:12, already recorded from PayPay's
	// notification: matched, not imported again.
	var withdrawal wallet.Transaction
	if code := c.do("POST", "/api/transactions", map[string]any{"kind": "transfer", "amount": 20000, "account_id": payPay,
		"to_account_id": bank, "occurred_at": time.Date(2026, 11, 5, 7, 12, 0, 0, time.FixedZone("JST", 9*3600))}, &withdrawal); code != 201 {
		t.Fatalf("create withdrawal: %d", code)
	}

	// Any statement goes to its own import.
	sjis, err := japanese.ShiftJIS.NewEncoder().Bytes([]byte(payPayBankCSV))
	if err != nil {
		t.Fatal(err)
	}
	var found wallet.BankPreview
	if code := c.send("/api/import/bank?preview=1", "text/csv", sjis, nil, &found); code != 200 || found.Source != "paypaybank" {
		t.Fatalf("any statement: %d %q", code, found.Source)
	}

	var p wallet.MUFGPreview
	if code := c.send("/api/import/paypaybank?preview=1", "text/csv", sjis, nil, &p); code != 200 {
		t.Fatalf("preview: %d", code)
	}
	roles := map[string]wallet.MUFGAccount{}
	for _, a := range p.Accounts {
		roles[a.Role] = a
	}
	if a := roles[wallet.MUFGBank]; len(p.Accounts) != 2 || a.AccountID == nil || *a.AccountID != bank || a.Count != 7 {
		t.Errorf("bank: %+v (want PayPay Bank, not MUFG)", p.Accounts)
	}
	if a := roles[wallet.MUFGPayPay]; a.AccountID == nil || *a.AccountID != payPay || a.Count != 5 {
		t.Errorf("PayPay: %+v", a)
	}
	if r := p.Rows[3]; r.Status != "matched" || *r.MatchedID != withdrawal.ID || r.FromRole != wallet.MUFGPayPay || r.ToRole != wallet.MUFGBank {
		t.Errorf("¥20,000 row: %+v", r)
	}
	if p.Records != 7 || p.New != 6 || p.Balance.Closing != 108355 || p.Balance.Opening != 0 {
		t.Errorf("preview: %d records, %d new, balance %+v", p.Records, p.New, p.Balance)
	}

	// Another user's account can't be picked.
	if code := other.do("POST", "/api/import/paypaybank", map[string]any{"csv": payPayBankCSV,
		"accounts": []map[string]any{{"name": "bank", "account_id": bank}}}, nil); code != 404 {
		t.Errorf("another user's account: %d, want 404", code)
	}

	var res wallet.MUFGResult
	if code := c.do("POST", "/api/import/paypaybank", map[string]any{"csv": payPayBankCSV}, &res); code != 200 {
		t.Fatalf("import: %d", code)
	}
	if res.Imported != 6 || res.Matched != 1 || res.Balance.Difference != 0 {
		t.Errorf("import: %+v, balance %+v", res.ImportResult, res.Balance)
	}
	var list []wallet.Transaction
	c.do("GET", fmt.Sprintf("/api/transactions?account_id=%d", bank), nil, &list)
	got := map[string]wallet.Transaction{}
	for _, r := range list {
		got[fmt.Sprintf("%s %d", r.Kind, r.Amount)] = r
	}
	// Transfers both ways, at the bank's time to the second.
	if r := got["transfer 80000"]; r.AccountID != payPay || r.ToAccountID == nil || *r.ToAccountID != bank ||
		!r.OccurredAt.Equal(time.Date(2026, 11, 4, 22, 13, 2, 0, time.UTC)) {
		t.Errorf("¥80,000 from PayPay: %+v", r)
	}
	if r := got["transfer 1000"]; r.AccountID != bank || r.ToAccountID == nil || *r.ToAccountID != payPay {
		t.Errorf("charge to PayPay: %+v", r)
	}
	if r := got["income 5000"]; r.Payee != "ヤマダ タロウ" || r.CategoryID != nil {
		t.Errorf("from a friend: %+v", r)
	}
	if r := got["expense 145"]; r.CategoryID == nil {
		t.Errorf("fee: %+v (want a category)", r)
	}

	// Again: every row is imported already.
	c.do("POST", "/api/import/paypaybank", map[string]any{"csv": payPayBankCSV}, &res)
	if res.Imported != 0 || res.Duplicates != 6 || res.Matched != 1 {
		t.Errorf("again: %+v", res.ImportResult)
	}
}
