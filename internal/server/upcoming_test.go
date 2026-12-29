package server_test

import (
	"fmt"
	"testing"
	"time"
)

type upcomingItem struct {
	ID            int64  `json:"id"`
	Type          string `json:"type"`
	Name          string `json:"name"`
	Kind          string `json:"kind"`
	Amount        int64  `json:"amount"`
	DueDate       string `json:"due_date"`
	Status        string `json:"status"`
	TransactionID *int64 `json:"transaction_id"`
	BalanceAfter  *int64 `json:"balance_after"`
	Short         bool   `json:"short"`
}

type upcomingList struct {
	Upcoming []upcomingItem `json:"upcoming"`
	Soon     struct {
		Count int   `json:"count"`
		Total int64 `json:"total"`
		Short bool  `json:"short"`
	} `json:"soon"`
}

// Upcoming payments: a card's bill as a one-off transfer, a recurring bill
// beside it, each account's balance after them, a warning when the bank
// won't cover them, and the bill paid by the record that turns up for it.
func TestUpcomingPayments(t *testing.T) {
	t.Parallel()
	ts := newTestServer(t)
	alice, bob := newClient(t, ts), newClient(t, ts)
	alice.signup("alice@example.com")
	bob.signup("bob@example.com")
	bank := newAccount(t, alice, "MUFG", "bank")
	card := newAccount(t, alice, "PayPay Card", "credit_card")
	salary := map[string]any{"kind": "income", "amount": 100000, "account_id": bank, "payee": "Salary", "occurred_at": time.Now().Format(time.RFC3339)}
	if code := alice.do("POST", "/api/transactions", salary, nil); code != 201 {
		t.Fatalf("salary: %d", code)
	}
	due := time.Now().AddDate(0, 0, 5).Format(time.DateOnly)
	jst := "?tz=Asia/Tokyo"

	var bill struct {
		ID   int64  `json:"id"`
		Name string `json:"name"`
		Kind string `json:"kind"`
	}
	if code := alice.do("POST", "/api/upcoming", map[string]any{"amount": 121253, "due_date": due, "account_id": bank, "to_account_id": card}, &bill); code != 201 {
		t.Fatalf("create: %d", code)
	}
	if bill.Name != "PayPay Card" || bill.Kind != "transfer" {
		t.Errorf("a transfer is named for where it goes: %+v", bill)
	}
	for _, bad := range []map[string]any{
		{"amount": 1000, "account_id": bank},                                         // no date
		{"amount": 0, "due_date": due, "account_id": bank},                           // no amount
		{"amount": 1000, "due_date": due, "account_id": bank, "kind": "transfer"},    // nowhere to go
		{"amount": 1000, "due_date": due, "account_id": bank, "to_account_id": bank}, // to itself
		{"amount": 1000, "due_date": due, "account_id": card + 1000, "name": "Rent"}, // not an account
	} {
		if code := alice.do("POST", "/api/upcoming", bad, nil); code != 400 {
			t.Errorf("%v: %d, want 400", bad, code)
		}
	}
	// Bob can't use Alice's accounts, or see, change or delete her payments.
	if code := bob.do("POST", "/api/upcoming", map[string]any{"amount": 1000, "due_date": due, "account_id": bank, "name": "x"}, nil); code != 400 {
		t.Errorf("bob with alice's account: %d", code)
	}
	if code := bob.do("PUT", fmt.Sprintf("/api/upcoming/%d", bill.ID), map[string]any{"amount": 1, "due_date": due, "account_id": bank, "name": "x"}, nil); code != 404 {
		t.Errorf("bob's update: %d, want 404", code)
	}
	if code := bob.do("DELETE", fmt.Sprintf("/api/upcoming/%d", bill.ID), nil, nil); code != 404 {
		t.Errorf("bob's delete: %d, want 404", code)
	}
	var bobs upcomingList
	if bob.do("GET", "/api/upcoming", nil, &bobs); len(bobs.Upcoming) != 0 {
		t.Errorf("bob sees %+v", bobs)
	}

	// A recurring bill is listed beside it.
	rec := map[string]any{"name": "Netflix", "kind": "subscription", "amount": 1490, "start_date": due, "account_id": bank}
	if code := alice.do("POST", "/api/recurring", rec, nil); code != 201 {
		t.Fatalf("recurring: %d", code)
	}
	var u upcomingList
	if code := alice.do("GET", "/api/upcoming"+jst, nil, &u); code != 200 || len(u.Upcoming) != 2 {
		t.Fatalf("upcoming %d %+v", code, u)
	}
	byType := map[string]upcomingItem{}
	for _, it := range u.Upcoming {
		byType[it.Type] = it
	}
	b := byType["one_off"]
	if b.Status != "due" || b.BalanceAfter == nil || !b.Short {
		t.Errorf("the bill: ¥100,000 doesn't cover ¥121,253: %+v", b)
	}
	if r := byType["recurring"]; r.Name != "Netflix" || r.Kind != "expense" || r.Amount != 1490 {
		t.Errorf("recurring %+v", r)
	}
	if u.Soon.Count != 2 || u.Soon.Total != 121253+1490 || !u.Soon.Short {
		t.Errorf("soon %+v", u.Soon)
	}

	// The debit turns up (from an import, say): the bill is paid.
	debit := map[string]any{"kind": "transfer", "amount": 121253, "account_id": bank, "to_account_id": card,
		"occurred_at": time.Now().AddDate(0, 0, 6).Format(time.RFC3339)}
	if code := alice.do("POST", "/api/transactions", debit, nil); code != 201 {
		t.Fatalf("debit: %d", code)
	}
	alice.do("GET", "/api/upcoming"+jst, nil, &u)
	for _, it := range u.Upcoming {
		if it.Type == "one_off" && (it.Status != "paid" || it.TransactionID == nil || it.BalanceAfter != nil) {
			t.Errorf("paid bill %+v", it)
		}
	}
	// Only Netflix is to come, and the bill left the bank at -¥21,253: it's short.
	if u.Soon.Count != 1 || u.Soon.Total != 1490 || !u.Soon.Short {
		t.Errorf("only Netflix is to come: %+v", u.Soon)
	}

	// Changing it lets the record go; deleting it removes it.
	if code := alice.do("PUT", fmt.Sprintf("/api/upcoming/%d", bill.ID), map[string]any{"amount": 120000, "due_date": due, "account_id": bank, "to_account_id": card}, nil); code != 200 {
		t.Fatalf("update: %d", code)
	}
	alice.do("GET", "/api/upcoming"+jst, nil, &u)
	if it := u.Upcoming[0]; it.Type == "one_off" && it.Status != "due" {
		t.Errorf("changed bill %+v", it)
	}
	if code := alice.do("DELETE", fmt.Sprintf("/api/upcoming/%d", bill.ID), nil, nil); code != 204 {
		t.Errorf("delete: %d", code)
	}

	// Claude adds a card's bill and a monthly bill, and lists them.
	var tok mcpToken
	alice.do("POST", "/api/mcp/tokens", map[string]string{"name": "Claude"}, &tok)
	made, msg := tool(t, ts.URL, tok.Token, "create_upcoming_payment", map[string]any{
		"amount": "66678", "due_date": due, "account_id": bank, "to_account_id": card})
	if msg != "" || made["type"] != "one_off" || made["kind"] != "transfer" {
		t.Fatalf("create one-off: %v %s", made, msg)
	}
	made, msg = tool(t, ts.URL, tok.Token, "create_upcoming_payment", map[string]any{
		"name": "Rent", "amount": "80000", "due_date": due, "account_id": bank, "repeats_months": 1})
	if msg != "" || made["type"] != "recurring" || made["kind"] != "bill" {
		t.Fatalf("create recurring: %v %s", made, msg)
	}
	if _, msg = tool(t, ts.URL, tok.Token, "create_upcoming_payment", map[string]any{
		"kind": "transfer", "name": "Savings", "amount": "1", "due_date": due, "account_id": bank, "repeats_months": 1}); msg == "" {
		t.Error("a repeating transfer to nowhere should be refused")
	}
	list, msg := tool(t, ts.URL, tok.Token, "list_upcoming_payments", map[string]any{"time_zone": "Asia/Tokyo"})
	if msg != "" || len(list["upcoming"].([]any)) != 3 {
		t.Fatalf("list: %v %s", list, msg)
	}
	id := made["id"].(float64)
	if _, msg = tool(t, ts.URL, tok.Token, "update_upcoming_payment", map[string]any{"id": id, "type": "recurring", "active": false}); msg != "" {
		t.Errorf("stop rent: %s", msg)
	}
	if _, msg = tool(t, ts.URL, tok.Token, "delete_upcoming_payment", map[string]any{"id": id, "type": "recurring"}); msg != "" {
		t.Errorf("delete rent: %s", msg)
	}
	list, _ = tool(t, ts.URL, tok.Token, "list_upcoming_payments", map[string]any{})
	if len(list["upcoming"].([]any)) != 2 {
		t.Errorf("after deleting rent: %v", list)
	}
}
