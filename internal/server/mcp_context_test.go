package server_test

import (
	"fmt"
	"strings"
	"testing"
	"time"

	"github.com/rudnam/wallet-app/internal/goals"
	"github.com/rudnam/wallet-app/internal/wallet"
)

// agent is a user with a bank account and an assistant connected to it.
type agent struct {
	*saver
	token string
}

func newAgent(t *testing.T) *agent {
	t.Helper()
	a := &agent{saver: newSaver(t)}
	var tok mcpToken
	a.mustDo("POST", "/api/mcp/tokens", 201, map[string]string{"name": "test"}, &tok)
	a.token = tok.Token
	return a
}

func (a *agent) wallet() *wallet.Store { return wallet.NewStore(a.conn) }

func (a *agent) call(name string, args map[string]any) map[string]any {
	a.t.Helper()
	res, msg := tool(a.t, a.ts.URL, a.token, name, args)
	if msg != "" {
		a.t.Fatalf("%s: %s", name, msg)
	}
	return res
}

func (a *agent) refused(name string, args map[string]any, why string) {
	a.t.Helper()
	if _, msg := tool(a.t, a.ts.URL, a.token, name, args); !strings.Contains(msg, why) {
		a.t.Errorf("%s %v: %q, want %q", name, args, msg, why)
	}
}

// spend is a record days ago.
func (a *agent) spend(kind string, days int, amount, category int64, payee string) int64 {
	a.t.Helper()
	var r struct{ ID int64 }
	a.mustDo("POST", "/api/transactions", 201, map[string]any{"kind": kind, "amount": amount, "account_id": a.bank.ID, "category_id": category,
		"occurred_at": time.Now().AddDate(0, 0, -days), "payee": payee}, &r)
	return r.ID
}

func rows(v any) []map[string]any {
	out := []map[string]any{}
	for _, r := range v.([]any) {
		out = append(out, r.(map[string]any))
	}
	return out
}

// The first call says where the user stands, not just what they have.
func TestOverviewTool(t *testing.T) {
	t.Parallel()
	a := newAgent(t)
	empty := a.call("get_overview", nil)
	if empty["payday"] != nil || len(rows(empty["goals"])) != 0 || len(rows(empty["budgets"])) != 0 || empty["today"] == "" {
		t.Errorf("a new user's: %v", empty)
	}
	a.spend("income", 0, 300000, a.salary, "Acme")
	a.spend("expense", 0, 1200, a.food, "Doutor")
	a.goal("Trip", 180000, 20000, nil)
	a.call("create_budget", map[string]any{"name": "Everything", "amount": "100000"})
	a.call("create_upcoming_payment", map[string]any{"name": "Card", "amount": "46770", "account_id": a.bank.ID, "due_date": time.Now().AddDate(0, 0, 3).Format("2006-01-02")})
	a.call("create_upcoming_payment", map[string]any{"name": "Later", "amount": "100", "account_id": a.bank.ID, "due_date": time.Now().AddDate(0, 0, 40).Format("2006-01-02")})

	o := a.call("get_overview", map[string]any{"time_zone": "Asia/Tokyo"})
	if w := o["net_worth"].(map[string]any); w["now"] != "298800" {
		t.Errorf("net worth %v", w)
	}
	if b := rows(o["budgets"]); len(b) != 1 || b[0]["limit"] != "100000" {
		t.Errorf("budgets %v", b)
	}
	if g := rows(o["goals"]); len(g) != 1 || g[0]["name"] != "Trip" {
		t.Errorf("goals %v", g)
	}
	if due := rows(o["due_in_two_weeks"]); len(due) != 1 || due[0]["name"] != "Card" || due[0]["amount"] != "46770" {
		t.Errorf("due %v", due)
	}
	if o["this_month"].(map[string]any)["month"] == "" || o["savings_plan"] == nil || o["duplicates_set_aside"] != float64(0) {
		t.Errorf("overview %v", o)
	}
	a.refused("get_overview", map[string]any{"time_zone": "Mars/Base"}, "time_zone")
}

func TestSavingsPlanTool(t *testing.T) {
	t.Parallel()
	a := newAgent(t)
	p := a.call("set_savings_plan", map[string]any{"monthly": "60000", "growth_percent": 2.5, "birth_year": 1998})["plan"].(map[string]any)
	if p["saving_each_month"] != "60000" || p["follows_usual"] != false || p["growth_percent_a_year"] != 2.5 || p["birth_year"] != float64(1998) {
		t.Errorf("plan %v", p)
	}
	// Only what's given changes, and null goes back to the usual.
	l := a.call("set_savings_plan", map[string]any{"monthly": nil})
	if p := l["plan"].(map[string]any); p["follows_usual"] != true || p["growth_percent_a_year"] != 2.5 || p["birth_year"] != float64(1998) {
		t.Errorf("back to the usual: %v", p)
	}
	if len(rows(l["ahead"])) == 0 {
		t.Error("nothing ahead")
	}
	a.refused("set_savings_plan", map[string]any{"growth_percent": 40}, "growth")
	a.refused("set_savings_plan", map[string]any{}, "to change")
	a.refused("set_savings_plan", map[string]any{"monthly": "lots"}, "monthly")
}

func TestProgressTools(t *testing.T) {
	t.Parallel()
	a := newAgent(t)
	a.spend("income", 0, 300000, a.salary, "Acme")
	a.spend("expense", 0, 5000, a.food, "Doutor")
	w := a.call("net_worth", nil)
	if days := rows(w["days"]); w["now"] != "295000" || days[len(days)-1]["net_worth"] != "295000" {
		t.Errorf("net worth %v", w)
	}
	m := a.call("month_review", nil)
	if m["income"] != "300000" || m["spent"] != "5000" || m["left_over"] != "295000" || m["still_going"] != true {
		t.Errorf("this month %v", m)
	}
	a.refused("month_review", map[string]any{"month": "2999-01"}, "month")
	a.refused("month_review", map[string]any{"month": "June"}, "month")
	if p := a.call("payday", nil)["payday"].(map[string]any); p["amount"] != "300000" || p["left_to_spend"] != "295000" {
		t.Errorf("payday %v", p)
	}
	a.refused("share_pay", map[string]any{"pay_id": 999, "goals": []any{}}, "no such pay")
}

// A month is told against the three before it, main categories only.
func TestMonth(t *testing.T) {
	t.Parallel()
	a := newAgent(t)
	for _, day := range []string{"2026-03-01 09:00", "2026-04-10 09:00", "2026-05-10 09:00"} {
		a.record("expense", day, 10000, a.food, "Izakaya")
	}
	a.record("income", "2026-06-01 09:00", 200000, a.salary, "Acme")
	a.record("expense", "2026-06-10 09:00", 16000, a.food, "Izakaya")
	june := time.Date(2026, 6, 1, 0, 0, 0, 0, jst)
	m, err := a.app.Month(t.Context(), a.id, june, june.AddDate(0, 0, 20), jst)
	if err != nil {
		t.Fatal(err)
	}
	if m.Month != "2026-06" || m.Income != 200000 || m.Spent != 16000 || m.LeftOver != 184000 || len(m.Changed) != 1 || m.Changed[0].Usual != 10000 || m.Changed[0].Spent != 16000 {
		t.Errorf("June: %+v", m)
	}
	// The first month has nothing before it to say what's usual.
	if m, err = a.app.Month(t.Context(), a.id, june.AddDate(0, -3, 0), june, jst); err != nil || len(m.Changed) != 0 || m.Spent != 10000 {
		t.Errorf("March: %+v %v", m, err)
	}
}

func TestSharePayTool(t *testing.T) {
	t.Parallel()
	a := newAgent(t)
	for _, days := range []int{62, 32, 2} {
		a.spend("income", days, 300000, a.salary, "Acme")
	}
	trip := a.goal("Trip", 180000, 20000, nil)
	p, ok := a.call("payday", nil)["payday"].(map[string]any)
	if !ok {
		t.Fatal("no payday after three pays")
	}
	parts := []any{map[string]any{"goal_id": trip.ID, "amount": "25000"}}
	for range 2 { // again changes nothing
		s := a.call("share_pay", map[string]any{"pay_id": p["pay_id"], "goals": parts})["payday"].(map[string]any)
		if g := rows(s["goals"]); s["shared_out"] != true || len(g) != 1 || g[0]["put_aside"] != "25000" {
			t.Errorf("shared: %v", s)
		}
	}
	var plan struct{ Goals []goals.Goal }
	a.mustDo("GET", "/api/plan", 200, nil, &plan)
	if plan.Goals[0].Saved != 25000 {
		t.Errorf("saved %d", plan.Goals[0].Saved)
	}
	a.refused("share_pay", map[string]any{"pay_id": p["pay_id"], "goals": []any{map[string]any{"goal_id": 999, "amount": "1"}}}, "goal")
}

func TestShopTools(t *testing.T) {
	t.Parallel()
	a := newAgent(t)
	groceries := int64(a.call("create_category", map[string]any{"name": "Snacks", "kind": "expense", "icon": "gift", "color": "#c2410c"})["id"].(float64))
	a.refused("create_category", map[string]any{"name": "X", "kind": "expense", "icon": "unicorn"}, "icon")
	a.refused("update_category", map[string]any{"category_id": groceries, "color": "red"}, "color")
	first := a.spend("expense", 3, 480, a.food, "Doutor")
	a.spend("expense", 2, 520, a.food, "Doutor")

	s := a.call("get_shop", map[string]any{"payee": "doutor"})
	if c := rows(s["categories"]); s["records"] != float64(2) || len(rows(s["latest"])) != 2 || len(c) != 1 || c[0]["category"] != "Food & Drinks" {
		t.Errorf("shop %v", s)
	}
	if r := a.call("set_shop_category", map[string]any{"payee": "Doutor", "category_id": groceries, "past_records": true}); r["changed_records"] != float64(2) {
		t.Errorf("refiled %v", r)
	}
	if r := rows(a.call("list_rules", nil)["shops"]); len(r) != 1 || r[0]["category"] != "Snacks" {
		t.Errorf("rules %v", r)
	}
	a.call("set_shop_category", map[string]any{"payee": "Doutor", "category_id": nil})
	if r := rows(a.call("list_rules", nil)["shops"]); len(r) != 0 {
		t.Errorf("a forgotten shop: %v", r)
	}
	a.refused("set_shop_category", map[string]any{"payee": "Doutor", "category_id": 999}, "no such category")
	a.refused("set_card_account", map[string]any{"card": "Visa 1234", "account_id": a.bank.ID}, "no such card")
	if _, err := a.conn.Exec(`INSERT INTO source_rules (user_id, source, account_id) VALUES ($1, 'Visa 1234', $2)`, a.id, a.bank.ID); err != nil {
		t.Fatal(err)
	}
	a.call("set_card_account", map[string]any{"card": "Visa 1234", "account_id": a.bank.ID})
	if r := rows(a.call("list_rules", nil)["cards"]); len(r) != 1 || r[0]["account"] != "Bank" {
		t.Errorf("cards %v", r)
	}

	// A payment to check, filed.
	if _, err := a.conn.Exec(`UPDATE transactions SET status = 'review', category_id = NULL WHERE id = $1`, first); err != nil {
		t.Fatal(err)
	}
	if r := rows(a.call("list_records", map[string]any{"status": "review"})["records"]); len(r) != 1 || r[0]["id"] != float64(first) {
		t.Fatalf("to check: %v", r)
	}
	for range 2 {
		if r := a.call("confirm_record", map[string]any{"record_id": first, "category_id": a.food}); r["status"] != "confirmed" || r["category"] != "Food & Drinks" {
			t.Errorf("confirmed %v", r)
		}
	}
	a.refused("confirm_record", map[string]any{"record_id": first, "category_id": groceries}, "already")
	a.refused("confirm_record", map[string]any{"record_id": 9999, "category_id": a.food}, "no such record")
	a.refused("list_records", map[string]any{"status": "maybe"}, "status")

	// One set aside as a duplicate, and brought back.
	second := a.spend("expense", 3, 480, a.food, "Doutor")
	if _, err := a.conn.Exec(`UPDATE transactions SET status = 'review', duplicate_of_id = $1 WHERE id = $2`, first, second); err != nil {
		t.Fatal(err)
	}
	if ok, err := a.wallet().SetAside(t.Context(), a.id, second); err != nil || !ok {
		t.Fatal(ok, err)
	}
	d := rows(a.call("list_duplicates", nil)["duplicates"])
	if len(d) != 1 || d[0]["looks_like"].(map[string]any)["id"] != float64(first) {
		t.Fatalf("duplicates %v", d)
	}
	a.call("restore_records", map[string]any{"record_ids": []any{d[0]["id"]}})
	if d := rows(a.call("list_duplicates", nil)["duplicates"]); len(d) != 0 {
		t.Errorf("after restoring: %v", d)
	}
}

func TestRecurringTools(t *testing.T) {
	t.Parallel()
	a := newAgent(t)
	now := time.Now()
	for n := range 4 {
		a.spend("expense", int(now.Sub(now.AddDate(0, -n, -1)).Hours()/24), 1590, a.food, "Netflix")
	}
	found := rows(a.call("find_recurring_payments", nil)["found"])
	if len(found) != 1 || found[0]["amount"] != "1590" || found[0]["repeats_months"] != float64(1) {
		t.Fatalf("found %v", found)
	}
	a.call("dismiss_recurring_payment", map[string]any{"key": found[0]["key"]})
	if f := rows(a.call("find_recurring_payments", nil)["found"]); len(f) != 0 {
		t.Errorf("after dismissing: %v", f)
	}
}

func TestFundTools(t *testing.T) {
	t.Parallel()
	a := newAgent(t)
	acc := a.call("create_account", map[string]any{"name": "NISA", "kind": "investment"})["id"]
	f := a.call("add_fund", map[string]any{"account_id": acc, "name": "World", "opening_cost": "10000", "value": "12000"})
	if h := a.call("investment_history", map[string]any{"account_id": acc}); h["value"] != "12000" || h["gain"] != "2000" || len(rows(h["funds"])) != 1 || len(rows(h["history"])) == 0 {
		t.Errorf("history %v", h)
	}
	a.refused("investment_history", map[string]any{"account_id": a.bank.ID}, "no such investment account")
	if u := a.call("update_fund", map[string]any{"fund_id": f["id"], "name": "All Country"}); u["name"] != "All Country" || u["put_in"] != "10000" {
		t.Errorf("updated %v", u)
	}
	a.refused("delete_account", map[string]any{"account_id": acc}, "records or funds")
	a.call("delete_fund", map[string]any{"fund_id": f["id"]})
	a.call("delete_account", map[string]any{"account_id": acc})
	a.refused("delete_account", map[string]any{"account_id": acc}, "no such account")
	a.spend("expense", 0, 100, a.food, "Doutor")
	a.refused("delete_account", map[string]any{"account_id": a.bank.ID}, "records or funds")
}

// Nothing of another user's is read or changed.
func TestNewToolsKeepToTheUser(t *testing.T) {
	t.Parallel()
	a := newAgent(t)
	mine := a.spend("expense", 0, 480, a.food, "Doutor")
	bob := newClient(t, a.ts)
	bob.signup("b@example.com")
	var tok mcpToken
	bob.mustDo("POST", "/api/mcp/tokens", 201, map[string]string{"name": "test"}, &tok)
	for name, args := range map[string]map[string]any{
		"confirm_record":     {"record_id": mine, "category_id": a.food},
		"set_shop_category":  {"payee": "Doutor", "category_id": a.food},
		"set_card_account":   {"card": "Visa", "account_id": a.bank.ID},
		"investment_history": {"account_id": a.bank.ID},
		"delete_account":     {"account_id": a.bank.ID},
		"delete_fund":        {"fund_id": 1},
	} {
		if r, msg := tool(t, a.ts.URL, tok.Token, name, args); !strings.Contains(msg, "no such") {
			t.Errorf("%s reached another user's: %v %q", name, r, msg)
		}
	}
	if s, _ := tool(t, a.ts.URL, tok.Token, "get_shop", map[string]any{"payee": "Doutor"}); fmt.Sprint(s["records"]) != "0" {
		t.Errorf("another user's shop: %v", s)
	}
}
