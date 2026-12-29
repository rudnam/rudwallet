package server_test

import (
	"strings"
	"testing"
	"time"
)

// An assistant adds and corrects records, accounts and categories, and
// reads totals and tags, through the MCP tools.
func TestMCPRecordTools(t *testing.T) {
	t.Parallel()
	ts := newTestServer(t)
	alice, bob := newClient(t, ts), newClient(t, ts)
	alice.signup("alice@example.com")
	bob.signup("bob@example.com")
	var tok mcpToken
	if code := alice.do("POST", "/api/mcp/tokens", map[string]string{"name": "Claude"}, &tok); code != 201 {
		t.Fatalf("create token: %d", code)
	}
	call := func(name string, args map[string]any) (map[string]any, string) {
		t.Helper()
		return tool(t, ts.URL, tok.Token, name, args)
	}
	o := overview(t, alice)
	cash := o.Accounts[0].ID
	health, salary := categoryID(t, o, "Health"), categoryID(t, o, "Salary")

	// A new account, with what it holds now.
	acct, msg := call("create_account", map[string]any{"name": " Bank ", "kind": "bank", "balance": "50000"})
	if acct["name"] != "Bank" || acct["balance"] != "50000" {
		t.Fatalf("create account %v %q", acct, msg)
	}
	bank := int64(acct["id"].(float64))
	if _, msg := call("create_account", map[string]any{"name": "X", "kind": "piggy"}); !strings.Contains(msg, "kind must be") {
		t.Errorf("bad kind: %q", msg)
	}

	// Records are added, counted in balances, and not twice with a client_id.
	exp, msg := call("create_record", map[string]any{
		"kind": "expense", "amount": "1,200", "account_id": cash, "category_id": health,
		"occurred_at": "2026-10-05", "payee": " スギ薬局 ", "tags": []string{"#Trip"}, "client_id": "a1"})
	if exp["amount"] != "1200" || exp["payee"] != "スギ薬局" || exp["status"] != "confirmed" || exp["tags"].([]any)[0] != "Trip" {
		t.Fatalf("create expense %v %q", exp, msg)
	}
	again, _ := call("create_record", map[string]any{"kind": "expense", "amount": "1200", "account_id": cash, "client_id": "a1"})
	if again["id"] != exp["id"] {
		t.Errorf("client_id repeated added another record: %v", again)
	}
	inc, _ := call("create_record", map[string]any{"kind": "income", "amount": "300000", "account_id": bank, "category_id": salary, "occurred_at": "2026-10-25T09:00:00+09:00"})
	if inc["kind"] != "income" || !sameTime(inc["occurred_at"], "2026-10-25T00:00:00Z") {
		t.Errorf("create income %v", inc)
	}
	tr, msg := call("create_record", map[string]any{"kind": "transfer", "amount": "10000", "account_id": bank, "to_account_id": cash, "occurred_at": "2026-10-26"})
	if tr["kind"] != "transfer" {
		t.Errorf("create transfer %v %q", tr, msg)
	}
	for _, bad := range []struct {
		args map[string]any
		want string
	}{
		{map[string]any{"kind": "expense", "amount": "0", "account_id": cash}, "above zero"},
		{map[string]any{"kind": "expense", "amount": "lots", "account_id": cash}, "decimal"},
		{map[string]any{"kind": "expense", "amount": "5", "account_id": cash, "category_id": salary}, "income category"},
		{map[string]any{"kind": "transfer", "amount": "5", "account_id": cash}, "two different accounts"},
		{map[string]any{"kind": "refund", "amount": "5", "account_id": cash}, "expense, income or transfer"},
		{map[string]any{"kind": "expense", "amount": "5", "account_id": overview(t, bob).Accounts[0].ID}, "no such account"},
		{map[string]any{"kind": "expense", "amount": "5", "account_id": cash, "occurred_at": "yesterday"}, "occurred_at"},
	} {
		if _, msg := call("create_record", bad.args); !strings.Contains(msg, bad.want) {
			t.Errorf("create %v: %q, want %q", bad.args, msg, bad.want)
		}
	}
	ov, _ := call("get_overview", nil)
	for _, a := range ov["accounts"].([]any) {
		a := a.(map[string]any)
		if a["id"] == float64(bank) && a["balance"] != "340000" {
			t.Errorf("bank balance %v", a)
		}
	}
	if recs, _ := call("list_records", map[string]any{}); len(recs["records"].([]any)) != 3 {
		t.Errorf("records %v", recs)
	}

	// Corrections change only what's given.
	id := exp["id"]
	up, msg := call("update_record", map[string]any{"record_id": id, "amount": "1500", "note": "cold medicine", "category_id": nil})
	if up["amount"] != "1500" || up["note"] != "cold medicine" || up["category_id"] != nil || up["payee"] != "スギ薬局" || len(up["tags"].([]any)) != 1 {
		t.Errorf("update %v %q", up, msg)
	}
	if up, _ = call("update_record", map[string]any{"record_id": id, "tags": []string{}, "occurred_at": "2026-10-06"}); len(up["tags"].([]any)) != 0 || !sameTime(up["occurred_at"], "2026-10-06T00:00:00Z") {
		t.Errorf("clear tags %v", up)
	}
	if _, msg := call("update_record", map[string]any{"record_id": tr["id"], "category_id": health}); !strings.Contains(msg, "no category") {
		t.Errorf("categorised a transfer: %q", msg)
	}
	if _, msg := call("update_record", map[string]any{"record_id": 999999, "note": "x"}); !strings.Contains(msg, "no such record") {
		t.Errorf("update missing: %q", msg)
	}

	// Totals and tags.
	call("update_record", map[string]any{"record_id": id, "tags": []string{"pharmacy"}})
	st, msg := call("income_and_spending", map[string]any{"from": "2026-10-01", "to": "2026-11-01", "time_zone": "Asia/Tokyo"})
	if st["spent"] != "1500" || st["income"] != "300000" || st["left"] != "298500" || len(st["days"].([]any)) != 2 {
		t.Errorf("income and spending %v %q", st, msg)
	}
	// Plain dates are the time zone's: 07:30 on the 1st in Tokyo is still the
	// 30th in UTC.
	early, _ := call("create_record", map[string]any{"kind": "expense", "amount": "70", "account_id": cash, "occurred_at": "2026-12-01T07:30:00+09:00", "category_id": health})
	december := map[string]any{"from": "2026-12-01", "to": "2027-01-01"}
	for zone, want := range map[string]string{"": "0", "Asia/Tokyo": "70"} {
		december["time_zone"] = zone
		if st, msg := call("income_and_spending", december); st["spent"] != want {
			t.Errorf("December in %q: spent %v %q, want %s", zone, st["spent"], msg, want)
		}
		if st, msg := call("spending_by_category", december); st["total"] != want {
			t.Errorf("December by category in %q: %v %q, want %s", zone, st["total"], msg, want)
		}
		if st, msg := call("list_records", december); (len(st["records"].([]any)) == 1) != (want == "70") {
			t.Errorf("December's records in %q: %v %q", zone, st["records"], msg)
		}
	}
	call("delete_records", map[string]any{"record_ids": []any{early["id"]}})
	if _, msg := call("income_and_spending", map[string]any{"from": "2026-10-01", "to": "2026-11-01", "time_zone": "Mars/Olympus"}); !strings.Contains(msg, "time_zone") {
		t.Errorf("bad zone: %q", msg)
	}
	if tags, _ := call("list_tags", nil); len(tags["tags"].([]any)) != 1 || tags["tags"].([]any)[0].(map[string]any)["name"] != "pharmacy" {
		t.Errorf("tags %v", tags)
	}

	// A category is renamed and moved under another.
	cat, _ := call("create_category", map[string]any{"name": "Vitamins", "kind": "expense"})
	moved, msg := call("update_category", map[string]any{"category_id": cat["id"], "name": "Supplements", "parent_id": health})
	if moved["name"] != "Supplements" || moved["parent_id"] != float64(health) {
		t.Errorf("update category %v %q", moved, msg)
	}
	if moved, _ = call("update_category", map[string]any{"category_id": cat["id"], "parent_id": nil}); moved["parent_id"] != nil || moved["name"] != "Supplements" {
		t.Errorf("make main %v", moved)
	}
	if _, msg := call("update_category", map[string]any{"category_id": cat["id"], "parent_id": salary}); msg == "" {
		t.Error("moved under an income category")
	}
	if _, msg := call("update_category", map[string]any{"category_id": cat["id"]}); !strings.Contains(msg, "give a name") {
		t.Errorf("nothing to change: %q", msg)
	}

	// Bob sees none of it.
	var bobRecs []any
	if bob.do("GET", "/api/transactions", nil, &bobRecs); len(bobRecs) != 0 {
		t.Errorf("bob sees %v", bobRecs)
	}
}

// sameTime reports whether a tool's RFC 3339 time is the instant want.
func sameTime(got any, want string) bool {
	g, err := time.Parse(time.RFC3339, got.(string))
	w, _ := time.Parse(time.RFC3339, want)
	return err == nil && g.Equal(w)
}
