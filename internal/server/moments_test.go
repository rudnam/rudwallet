package server_test

import (
	"context"
	"database/sql"
	"fmt"
	"net/http/httptest"
	"slices"
	"testing"
	"time"

	"github.com/rudnam/wallet-app/internal/goals"
	"github.com/rudnam/wallet-app/internal/moments"
	"github.com/rudnam/wallet-app/internal/notify"
	"github.com/rudnam/wallet-app/internal/recurring"
	"github.com/rudnam/wallet-app/internal/wallet"
)

var jst, _ = time.LoadLocation("Asia/Tokyo")

// saver is a user with a bank account, asked about at times of the test's own.
type saver struct {
	*client
	ts     *httptest.Server
	conn   *sql.DB
	id     int64
	bank   wallet.Account
	app    *moments.Service
	goals  *goals.Store
	salary int64
	food   int64
}

func newSaver(t *testing.T) *saver {
	t.Helper()
	ts, conn := newTestServerDB(t)
	s := &saver{client: newClient(t, ts), ts: ts, conn: conn}
	s.signup("a@example.com")
	if err := conn.QueryRow(`SELECT id FROM users`).Scan(&s.id); err != nil {
		t.Fatal(err)
	}
	s.mustDo("POST", "/api/accounts", 201, map[string]any{"name": "Bank", "kind": "bank"}, &s.bank)
	var ov wallet.Overview
	s.mustDo("GET", "/api/wallet", 200, nil, &ov)
	for _, c := range ov.Categories {
		switch c.Name {
		case "Salary":
			s.salary = c.ID
		case "Food & Drinks":
			s.food = c.ID
		}
	}
	ws := wallet.NewStore(conn)
	s.goals = goals.NewStore(conn, ws)
	s.app = moments.New(conn, ws, s.goals, recurring.NewHandler(recurring.NewStore(conn), ws))
	return s
}

func (s *saver) record(kind, at string, amount, category int64, payee string) wallet.Transaction {
	s.t.Helper()
	var t wallet.Transaction
	s.mustDo("POST", "/api/transactions", 201, map[string]any{"kind": kind, "amount": amount, "account_id": s.bank.ID,
		"category_id": category, "occurred_at": jstTime(at), "payee": payee}, &t)
	return t
}

func (s *saver) goal(name string, amount, monthly int64, addDay any) goals.Goal {
	s.t.Helper()
	var g goals.Goal
	s.mustDo("POST", "/api/goals", 201, map[string]any{"name": name, "amount": amount, "follows": "set_aside", "monthly": monthly, "add_day": addDay}, &g)
	return g
}

func (s *saver) payday(at string) *moments.Payday {
	s.t.Helper()
	p, err := s.app.Payday(context.Background(), s.id, jstTime(at), jst)
	if err != nil {
		s.t.Fatal(err)
	}
	return p
}

func TestPayday(t *testing.T) {
	s := newSaver(t)
	ctx := context.Background()
	s.record("income", "2026-02-25 09:00", 285000, s.salary, "Employer")
	s.record("expense", "2026-03-01 12:00", 9000, s.food, "Before")
	car := s.goal("Car", 1200000, 90000, 25)
	trip := s.goal("Trip", 50000, 10000, nil)
	s.mustDo("POST", "/api/recurring", 201, map[string]any{"name": "Rent", "kind": "bill", "matches": []string{"rent"}, "amount": 72000,
		"months": 1, "start_date": "2026-03-27", "account_id": s.bank.ID}, nil)

	pay := s.record("income", "2026-03-25 09:00", 285000, s.salary, "Employer")
	s.record("income", "2026-03-26 09:00", 3000, s.salary, "Train fares") // too small to be pay
	s.record("expense", "2026-03-26 12:00", 1160, s.food, "セブン-イレブン")

	p := s.payday("2026-03-26 20:00")
	if p == nil || p.TransactionID != pay.ID || p.Date.String() != "2026-03-25" || p.Until.String() != "2026-04-25" {
		t.Fatalf("payday: %+v", p)
	}
	if !p.Ask || p.Shared || p.Follow || p.Bills != (moments.Bills{Count: 1, Total: 72000}) {
		t.Errorf("before sharing: %+v", p)
	}
	if want := int64(285000 + 3000 - 1160 - 72000 - 100000); p.Left != want {
		t.Errorf("left %d, want %d", p.Left, want)
	}
	// A pay that isn't theirs to share, and another's goal.
	if _, err := s.app.SharePay(ctx, s.id, pay.ID+100, nil, jstTime("2026-03-26 20:00"), jst); err == nil {
		t.Error("shared a pay that isn't there")
	}
	if _, err := s.app.SharePay(ctx, s.id, pay.ID, []goals.Part{{GoalID: 999, Amount: 1}}, jstTime("2026-03-26 20:00"), jst); err == nil {
		t.Error("shared with a goal that isn't there")
	}

	parts := []goals.Part{{GoalID: car.ID, Amount: 80000}, {GoalID: trip.ID, Amount: 0}}
	p, err := s.app.SharePay(ctx, s.id, pay.ID, parts, jstTime("2026-03-26 20:00"), jst)
	if err != nil {
		t.Fatal(err)
	}
	if !p.Shared || p.Ask || !p.Follow || p.Left != 285000+3000-1160-72000-80000 {
		t.Errorf("after sharing: %+v", p)
	}
	// Sharing again changes the split rather than adding to it, and the
	// amount is remembered; nothing for the trip isn't.
	parts[0].Amount = 85000
	if _, err := s.app.SharePay(ctx, s.id, pay.ID, parts, jstTime("2026-03-27 20:00"), jst); err != nil {
		t.Fatal(err)
	}
	var plan goals.Plan
	s.mustDo("GET", "/api/plan", 200, nil, &plan)
	for _, g := range plan.Goals {
		switch g.ID {
		case car.ID:
			if g.Saved != 85000 || g.Monthly != 85000 || g.NextAdd == nil || *g.NextAdd != "2026-04-25" {
				t.Errorf("car: %+v", g)
			}
		case trip.ID:
			if g.Saved != 0 || g.Monthly != 10000 {
				t.Errorf("trip: %+v", g)
			}
		}
	}

	// The rent, once paid, is spending instead of a bill: nothing changes.
	left := s.payday("2026-03-27 21:00").Left
	s.record("expense", "2026-03-27 09:00", 72000, s.food, "Rent")
	if p := s.payday("2026-03-27 21:00"); p.Left != left || p.Bills.Count != 0 {
		t.Errorf("after the rent: %+v, want %d left", p, left)
	}

	// The next pay asks again; it's too late to ask a week on, and without
	// one after a month there's nothing to say.
	s.record("income", "2026-04-24 09:00", 285000, s.salary, "Employer")
	if p := s.payday("2026-04-24 12:00"); p.Shared || !p.Ask || !p.Follow || p.Goals[0].Amount == 0 {
		t.Errorf("next payday: %+v", p)
	}
	if p := s.payday("2026-05-02 12:00"); p.Ask {
		t.Error("still asks a week later")
	}
	if p := s.payday("2026-06-20 12:00"); p != nil {
		t.Errorf("long after: %+v", p)
	}
}

// What's moved into savings for a goal isn't taken off twice, and a card's
// bill isn't spending: what it paid for was.
func TestPaydayCountsMoneyOnce(t *testing.T) {
	s := newSaver(t)
	var savings, broker, card wallet.Account
	s.mustDo("POST", "/api/accounts", 201, map[string]any{"name": "Savings", "kind": "savings"}, &savings)
	s.mustDo("POST", "/api/accounts", 201, map[string]any{"name": "Broker", "kind": "investment"}, &broker)
	s.mustDo("POST", "/api/accounts", 201, map[string]any{"name": "Card", "kind": "credit_card"}, &card)
	s.goal("Car", 1000000, 50000, nil)
	s.record("income", "2026-03-25 09:00", 200000, s.salary, "Employer")
	move := func(amount, to int64) {
		s.mustDo("POST", "/api/transactions", 201, map[string]any{"kind": "transfer", "amount": amount, "account_id": s.bank.ID,
			"to_account_id": to, "occurred_at": jstTime("2026-03-25 10:00")}, nil)
	}
	move(50000, savings.ID)
	move(20000, broker.ID)
	move(30000, card.ID)
	if p := s.payday("2026-03-25 12:00"); p.Left != 200000-50000-20000 {
		t.Errorf("left %d", p.Left)
	}
}

func TestMonthEnd(t *testing.T) {
	s := newSaver(t)
	ctx := context.Background()
	at := func(at string) *moments.MonthEnd {
		t.Helper()
		m, err := s.app.MonthEnd(ctx, s.id, jstTime(at), jst)
		if err != nil {
			t.Fatal(err)
		}
		return m
	}
	if m := at("2026-04-01 09:00"); m != nil {
		t.Errorf("a new user has a month to look back on: %+v", m)
	}
	s.record("expense", "2026-01-10 09:00", 100, s.food, "Early")
	s.record("expense", "2026-02-10 09:00", 10000, s.food, "Shop")
	s.record("income", "2026-03-25 09:00", 200000, s.salary, "Employer")
	s.record("expense", "2026-03-31 23:30", 40000, s.food, "Shop") // the 31st in Japan, not in UTC
	car := s.goal("Car", 1200000, 50000, nil)
	if _, err := s.goals.AddTo(ctx, s.id, car.ID, 50000, jstTime("2026-03-26 09:00")); err != nil {
		t.Fatal(err)
	}

	m := at("2026-04-01 00:10")
	if m == nil || m.Month != "2026-03" || m.Income != 200000 || m.Spent != 40000 || m.SetAside != 50000 || m.LeftOver != 110000 {
		t.Fatalf("March: %+v", m)
	}
	if m.GoalID == nil || *m.GoalID != car.ID || !slices.Equal(m.Changed, []moments.Changed{{CategoryID: s.food, Spent: 40000, Usual: 10000}}) {
		t.Errorf("March: goal %v, changed %+v", m.GoalID, m.Changed)
	}
	if m := at("2026-04-11 09:00"); m != nil {
		t.Error("still there on the 11th")
	}
	close := func(amount int64) error {
		return s.app.CloseMonth(ctx, s.id, "2026-03", &goals.Part{GoalID: car.ID, Amount: amount}, jstTime("2026-04-01 09:00"), jst)
	}
	if err := close(110001); err == nil {
		t.Error("put in more than was left")
	}
	// Twice adds it once.
	for range 2 {
		if err := close(110000); err != nil {
			t.Fatal(err)
		}
	}
	var plan goals.Plan
	if s.mustDo("GET", "/api/plan", 200, nil, &plan); plan.Goals[0].Saved != 160000 {
		t.Errorf("saved %d", plan.Goals[0].Saved)
	}
	if m := at("2026-04-02 09:00"); m != nil {
		t.Errorf("answered, and still there: %+v", m)
	}
}

func TestStart(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	start := func(monthly int64) map[string]any {
		return map[string]any{"currency": "USD",
			"accounts": []map[string]any{{"name": "Wallet", "kind": "cash", "balance": 5000}, {"name": "Bank", "kind": "bank", "balance": 90000}},
			"goal":     map[string]any{"name": "Car", "icon": "car", "amount": 1200000, "monthly": monthly, "saved": 50000, "spends": true}}
	}
	c.mustDo("POST", "/api/start", 400, start(-1), nil)
	c.mustDo("POST", "/api/start", 400, map[string]any{"currency": "yen"}, nil)
	c.mustDo("POST", "/api/start", 204, start(20000), nil)
	c.mustDo("POST", "/api/start", 204, start(99999), nil) // sent twice

	var ov wallet.Overview
	c.mustDo("GET", "/api/wallet", 200, nil, &ov)
	if ov.Settings.Currency != "USD" || !ov.Settings.CurrencyChosen || !ov.Settings.AutoConfirm {
		t.Errorf("settings: %+v", ov.Settings)
	}
	if len(ov.Accounts) != 2 || ov.Accounts[0].Name != "Wallet" || ov.Accounts[0].Balance != 5000 || ov.Accounts[1].Balance != 90000 {
		t.Errorf("accounts: %+v", ov.Accounts)
	}
	var plan goals.Plan
	c.mustDo("GET", "/api/plan", 200, nil, &plan)
	if len(plan.Goals) != 1 || plan.Goals[0].Monthly != 20000 || plan.Goals[0].Saved != 50000 || !plan.Goals[0].Spends {
		t.Errorf("goals: %+v", plan.Goals)
	}

	// Its categories are in the user's language, though this came first.
	ja := newClient(t, ts)
	ja.headers["Accept-Language"] = "ja"
	ja.signup("ja@example.com")
	ja.mustDo("POST", "/api/start", 204, map[string]any{"currency": "JPY"}, nil)
	var jaWallet wallet.Overview
	ja.mustDo("GET", "/api/wallet", 200, nil, &jaWallet)
	if !slices.ContainsFunc(jaWallet.Categories, func(c wallet.Category) bool { return c.Name == "食費" }) {
		t.Errorf("categories: %+v", jaWallet.Categories)
	}

	// Someone who has been here before keeps what they had.
	b := newClient(t, ts)
	b.signup("b@example.com")
	b.mustDo("GET", "/api/wallet", 200, nil, &ov)
	b.mustDo("POST", "/api/transactions", 201, map[string]any{"kind": "expense", "amount": 100, "account_id": ov.Accounts[0].ID,
		"occurred_at": time.Now()}, nil)
	b.mustDo("POST", "/api/start", 204, start(20000), nil)
	b.mustDo("GET", "/api/wallet", 200, nil, &ov)
	if ov.Settings.Currency != "JPY" || len(ov.Accounts) != 1 {
		t.Errorf("a wallet in use was changed: %+v", ov)
	}
}

func TestShop(t *testing.T) {
	s := newSaver(t)
	now := time.Now().In(jst)
	at := now.Add(-time.Minute).Format("2006-01-02 15:04")
	old := now.AddDate(0, -8, 0).Format("2006-01-02 15:04")
	s.record("expense", old, 500, s.food, "ローソン")
	for _, amount := range []int64{100, 200} {
		s.record("expense", at, amount, s.food, "ローソン")
	}
	s.record("expense", at, 999, s.food, "ローソン 刈谷店") // another shop
	// Full-width spaces and case don't make another shop.
	s.record("expense", at, 300, s.food, "ローソン　")

	var sh wallet.Shop
	s.mustDo("GET", "/api/shops?tz=Asia/Tokyo&payee=%E3%83%AD%E3%83%BC%E3%82%BD%E3%83%B3", 200, nil, &sh)
	if sh.Records != 4 || len(sh.Months) != 6 || len(sh.Latest) != 4 || len(sh.Categories) != 1 || sh.Categories[0].Count != 4 {
		t.Fatalf("shop: %+v", sh)
	}
	if m := sh.Months[5]; m.Month != now.Format("2006-01") || m.Amount != 600 || m.Count != 3 {
		t.Errorf("this month: %+v", m)
	}
	s.mustDo("GET", "/api/shops", 400, nil, nil)

	var ov wallet.Overview
	s.mustDo("GET", "/api/wallet", 200, nil, &ov)
	i := slices.IndexFunc(ov.Categories, func(c wallet.Category) bool { return c.Name == "Convenience stores" })
	stores := ov.Categories[i].ID
	var changed struct{ Changed int }
	s.mustDo("PUT", "/api/shops/category", 200, map[string]any{"payee": "ローソン", "category_id": stores}, &changed)
	if changed.Changed != 4 {
		t.Errorf("changed %d", changed.Changed)
	}
	s.mustDo("PUT", "/api/shops/category", 400, map[string]any{"payee": "ローソン", "category_id": 999999}, nil)
	var rules wallet.Rules
	s.mustDo("GET", "/api/rules", 200, nil, &rules)
	if len(rules.Payees) != 1 || rules.Payees[0].CategoryID != stores {
		t.Errorf("rules: %+v", rules.Payees)
	}

	// More than 6 visits across months are all returned in Latest.
	for i := 1; i <= 5; i++ {
		prev := now.AddDate(0, -i, 0).Format("2006-01-02 15:04")
		s.record("expense", prev, int64(100*i), s.food, "ローソン")
	}
	s.mustDo("GET", "/api/shops?tz=Asia/Tokyo&payee=%E3%83%AD%E3%83%BC%E3%82%BD%E3%83%B3", 200, nil, &sh)
	if sh.Records != 9 || len(sh.Latest) != 9 {
		t.Fatalf("expected all 9 visits in latest, got records=%d latest=%d", sh.Records, len(sh.Latest))
	}

	// Another user has none of it.
	b := newClient(t, s.ts)
	b.signup("b@example.com")
	b.mustDo("GET", "/api/shops?payee=%E3%83%AD%E3%83%BC%E3%82%BD%E3%83%B3", 200, nil, &sh)
	if sh.Records != 0 {
		t.Errorf("another user's shop: %+v", sh)
	}
}

func TestAgain(t *testing.T) {
	s := newSaver(t)
	now := time.Now().In(jst)
	ago := func(days int) string { return now.AddDate(0, 0, -days).Format("2006-01-02 15:04") }
	for d := 1; d <= 3; d++ {
		s.record("expense", ago(d), int64(600+d), s.food, "社員食堂") // 601 the latest
	}
	s.record("expense", ago(1), 850, s.food, "")
	s.record("expense", ago(5), 850, s.food, "")
	s.record("expense", ago(5), 777, s.food, "") // once
	s.record("expense", ago(2), 100, s.food, "Once")
	s.record("expense", ago(80), 100, s.food, "Once") // long ago

	var got struct{ Again []wallet.Again }
	s.mustDo("GET", "/api/transactions/again", 200, nil, &got)
	want := []wallet.Again{
		{Kind: "expense", Payee: "社員食堂", Amount: 601, AccountID: s.bank.ID, CategoryID: s.food},
		{Kind: "expense", Amount: 850, AccountID: s.bank.ID, CategoryID: s.food},
	}
	if !slices.Equal(got.Again, want) {
		t.Errorf("again: %+v", got.Again)
	}
}

// A payment that waits says what to ask on the phone, and one answer files
// it and teaches the shop; the next there needs none when shops the app
// knows are filed by themselves.
func TestNotificationAsks(t *testing.T) {
	t.Parallel()
	ts := newTestServer(t)
	alice, bob := newClient(t, ts), newClient(t, ts)
	alice.signup("alice@example.com")
	bob.signup("bob@example.com")
	alice.mustDo("POST", "/api/start", 204, map[string]any{"currency": "JPY"}, nil)
	o := overview(t, alice)
	at := time.Now().Add(-72 * time.Hour)
	pay := func(after time.Duration, shop, text string) notify.Notification {
		return post(t, alice, notify.Incoming{Package: googleWallet, When: at.Add(after).UnixMilli(), Title: shop, Text: text + " with Visa •••• 1234"})[0]
	}
	first := pay(0, "Lawson", "¥550")
	ask := first.Ask
	if ask == nil || ask.TransactionID != *first.TransactionID || ask.Payee != "Lawson" || ask.Amount != 550 || len(ask.CategoryIDs) != 3 {
		t.Fatalf("asks %+v", ask)
	}
	if ask.CategoryIDs[0] != categoryID(t, o, "Convenience stores") {
		t.Errorf("guessed %v first", ask.CategoryIDs)
	}
	if again := pay(0, "Lawson", "¥550"); again.Ask != nil {
		t.Error("asked again for one sent twice")
	}
	if usd := pay(time.Hour, "Shop", "$5.00"); usd.Ask != nil {
		t.Errorf("asked about an amount in dollars: %+v", usd.Ask)
	}

	food := categoryID(t, o, "Food & Drinks")
	path := fmt.Sprintf("/api/transactions/%d/file", ask.TransactionID)
	bob.mustDo("POST", path, 404, map[string]any{"category_id": food}, nil)
	alice.mustDo("POST", path, 400, map[string]any{"category_id": 999999}, nil)
	var filed wallet.Transaction
	alice.mustDo("POST", path, 200, map[string]any{"category_id": food}, &filed)
	if filed.Status != "confirmed" || filed.CategoryID == nil || *filed.CategoryID != food {
		t.Errorf("filed %+v", filed)
	}
	// A second tap changes nothing.
	alice.mustDo("POST", path, 200, map[string]any{"category_id": ask.CategoryIDs[0]}, &filed)
	if *filed.CategoryID != food {
		t.Error("a second answer changed the first")
	}
	next := pay(30*time.Hour, "Lawson", "¥300")
	if next.Status != "payment" || next.Ask != nil {
		t.Errorf("asked about a shop it knows: %+v", next.Ask)
	}
}
