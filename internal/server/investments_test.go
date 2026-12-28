package server_test

import (
	"database/sql"
	"strings"
	"testing"
	"time"

	"golang.org/x/text/encoding/japanese"

	"github.com/rudnam/wallet-app/internal/recurring"
	"github.com/rudnam/wallet-app/internal/wallet"
)

const slim = "03311187"

// market puts prices in the database, as internal/prices does; 0 is a holiday.
func market(t *testing.T, conn *sql.DB, prices map[string]int64) {
	t.Helper()
	latest, day := int64(0), ""
	for d, p := range prices {
		if _, err := conn.Exec(`INSERT INTO market_prices (code, day, price) VALUES ($1, $2, NULLIF($3, 0))
			ON CONFLICT (code, day) DO UPDATE SET price = EXCLUDED.price`, slim, d, p); err != nil {
			t.Fatal(err)
		}
		if p > 0 && d > day {
			latest, day = p, d
		}
	}
	if _, err := conn.Exec(`INSERT INTO market_funds (code, name, price, day) VALUES ($1, 'eMAXIS Slim 米国株式(S&P500)', $2, $3)
		ON CONFLICT (code) DO UPDATE SET price = EXCLUDED.price, day = EXCLUDED.day`, slim, latest, day); err != nil {
		t.Fatal(err)
	}
}

type investor struct {
	*client
	t            *testing.T
	bank, broker wallet.Account
}

func newInvestor(t *testing.T, c *client, email string) *investor {
	t.Helper()
	c.signup(email)
	i := &investor{client: c, t: t}
	i.want(201, "POST", "/api/accounts", map[string]any{"name": "PayPay Bank", "kind": "bank", "initial_balance": 100000}, &i.bank)
	i.want(201, "POST", "/api/accounts", map[string]any{"name": "PayPay証券", "kind": "investment"}, &i.broker)
	return i
}

func (i *investor) want(code int, method, path string, body, out any) {
	i.t.Helper()
	if got := i.do(method, path, body, out); got != code {
		i.t.Fatalf("%s %s: %d, want %d", method, path, got, code)
	}
}

func (i *investor) balance(id int64) int64 {
	i.t.Helper()
	for _, a := range overview(i.t, i.client).Accounts {
		if a.ID == id {
			return a.Balance
		}
	}
	i.t.Fatal("no such account")
	return 0
}

func jstTime(s string) time.Time {
	at, err := time.ParseInLocation("2006-01-02 15:04", s, time.FixedZone("JST", 9*3600))
	if err != nil {
		panic(err)
	}
	return at
}

func TestInvestments(t *testing.T) {
	ts, conn := newTestServerDB(t)
	me := newInvestor(t, newClient(t, ts), "a@example.com")
	if me.broker.Kind != "investment" {
		t.Fatalf("kind = %q", me.broker.Kind)
	}
	market(t, conn, map[string]int64{"2026-11-02": 40000})

	var found []wallet.MarketFund
	me.want(200, "GET", "/api/funds/search?q=slim+%EF%BC%B3%EF%BC%86%EF%BC%B0", nil, &found) // Ｓ＆Ｐ
	if len(found) != 1 || found[0].Code != slim {
		t.Fatalf("search: %+v", found)
	}
	funds := "/api/accounts/" + itoa(me.broker.ID) + "/funds"
	var fund wallet.Fund
	me.want(201, "POST", funds, map[string]any{"name": found[0].Name, "code": slim}, &fund)
	me.want(409, "POST", funds, map[string]any{"name": found[0].Name, "code": slim}, nil)
	me.want(400, "POST", funds, map[string]any{"name": "Nope", "code": "nope"}, nil)
	me.want(400, "POST", "/api/accounts/"+itoa(me.bank.ID)+"/funds", map[string]any{"name": "x"}, nil)

	// Bought on Monday night: it counts as Tuesday's order, a holiday here, so
	// Wednesday's, filled at Thursday's price. Until that's out, it's worth
	// what it cost.
	buy := map[string]any{"kind": "transfer", "amount": 10000, "account_id": me.bank.ID, "to_account_id": me.broker.ID,
		"occurred_at": jstTime("2026-11-02 22:01"), "fund_id": fund.ID}
	var bought wallet.Transaction
	me.want(201, "POST", "/api/transactions", buy, &bought)
	if bought.FundID == nil || *bought.FundID != fund.ID || bought.Units != nil {
		t.Fatalf("bought: %+v", bought)
	}
	if b := me.balance(me.broker.ID); b != 10000 {
		t.Errorf("before its price is out: %d", b)
	}
	market(t, conn, map[string]int64{"2026-11-03": 0, "2026-11-04": 41000, "2026-11-05": 42000})
	// 10,000 × 10,000 / 42,000 = 2,380 units.
	if b := me.balance(me.broker.ID); b != 9996 {
		t.Errorf("once it's out: %d", b)
	}
	market(t, conn, map[string]int64{"2026-11-06": 50000})
	if b := me.balance(me.broker.ID); b != 11900 {
		t.Errorf("after a rise: %d", b)
	}
	if b := me.balance(me.bank.ID); b != 90000 {
		t.Errorf("bank: %d", b)
	}

	// The broker's report says how many units it was.
	buy["units"] = 2400
	me.want(200, "PUT", "/api/transactions/"+itoa(bought.ID), buy, nil)
	path := "/api/accounts/" + itoa(me.broker.ID) + "/investments?tz=Asia/Tokyo"
	var in wallet.Investments
	me.want(200, "GET", path, nil, &in)
	if in.Value != 12000 || in.PutIn != 10000 || in.Gain != 2000 || in.Cash != 0 || len(in.Funds) != 1 || *in.Funds[0].Units != 2400 {
		t.Errorf("with units: %+v", in)
	}
	if h := in.History; h[0].Day != "2026-11-02" || h[0].Value != 10000 || h[len(h)-1].Value != 12000 {
		t.Errorf("history: %+v", h)
	}

	// An app from before funds edits the note: the fund and units stay. A new
	// amount isn't what those units cost, so they're worked out again.
	delete(buy, "fund_id")
	delete(buy, "units")
	buy["note"] = "first"
	me.want(200, "PUT", "/api/transactions/"+itoa(bought.ID), buy, &bought)
	if bought.FundID == nil || bought.Units == nil || *bought.Units != 2400 {
		t.Errorf("an old app's edit lost the fund: %+v", bought)
	}
	buy["amount"] = 21000
	me.want(200, "PUT", "/api/transactions/"+itoa(bought.ID), buy, &bought)
	if b := me.balance(me.broker.ID); bought.Units != nil || b != 25000 {
		t.Errorf("a new amount: %+v, worth %d", bought.Units, b)
	}
	// Deleting and restoring it keeps what it bought.
	me.want(204, "DELETE", "/api/transactions/"+itoa(bought.ID), nil, nil)
	if b := me.balance(me.broker.ID); b != 0 {
		t.Errorf("deleted: %d", b)
	}
	me.want(200, "POST", "/api/transactions/restore", map[string]any{"ids": []int64{bought.ID}}, nil)
	if b := me.balance(me.broker.ID); b != 25000 {
		t.Errorf("restored: %d", b)
	}
	me.want(400, "DELETE", "/api/funds/"+itoa(fund.ID), nil, nil)

	// Selling is a transfer out: the gain stays what was made.
	me.want(201, "POST", "/api/transactions", map[string]any{"kind": "transfer", "amount": 12500, "account_id": me.broker.ID,
		"to_account_id": me.bank.ID, "occurred_at": jstTime("2026-11-06 10:00"), "fund_id": fund.ID, "units": 2500}, nil)
	me.want(200, "GET", path, nil, &in)
	if in.Value != 12500 || in.PutIn != 8500 || in.Gain != 4000 {
		t.Errorf("after selling half: %+v", in)
	}

	// None of it is spending or income.
	var stats wallet.Stats
	me.want(200, "GET", "/api/stats?from=2026-11-01T00:00:00Z&to=2026-12-01T00:00:00Z", nil, &stats)
	if stats.Spent != 0 || stats.Income != 0 {
		t.Errorf("stats: %+v", stats)
	}

	// Its balance follows its funds; counting it would invent income.
	me.want(400, "POST", "/api/accounts/"+itoa(me.broker.ID)+"/reconcile", map[string]any{"balance": 1}, nil)
	// An app from before investment accounts sends it back as "other".
	var kept wallet.Account
	me.want(200, "PUT", "/api/accounts/"+itoa(me.broker.ID), map[string]any{"name": "NISA", "kind": "other"}, &kept)
	if kept.Kind != "investment" || kept.Name != "NISA" || kept.Balance != 12500 {
		t.Errorf("after an old app's edit: %+v", kept)
	}

	// Someone else's is not there.
	other := newInvestor(t, newClient(t, ts), "b@example.com")
	other.want(404, "GET", path, nil, nil)
	other.want(404, "POST", funds, map[string]any{"name": "x"}, nil)
	other.want(404, "PUT", "/api/funds/"+itoa(fund.ID)+"/value", map[string]any{"value": 1}, nil)
	other.want(404, "DELETE", "/api/funds/"+itoa(fund.ID), nil, nil)
	other.want(400, "POST", "/api/transactions", map[string]any{"kind": "transfer", "amount": 1, "account_id": other.bank.ID,
		"to_account_id": other.broker.ID, "occurred_at": time.Now(), "fund_id": fund.ID}, nil)
	if len(overview(t, other.client).Funds) != 0 {
		t.Error("someone else's funds are listed")
	}
}

// Anything without a price to look up is worth what the user says.
func TestInvestmentsByHand(t *testing.T) {
	ts := newTestServer(t)
	me := newInvestor(t, newClient(t, ts), "a@example.com")
	var fund wallet.Fund
	me.want(201, "POST", "/api/accounts/"+itoa(me.broker.ID)+"/funds",
		map[string]any{"name": "Toyota", "opening_cost": 200000, "value": 260000}, &fund)
	if fund.Value != 260000 || fund.PutIn != 200000 || fund.Units != nil {
		t.Fatalf("fund: %+v", fund)
	}
	buy := func(amount int64, at time.Time) {
		t.Helper()
		me.want(201, "POST", "/api/transactions", map[string]any{"kind": "transfer", "amount": amount, "account_id": me.bank.ID,
			"to_account_id": me.broker.ID, "occurred_at": at, "fund_id": fund.ID, "units": 5}, nil)
	}
	buy(10000, time.Now().Add(time.Minute))
	if b := me.balance(me.broker.ID); b != 270000 {
		t.Errorf("after buying more: %d", b)
	}
	// One from before what it was said to be worth is in that already.
	buy(5000, time.Now().AddDate(0, 0, -3))
	if b := me.balance(me.broker.ID); b != 270000 {
		t.Errorf("after an earlier buy: %d", b)
	}
	// Money without a fund is cash.
	me.want(201, "POST", "/api/transactions", map[string]any{"kind": "transfer", "amount": 3000, "account_id": me.bank.ID,
		"to_account_id": me.broker.ID, "occurred_at": time.Now()}, nil)
	var in wallet.Investments
	me.want(200, "GET", "/api/accounts/"+itoa(me.broker.ID)+"/investments", nil, &in)
	if in.Value != 273000 || in.Cash != 3000 || in.PutIn != 218000 || in.Gain != 55000 {
		t.Errorf("investments: %+v", in)
	}
	me.want(404, "GET", "/api/accounts/"+itoa(me.bank.ID)+"/investments", nil, nil)
}

// A notified payment or transfer never lands in an investment account by a guess.
func TestInvestmentAccountsArentGuessed(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	var broker wallet.Account
	c.do("POST", "/api/accounts", map[string]any{"name": "PayPay証券", "kind": "investment"}, &broker)
	c.do("PUT", "/api/accounts/order", map[string]any{"ids": []int64{broker.ID}}, nil)
	c.do("POST", "/api/notifications", map[string]any{"package": "jp.ne.paypay.android.app", "title": "支払いが完了しました",
		"text": "セブン-イレブンで500円を支払いました", "posted_at": time.Now().UnixMilli()}, nil)
	for _, a := range overview(t, c).Accounts {
		if a.Kind == "investment" && a.Balance != 0 {
			t.Errorf("%+v", a)
		}
	}
	var list []wallet.Transaction
	c.do("GET", "/api/transactions", nil, &list)
	for _, r := range list {
		if r.AccountID == broker.ID {
			t.Errorf("a payment went to the broker: %+v", r)
		}
	}
}

func TestMonthlyBuy(t *testing.T) {
	ts := newTestServer(t)
	me := newInvestor(t, newClient(t, ts), "a@example.com")
	start := time.Now().AddDate(0, 0, 3).UTC().Format(time.DateOnly)
	body := map[string]any{"name": "eMAXIS Slim", "kind": "bill", "amount": 10000, "months": 1, "start_date": start,
		"account_id": me.bank.ID, "to_account_id": me.broker.ID}
	var r recurring.Recurring
	me.want(201, "POST", "/api/recurring", body, &r)
	var up recurring.Upcoming
	me.want(200, "GET", "/api/upcoming", nil, &up)
	if len(up.Upcoming) != 1 || up.Upcoming[0].Kind != "transfer" || *up.Upcoming[0].ToAccountID != me.broker.ID {
		t.Fatalf("upcoming: %+v", up)
	}
	// It isn't spending expected this month.
	var o recurring.Overview
	me.want(200, "GET", "/api/recurring", nil, &o)
	if o.Month.Upcoming != 0 || len(o.Month.Due) != 0 {
		t.Errorf("month: %+v", o.Month)
	}
	// The transfer that turns up for it pays it, whatever it's called.
	me.want(201, "POST", "/api/transactions", map[string]any{"kind": "transfer", "amount": 10000, "account_id": me.bank.ID,
		"to_account_id": me.broker.ID, "occurred_at": time.Now()}, nil)
	me.want(200, "GET", "/api/recurring", nil, &o)
	if len(o.Recurring[0].Payments) != 1 || !strings.HasPrefix(o.Recurring[0].NextDue.String(), time.Now().UTC().AddDate(0, 0, 25).Format("2006-01")) && o.Recurring[0].Late {
		t.Errorf("after buying: %+v", o.Recurring[0])
	}
	// An app from before these sends it back without the account.
	delete(body, "to_account_id")
	body["amount"] = 20000
	me.want(200, "PUT", "/api/recurring/"+itoa(r.ID), body, &r)
	if r.ToAccountID == nil || *r.ToAccountID != me.broker.ID {
		t.Errorf("an old app's edit made it spending: %+v", r)
	}
	body["to_account_id"] = me.bank.ID
	me.want(400, "PUT", "/api/recurring/"+itoa(r.ID), body, nil)
}

func TestImportPayPayBankInvesting(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	rows := strings.Split(payPayBankCSV, "\r\n")
	csv := rows[0] + "\r\n" + `"2026","12","28","22","1","52","0000101","ＰＡＹＰＡＹシヨウケン","10000","","90000",""` + "\r\n"
	sjis, err := japanese.ShiftJIS.NewEncoder().Bytes([]byte(csv))
	if err != nil {
		t.Fatal(err)
	}
	var res wallet.MUFGResult
	if code := c.send("/api/import/paypaybank", "text/csv", sjis, nil, &res); code != 200 || res.Imported != 1 {
		t.Fatalf("import: %d %+v", code, res)
	}
	found := false
	for _, a := range overview(t, c).Accounts {
		if a.Name == "PayPay証券" {
			found = a.Kind == "investment" && a.Balance == 10000
		}
	}
	if !found {
		t.Errorf("accounts: %+v", overview(t, c).Accounts)
	}
}

func TestInvestmentTools(t *testing.T) {
	ts, conn := newTestServerDB(t)
	me := newInvestor(t, newClient(t, ts), "a@example.com")
	market(t, conn, map[string]int64{"2026-11-04": 40000, "2026-11-05": 40000, "2026-11-06": 44000})
	var tok struct {
		Token string `json:"token"`
	}
	me.do("POST", "/api/mcp/tokens", map[string]string{"name": "Claude"}, &tok)
	call := func(name string, args map[string]any) map[string]any {
		t.Helper()
		out, msg := tool(t, ts.URL, tok.Token, name, args)
		if msg != "" {
			t.Fatalf("%s: %s", name, msg)
		}
		return out
	}
	found := call("find_funds", map[string]any{"query": "slim s&p"})["funds"].([]any)
	fund := call("add_fund", map[string]any{"account_id": me.broker.ID, "name": "S&P500", "code": found[0].(map[string]any)["code"]})
	rec := call("create_record", map[string]any{"kind": "transfer", "amount": "10000", "account_id": me.bank.ID,
		"to_account_id": me.broker.ID, "occurred_at": "2026-11-04T10:00:00+09:00", "fund_id": fund["id"]})
	if rec["fund_id"] != fund["id"] {
		t.Errorf("record: %v", rec)
	}
	// Changing something else keeps the fund.
	if rec = call("update_record", map[string]any{"record_id": rec["id"], "note": "x"}); rec["fund_id"] != fund["id"] {
		t.Errorf("edited: %v", rec)
	}
	if rec = call("update_record", map[string]any{"record_id": rec["id"], "units": 2600}); rec["units"] != 2600.0 {
		t.Errorf("units: %v", rec)
	}
	o := call("get_overview", map[string]any{})
	if f := o["funds"].([]any)[0].(map[string]any); f["value"] != "11440" || f["put_in"] != "10000" || f["units"] != 2600.0 {
		t.Errorf("fund: %v", f)
	}
	byHand := call("add_fund", map[string]any{"account_id": me.broker.ID, "name": "Gold", "opening_cost": "5000"})
	if v := call("set_fund_value", map[string]any{"fund_id": byHand["id"], "value": "7000"}); v["value"] != "7000" {
		t.Errorf("value: %v", v)
	}
	if _, msg := tool(t, ts.URL, tok.Token, "set_fund_value", map[string]any{"fund_id": fund["id"], "value": "1"}); msg == "" {
		t.Error("a priced fund's value shouldn't be set")
	}
}
