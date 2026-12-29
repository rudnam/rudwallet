package server_test

import (
	"testing"
	"time"

	"github.com/rudnam/wallet-app/internal/wallet"
)

func (i *investor) record(id int64) wallet.Transaction {
	i.t.Helper()
	var list []wallet.Transaction
	i.want(200, "GET", "/api/transactions", nil, &list)
	for _, r := range list {
		if r.ID == id {
			return r
		}
	}
	i.t.Fatalf("no record %d", id)
	return wallet.Transaction{}
}

func TestEmailTracking(t *testing.T) {
	ts := newTestServer(t)
	me := newInvestor(t, newClient(t, ts), "a@example.com")
	var card, suica wallet.Account
	me.want(201, "POST", "/api/accounts", map[string]any{"name": "Amazon Mastercard", "kind": "credit_card"}, &card)
	me.want(201, "POST", "/api/accounts", map[string]any{"name": "Suica", "kind": "e_money"}, &suica)
	var fund wallet.Fund
	me.want(201, "POST", "/api/accounts/"+itoa(me.broker.ID)+"/funds", map[string]any{"name": "S&P500"}, &fund)
	var tok struct {
		Token string `json:"token"`
	}
	me.do("POST", "/api/mcp/tokens", map[string]string{"name": "Claude"}, &tok)
	try := func(name string, args map[string]any) (map[string]any, string) {
		t.Helper()
		return tool(t, ts.URL, tok.Token, name, args)
	}
	call := func(name string, args map[string]any) map[string]any {
		t.Helper()
		out, msg := try(name, args)
		if msg != "" {
			t.Fatalf("%s: %s", name, msg)
		}
		return out
	}
	now := time.Now().UTC().Truncate(time.Second)
	at := func(d time.Duration) string { return now.Add(d).Format(time.RFC3339) }

	start := call("email_tracking", nil)
	if start["guide"] == "" || len(start["senders"].([]any)) != 0 || start["read_until"] != nil {
		t.Fatalf("before setting up: %v", start)
	}
	email := func(id, sender, kind, amount string, more map[string]any) map[string]any {
		args := map[string]any{"email_id": id, "sender": sender, "kind": kind, "amount": amount, "received_at": at(-time.Hour)}
		for k, v := range more {
			args[k] = v
		}
		return args
	}
	const vpass, bank, broker, suicaMail = "statement@vpass.example", "info@bank.example", "no-reply@broker.example", "suica@rail.example"
	shop := email("m1", "Vpass <Statement@vpass.example>", "expense", "1280", map[string]any{"payee": "ドトール", "occurred_at": at(-2 * time.Hour)})
	if _, msg := try("record_from_email", shop); msg == "" {
		t.Error("a sender nobody confirmed should be refused")
	}
	set := call("set_email_tracking", map[string]any{"read_until": at(-24 * time.Hour), "senders": []map[string]any{
		{"address": vpass, "account_id": card.ID}, {"address": bank, "account_id": me.bank.ID},
		{"address": broker, "account_id": me.broker.ID}, {"address": suicaMail, "account_id": suica.ID}}})
	if len(set["senders"].([]any)) != 4 || set["read_until"] == nil {
		t.Fatalf("set up: %v", set)
	}
	if _, msg := try("set_email_tracking", map[string]any{"read_until": at(48 * time.Hour)}); msg == "" {
		t.Error("a time in the future should be refused")
	}

	// A shop nobody has seen waits for review, in the sender's account.
	got := call("record_from_email", shop)
	if got["result"] != "recorded" || got["waits_for_review"] != true {
		t.Fatalf("recorded: %v", got)
	}
	id := int64(got["record_id"].(float64))
	var r wallet.Transaction
	r = me.record(id)
	if r.Source != "email" || r.AccountID != card.ID || r.Amount != 1280 || r.Payee != "ドトール" {
		t.Errorf("record: %+v", r)
	}
	// Read again, it's the same one; still so once the user deleted it.
	if again := call("record_from_email", shop); again["result"] != "seen_before" || again["record_id"] != got["record_id"] {
		t.Errorf("again: %v", again)
	}
	// The phone's notification of the same payment is matched to it.
	notified := func(when time.Time, text string) string {
		t.Helper()
		var out struct {
			Notifications []struct {
				Status string `json:"status"`
			} `json:"notifications"`
		}
		me.want(200, "POST", "/api/notifications", map[string]any{"notifications": []map[string]any{{
			"package": "jp.ne.paypay.android.app", "title": "支払いが完了しました", "text": text, "when": when.UnixMilli()}}}, &out)
		return out.Notifications[0].Status
	}
	if s := notified(now.Add(-2*time.Hour+time.Minute), "お店：ドトール\n金額：1,280円"); s != "matched" {
		t.Errorf("notification after the email: %s", s)
	}
	// And the other way around, though the email knows only the day.
	noon := time.Date(now.Year(), now.Month(), now.Day(), 12, 0, 0, 0, time.UTC).AddDate(0, 0, -2)
	if s := notified(noon.Add(6*time.Hour), "お店：スギ薬局\n金額：830円"); s != "payment" {
		t.Fatalf("notification: %s", s)
	}
	daily := email("m2", vpass, "expense", "830", map[string]any{"payee": "スギヤツキヨク", "date": noon.Format(time.DateOnly), "time_zone": "UTC"})
	if s := call("record_from_email", daily); s["result"] != "already_recorded" {
		t.Errorf("email after the notification: %v", s)
	}
	// The same amount again that day is another payment: one email, one record.
	daily["part"] = 2
	if s := call("record_from_email", daily); s["result"] == "seen_before" {
		t.Errorf("a second payment in one email: %v", s)
	}

	me.want(204, "DELETE", "/api/transactions/"+itoa(id), nil, nil)
	if again := call("record_from_email", shop); again["result"] != "seen_before" {
		t.Errorf("a deleted record came back: %v", again)
	}

	// The bank says the money left; the broker says what it bought: one record.
	buy := call("record_from_email", email("m3", bank, "transfer", "10000", map[string]any{"to_account_id": me.broker.ID, "occurred_at": at(-3 * time.Hour)}))
	fill := call("record_from_email", email("m4", broker, "transfer", "10000", map[string]any{"record_id": buy["record_id"], "fund_id": fund.ID}))
	if fill["result"] != "already_recorded" || fill["record_id"] != buy["record_id"] {
		t.Errorf("filled in: %v", fill)
	}
	r = me.record(int64(buy["record_id"].(float64)))
	if r.FundID == nil || *r.FundID != fund.ID || r.AccountID != me.bank.ID {
		t.Errorf("the buy: %+v", r)
	}

	// Confirming a top-up doesn't make the bank the Suica sender's account.
	top := call("record_from_email", email("m5", suicaMail, "transfer", "3000", map[string]any{"account_id": card.ID, "to_account_id": suica.ID}))
	me.want(200, "PUT", "/api/transactions/"+itoa(int64(top["record_id"].(float64))), map[string]any{"kind": "transfer", "amount": 3000,
		"account_id": card.ID, "to_account_id": suica.ID, "occurred_at": now, "status": "confirmed"}, nil)
	for _, s := range call("email_tracking", nil)["senders"].([]any) {
		if m := s.(map[string]any); m["address"] == suicaMail && m["account_id"] != float64(suica.ID) {
			t.Errorf("the sender moved: %v", m)
		}
	}
	if _, msg := try("record_from_email", email("m6", suicaMail, "transfer", "1", nil)); msg == "" {
		t.Error("a transfer to nowhere should be refused")
	}

	// Emails aren't listed as the phone's notifications.
	var recent struct {
		Notifications []struct {
			Package string `json:"package"`
		} `json:"notifications"`
	}
	me.want(200, "GET", "/api/notifications", nil, &recent)
	if len(recent.Notifications) != 2 {
		t.Errorf("notifications: %+v", recent)
	}
	call("set_email_tracking", map[string]any{"senders": []map[string]any{{"address": vpass, "account_id": nil}}})
	if n := len(call("email_tracking", nil)["senders"].([]any)); n != 3 {
		t.Errorf("%d senders after removing one", n)
	}
}

// Someone who lets known shops through isn't asked about one from an email
// either, but is about a category the assistant guessed.
func TestEmailConfirmsKnownShops(t *testing.T) {
	ts := newTestServer(t)
	me := newInvestor(t, newClient(t, ts), "a@example.com")
	o := overview(t, me.client)
	food := categoryID(t, o, "Food & Drinks")
	me.want(200, "PUT", "/api/settings", map[string]any{"currency": o.Settings.Currency, "auto_confirm": true}, nil)
	var tok struct {
		Token string `json:"token"`
	}
	me.do("POST", "/api/mcp/tokens", map[string]string{"name": "Claude"}, &tok)
	tool(t, ts.URL, tok.Token, "set_email_tracking", map[string]any{"senders": []map[string]any{{"address": "a@b.example", "account_id": me.bank.ID}}})
	pay := func(id, amount string) (map[string]any, string) {
		return tool(t, ts.URL, tok.Token, "record_from_email", map[string]any{"email_id": id, "sender": "a@b.example", "kind": "expense",
			"amount": amount, "payee": "Doutor", "received_at": time.Now().Format(time.RFC3339), "category_id": food})
	}
	first, msg := pay("1", "480")
	if msg != "" || first["waits_for_review"] != true {
		t.Fatalf("a guessed category: %v %s", first, msg)
	}
	id := itoa(int64(first["record_id"].(float64)))
	me.want(200, "PUT", "/api/transactions/"+id, map[string]any{"kind": "expense", "amount": 480, "account_id": me.bank.ID,
		"category_id": food, "payee": "Doutor", "occurred_at": time.Now(), "status": "confirmed"}, nil)
	if second, msg := pay("2", "520"); msg != "" || second["waits_for_review"] != false {
		t.Errorf("a known shop: %v %s", second, msg)
	}
}
