package server_test

import (
	"context"
	"strings"
	"testing"
	"time"

	"github.com/rudnam/wallet-app/internal/config"
	"github.com/rudnam/wallet-app/internal/goals"
	"github.com/rudnam/wallet-app/internal/wallet"
)

func TestWorth(t *testing.T) {
	ts, conn := newTestServerDB(t)
	me := newInvestor(t, newClient(t, ts), "a@example.com")
	var card wallet.Account
	me.want(201, "POST", "/api/accounts", map[string]any{"name": "Card", "kind": "credit_card"}, &card)
	record := func(kind, at string, amount, from int64, to any) {
		t.Helper()
		me.want(201, "POST", "/api/transactions", map[string]any{"kind": kind, "amount": amount, "account_id": from, "to_account_id": to,
			"occurred_at": jstTime(at)}, nil)
	}
	var fund wallet.Fund
	me.want(201, "POST", "/api/accounts/"+itoa(me.broker.ID)+"/funds", map[string]any{"name": "World"}, &fund)
	record("income", "2026-03-20 09:00", 50000, me.bank.ID, nil)
	record("expense", "2026-05-31 23:30", 20000, card.ID, nil) // the 31st in Japan, not in UTC
	record("transfer", "2026-06-10 09:00", 20000, me.bank.ID, card.ID)
	me.want(201, "POST", "/api/transactions", map[string]any{"kind": "transfer", "amount": 30000, "account_id": me.bank.ID,
		"to_account_id": me.broker.ID, "occurred_at": jstTime("2026-06-11 09:00"), "fund_id": fund.ID}, nil)
	me.want(200, "PUT", "/api/funds/"+itoa(fund.ID)+"/value", map[string]any{"value": 36000, "at": jstTime("2026-07-01 09:00")}, nil)

	var user int64
	if err := conn.QueryRow(`SELECT id FROM users`).Scan(&user); err != nil {
		t.Fatal(err)
	}
	jst := time.FixedZone("JST", 9*3600)
	w, err := wallet.NewStore(conn).Worth(context.Background(), user, jstTime("2026-07-31 12:00"), jst)
	if err != nil {
		t.Fatal(err)
	}
	// The starting 100,000 was there from the first record; paying the card
	// and buying the fund change nothing, and its rise does.
	want := []wallet.WorthPoint{{Day: "2026-03-20", Value: 150000}, {Day: "2026-03-31", Value: 150000}, {Day: "2026-04-30", Value: 150000},
		{Day: "2026-05-31", Value: 130000}, {Day: "2026-06-30", Value: 130000}, {Day: "2026-07-31", Value: 136000}}
	if len(w.Months) != len(want) {
		t.Fatalf("months: %+v", w.Months)
	}
	for i := range want {
		if w.Months[i] != want[i] {
			t.Errorf("month %d: %+v, want %+v", i, w.Months[i], want[i])
		}
	}
	if d := w.Days; len(d) != 31 || d[0] != (wallet.WorthPoint{Day: "2026-07-01", Value: 136000}) || d[30].Value != 136000 {
		t.Errorf("days: %+v", d)
	}

	// Archived accounts leave it, all the way back; another user has none of it.
	me.want(200, "PUT", "/api/accounts/"+itoa(me.broker.ID), map[string]any{"name": "PayPay証券", "kind": "investment", "archived": true}, nil)
	me.want(200, "GET", "/api/worth?tz=Asia/Tokyo", nil, &w)
	if got := w.Months[len(w.Months)-1].Value; got != 100000 {
		t.Errorf("without the archived account: %d", got)
	}
	me.want(400, "GET", "/api/worth?tz=Nowhere", nil, nil)
	other := newClient(t, ts)
	other.signup("b@example.com")
	if other.do("GET", "/api/worth", nil, &w); len(w.Months) != 1 || len(w.Days) != 1 || w.Months[0].Value != 0 {
		t.Errorf("a new user's: %+v", w)
	}
}

func TestGoals(t *testing.T) {
	ts, conn := newTestServerDB(t)
	me := newInvestor(t, newClient(t, ts), "a@example.com")
	month := func(n int) string {
		now := time.Now().UTC()
		return time.Date(now.Year(), now.Month()+time.Month(n), 1, 0, 0, 0, 0, time.UTC).Format("2006-01")
	}
	var plan goals.Plan
	get := func() goals.Plan {
		t.Helper()
		plan = goals.Plan{}
		me.want(200, "GET", "/api/plan", nil, &plan)
		return plan
	}
	if p := get(); len(p.Goals) != 0 || p.Settings.Growth != 300 || p.Settings.Monthly != nil || len(p.Ahead) < 50 || p.Ahead[0].Value != 100000 {
		t.Errorf("a new plan: %+v", p)
	}

	car := map[string]any{"name": " Car ", "icon": "car", "amount": 100000, "follows": "set_aside", "monthly": 30000, "spends": true}
	var g goals.Goal
	me.want(201, "POST", "/api/goals", car, &g)
	path := "/api/goals/" + itoa(g.ID)
	me.want(201, "POST", path+"/deposits", map[string]any{"amount": 20000}, &g)
	// 80,000 left at 30,000 a month: the third month from now.
	if g.Name != "Car" || g.Saved != 20000 || g.Ready == nil || *g.Ready != month(3) || g.NextAdd != nil || len(g.Deposits) != 1 {
		t.Errorf("the car: %+v", g)
	}
	me.want(400, "POST", path+"/deposits", map[string]any{"amount": -20001}, nil)
	me.want(400, "POST", path+"/deposits", map[string]any{"amount": 0}, nil)
	me.want(201, "POST", path+"/deposits", map[string]any{"amount": -5000}, &g)
	me.want(400, "DELETE", path+"/deposits/"+itoa(g.Deposits[1].ID), nil, nil) // 5,000 of it was taken out
	me.want(204, "DELETE", path+"/deposits/"+itoa(g.Deposits[0].ID), nil, nil)

	for _, bad := range []map[string]any{
		{"name": "", "amount": 1, "follows": "worth"},
		{"name": "x", "amount": 0, "follows": "worth"},
		{"name": "x", "amount": 1, "follows": "luck"},
		{"name": "x", "amount": 1, "follows": "account"},
		{"name": "x", "amount": 1, "follows": "account", "account_id": 999},
		{"name": "x", "amount": 1, "follows": "set_aside", "monthly": 1, "add_day": 32},
		{"name": "x", "amount": 1, "follows": "set_aside", "monthly": -1},
	} {
		me.want(400, "POST", "/api/goals", bad, nil)
	}

	// One that follows an account, and one that follows everything, which
	// drops by the car's price when it's bought.
	me.want(201, "POST", "/api/goals", map[string]any{"name": "Rainy day", "amount": 300000, "follows": "account", "account_id": me.bank.ID, "monthly": 100000}, nil)
	me.want(201, "POST", "/api/goals", map[string]any{"name": "First", "amount": 500000, "follows": "worth", "monthly": 5}, nil)
	me.want(204, "PUT", "/api/plan", map[string]any{"monthly": 100000, "growth": 0, "birth_year": 1990}, nil)
	p := get()
	if len(p.Goals) != 3 || p.Goals[0].Name != "Rainy day" || p.Goals[0].Saved != 100000 || *p.Goals[0].Ready != month(2) {
		t.Fatalf("goals: %+v", p.Goals)
	}
	// 100,000 + 100,000 a month − 100,000 in the third month.
	if g := p.Goals[2]; g.Name != "First" || g.Monthly != 0 || *g.Ready != month(5) || *g.WorthThen != 500000 {
		t.Errorf("everything: %+v", g)
	}
	if a := p.Ahead; a[3].Value != 400000 || a[4].Value != 400000 || a[5].Month != month(5) {
		t.Errorf("ahead: %+v", a[:6])
	}
	if *p.Settings.BirthYear != 1990 || *p.Settings.Monthly != 100000 {
		t.Errorf("settings: %+v", p.Settings)
	}
	me.want(400, "PUT", "/api/plan", map[string]any{"growth": 5000}, nil)
	me.want(400, "PUT", "/api/plan", map[string]any{"growth": 0, "birth_year": 1800}, nil)
	// Saving nothing, neither is ever ready.
	me.want(204, "PUT", "/api/plan", map[string]any{"monthly": 0, "growth": 0}, nil)
	if g := get().Goals[2]; g.Ready != nil || g.WorthThen != nil {
		t.Errorf("never: %+v", g)
	}

	// Done: no longer ahead, last in the list, and back again.
	car["done"] = true
	me.want(200, "PUT", path, car, &g)
	if g.DoneAt == nil || g.Ready != nil {
		t.Errorf("done: %+v", g)
	}
	if p := get(); p.Goals[2].ID != g.ID {
		t.Errorf("done isn't last: %+v", p.Goals)
	}
	car["done"] = false
	me.want(200, "PUT", path, car, &g)
	if g.DoneAt != nil || g.Saved != 20000 {
		t.Errorf("not done after all: %+v", g)
	}

	// Deleting its account leaves the goal, with nothing saved.
	me.want(204, "DELETE", "/api/accounts/"+itoa(me.bank.ID), nil, nil)
	for _, g := range get().Goals {
		if g.Name == "Rainy day" && (g.AccountID != nil || g.Saved != 0) {
			t.Errorf("without its account: %+v", g)
		}
	}

	// Nobody else's to see or change.
	other := newClient(t, ts)
	other.signup("b@example.com")
	for _, c := range []struct{ method, path string }{
		{"PUT", path}, {"DELETE", path}, {"POST", path + "/deposits"}, {"DELETE", path + "/deposits/" + itoa(g.Deposits[0].ID)},
	} {
		body := any(car)
		if c.path == path+"/deposits" {
			body = map[string]any{"amount": 1}
		} else if c.method == "DELETE" {
			body = nil
		}
		if code := other.do(c.method, c.path, body, nil); code != 404 {
			t.Errorf("%s %s by another user: %d", c.method, c.path, code)
		}
	}
	other.do("GET", "/api/plan", nil, &plan)
	me.want(204, "DELETE", path, nil, nil)
	me.want(404, "DELETE", path, nil, nil)
	var left int
	if err := conn.QueryRow(`SELECT count(*) FROM goal_deposits`).Scan(&left); err != nil || left != 0 {
		t.Errorf("deposits left: %d %v", left, err)
	}
}

// A goal's monthly amount is put aside by itself on its day, once each
// month and only up to what the goal needs.
func TestGoalAddsByItself(t *testing.T) {
	ts, conn := newTestServerDB(t)
	me := newInvestor(t, newClient(t, ts), "a@example.com")
	st := goals.NewStore(conn, wallet.NewStore(conn))
	var g goals.Goal
	in := map[string]any{"name": "Car", "amount": 100000, "follows": "set_aside", "monthly": 40000, "add_day": 31}
	me.want(201, "POST", "/api/goals", in, &g)
	today := time.Now().In(time.FixedZone("JST", 9*3600)).Format("2006-01-02")
	if g.NextAdd == nil || *g.NextAdd <= today || g.Saved != 0 {
		t.Fatalf("next: %+v", g)
	}
	if _, err := conn.Exec(`UPDATE goals SET next_add = '2026-01-31'`); err != nil {
		t.Fatal(err)
	}
	run := func(at string) {
		t.Helper()
		if err := st.AddMonthly(context.Background(), jstTime(at)); err != nil {
			t.Fatal(err)
		}
	}
	state := func() (n int, sum int64, next string) {
		t.Helper()
		if err := conn.QueryRow(`SELECT count(*), COALESCE(sum(amount), 0) FROM goal_deposits`).Scan(&n, &sum); err != nil {
			t.Fatal(err)
		}
		if err := conn.QueryRow(`SELECT next_add FROM goals`).Scan(&next); err != nil {
			t.Fatal(err)
		}
		return
	}
	run("2026-01-30 23:59")
	if n, _, _ := state(); n != 0 {
		t.Errorf("early: %d", n)
	}
	run("2026-01-31 00:10")
	run("2026-01-31 01:10")
	if n, sum, next := state(); n != 1 || sum != 40000 || next != "2026-02-28" {
		t.Errorf("on the day: %d, %d, next %s", n, sum, next)
	}
	// The server was off for February and March: both are caught up, and
	// the last is only what's missing.
	run("2026-04-02 09:00")
	if n, sum, next := state(); n != 3 || sum != 100000 || next != "2026-04-30" {
		t.Errorf("caught up: %d, %d, next %s", n, sum, next)
	}
	run("2026-05-02 09:00")
	if n, _, _ := state(); n != 3 {
		t.Errorf("past the amount: %d", n)
	}
	// A new monthly amount keeps the day; without a day, nothing is added.
	in["monthly"], in["add_day"] = 50000, nil
	me.want(200, "PUT", "/api/goals/"+itoa(g.ID), in, &g)
	if g.NextAdd != nil {
		t.Errorf("turned off: %+v", g)
	}
}

func TestGoalTools(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	var tok struct{ Token string }
	c.do("POST", "/api/mcp/tokens", map[string]string{"name": "Claude"}, &tok)
	car, msg := tool(t, ts.URL, tok.Token, "create_goal", map[string]any{"name": "Car", "amount": "1200000", "follows": "set_aside", "monthly": "100000"})
	if msg != "" || car["saved"] != "0" || car["ready"] == nil {
		t.Fatalf("create_goal: %v %q", car, msg)
	}
	id := car["id"]
	if g, msg := tool(t, ts.URL, tok.Token, "add_to_goal", map[string]any{"goal_id": id, "amount": "300000"}); msg != "" || g["percent"] != float64(25) {
		t.Errorf("add_to_goal: %v %q", g, msg)
	}
	if g, msg := tool(t, ts.URL, tok.Token, "update_goal", map[string]any{"goal_id": id, "add_day": 25}); msg != "" || g["add_day"] != float64(25) || g["name"] != "Car" || g["monthly"] != "100000" {
		t.Errorf("update_goal: %v %q", g, msg)
	}
	if l, msg := tool(t, ts.URL, tok.Token, "list_goals", map[string]any{"time_zone": "Asia/Tokyo"}); msg != "" || len(l["goals"].([]any)) != 1 {
		t.Errorf("list_goals: %v %q", l, msg)
	}
	if _, msg := tool(t, ts.URL, tok.Token, "update_goal", map[string]any{"goal_id": 99, "name": "x"}); !strings.Contains(msg, "no such goal") {
		t.Errorf("another goal: %q", msg)
	}
	if _, msg := tool(t, ts.URL, tok.Token, "delete_goal", map[string]any{"goal_id": id}); msg != "" {
		t.Errorf("delete_goal: %q", msg)
	}
}

func TestDemoHasGoals(t *testing.T) {
	ts := newTestServer(t, func(c *config.Config) { c.Demo = true })
	c := newClient(t, ts)
	startDemo(t, c, "ja")
	var p goals.Plan
	c.do("GET", "/api/plan?tz=Asia/Tokyo", nil, &p)
	if len(p.Goals) != 3 || p.Goals[0].Name != "車" || p.Settings.Usual == 0 || p.Settings.BirthYear == nil {
		t.Fatalf("plan: %+v", p)
	}
	for _, g := range p.Goals {
		if g.Ready == nil {
			t.Errorf("%s is never ready", g.Name)
		} else {
			t.Log(g.Name, g.Saved, *g.Ready, *g.WorthThen)
		}
	}
	t.Log(p.Settings.Usual, len(p.Ahead), p.Past)
}
