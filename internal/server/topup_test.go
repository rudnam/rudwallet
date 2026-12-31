package server_test

import (
	"testing"
	"time"

	"github.com/rudnam/wallet-app/internal/notify"
	"github.com/rudnam/wallet-app/internal/wallet"
)

const payPayMail = "card@paypay.example"

// topUps is a user who pays with PayPay Card, lets known shops through, and
// tops up a Suica that PayPay's notification reports as a shop and the
// card's email, read by their assistant, as a transfer.
type topUps struct {
	*investor
	base, token string
	card, suica wallet.Account
	at          time.Time
}

func newTopUps(t *testing.T) *topUps {
	t.Helper()
	ts := newTestServer(t)
	u := &topUps{investor: newInvestor(t, newClient(t, ts), "a@example.com"), base: ts.URL,
		at: time.Now().UTC().Truncate(time.Minute).Add(-10 * time.Hour)}
	u.want(201, "POST", "/api/accounts", map[string]any{"name": "PayPay Card", "kind": "credit_card"}, &u.card)
	u.want(201, "POST", "/api/accounts", map[string]any{"name": "Suica", "kind": "e_money"}, &u.suica)
	o := overview(t, u.client)
	u.want(200, "PUT", "/api/settings", map[string]any{"currency": o.Settings.Currency, "auto_confirm": true}, nil)
	var tok mcpToken
	u.want(201, "POST", "/api/mcp/tokens", map[string]string{"name": "Claude"}, &tok)
	u.token = tok.Token
	if _, msg := tool(t, u.base, u.token, "set_email_tracking", map[string]any{
		"senders": []map[string]any{{"address": payPayMail, "account_id": u.card.ID}}}); msg != "" {
		t.Fatal(msg)
	}
	// Days ago one was filed as a shop's: its category and the card's account are learned.
	old := u.notified(-72*time.Hour, 500)
	u.want(200, "PUT", "/api/transactions/"+itoa(*old.TransactionID), map[string]any{"kind": "expense", "amount": 500,
		"account_id": u.card.ID, "category_id": categoryID(t, o, "Public transport"), "payee": "Suica(GooglePay)",
		"occurred_at": u.at.Add(-72 * time.Hour), "status": "confirmed"}, nil)
	u.want(204, "DELETE", "/api/transactions/"+itoa(*old.TransactionID), nil, nil)
	return u
}

func (u *topUps) notified(after time.Duration, amount int64) notify.Notification {
	u.t.Helper()
	return post(u.t, u.client, notify.Incoming{Package: payPay, When: u.at.Add(after).UnixMilli(),
		Title: "支払いを受け付けました", Text: "お店：Suica(GooglePay)\n金額：" + itoa(amount) + "円"})[0]
}

func (u *topUps) emailed(id string, after time.Duration) map[string]any {
	u.t.Helper()
	when := u.at.Add(after).Format(time.RFC3339)
	out, msg := tool(u.t, u.base, u.token, "record_from_email", map[string]any{"email_id": id, "sender": payPayMail, "kind": "transfer",
		"amount": "2000", "to_account_id": u.suica.ID, "payee": "Suica(GooglePay)", "received_at": when, "occurred_at": when})
	if msg != "" {
		u.t.Fatal(msg)
	}
	return out
}

// toppedUp checks that n top-ups count, each once, and only as transfers.
func (u *topUps) toppedUp(n int64) {
	u.t.Helper()
	if card, suica := u.balance(u.card.ID), u.balance(u.suica.ID); card != -2000*n || suica != 2000*n {
		u.t.Errorf("card %d, Suica %d after %d top-ups of 2000", card, suica, n)
	}
	for _, r := range records(u.t, u.client) {
		if r.Status == "confirmed" && (r.Kind != "transfer" || r.CategoryID != nil) {
			u.t.Errorf("counted as spending: %+v", r)
		}
	}
}

// A top-up the notification reports as an expense and the email as a
// transfer is one transfer, whichever comes first; a second one minutes
// later is another.
func TestTopUpNotifiedAndEmailed(t *testing.T) {
	t.Parallel()
	t.Run("notification first", func(t *testing.T) {
		t.Parallel()
		u := newTopUps(t)
		first, second := u.notified(time.Minute, 2000), u.notified(5*time.Minute, 2000)
		if got := u.emailed("1", 0); got["result"] != "already_recorded" || got["record_id"] != float64(*first.TransactionID) {
			t.Errorf("email of the first: %v", got)
		}
		if got := u.emailed("2", 4*time.Minute); got["result"] != "already_recorded" || got["record_id"] != float64(*second.TransactionID) {
			t.Errorf("email of the second: %v", got)
		}
		u.toppedUp(2)
	})
	t.Run("email first", func(t *testing.T) {
		t.Parallel()
		u := newTopUps(t)
		u.emailed("1", 0)
		u.emailed("2", 4*time.Minute)
		for _, after := range []time.Duration{time.Minute, 5 * time.Minute} {
			if n := u.notified(after, 2000); n.Status != "matched" {
				t.Errorf("notification %v later: %+v", after, n)
			}
		}
		u.toppedUp(2)
	})
	t.Run("another card's payment", func(t *testing.T) {
		t.Parallel()
		u := newTopUps(t)
		u.want(201, "POST", "/api/transactions", map[string]any{"kind": "transfer", "amount": 2000, "account_id": u.bank.ID,
			"to_account_id": u.suica.ID, "occurred_at": u.at, "status": "confirmed"}, nil)
		if n := u.notified(time.Minute, 2000); n.Status != "payment" {
			t.Errorf("matched to a transfer from another account: %+v", n)
		}
	})
}

// PayPay can send a card payment's notification again, hours later and
// without the payment's time. It waits for the user, uncounted, beside the
// payment it repeats: it could also be a second one.
func TestRepeatedPayPayNotification(t *testing.T) {
	t.Parallel()
	repeat := func(t *testing.T, u *topUps, of int64) int64 {
		t.Helper()
		n := u.notified(65*time.Minute, 2000)
		if n.Status != "payment" || n.TransactionID == nil {
			t.Fatalf("repeat %+v", n)
		}
		if r := u.record(*n.TransactionID); r.Status != "review" || r.DuplicateOfID == nil || *r.DuplicateOfID != of {
			t.Errorf("repeat's record %+v, want it to review as a duplicate of %d", r, of)
		}
		return *n.TransactionID
	}
	t.Run("before the email", func(t *testing.T) {
		t.Parallel()
		u := newTopUps(t)
		first := u.notified(time.Minute, 2000)
		again := repeat(t, u, *first.TransactionID)
		u.emailed("1", 0)
		u.toppedUp(1)
		// An email of its own shows it was a second payment after all.
		if got := u.emailed("2", 64*time.Minute); got["record_id"] != float64(again) {
			t.Errorf("second email: %v", got)
		}
		u.toppedUp(2)
	})
	t.Run("after the email", func(t *testing.T) {
		t.Parallel()
		u := newTopUps(t)
		id := int64(u.emailed("1", 0)["record_id"].(float64))
		u.notified(time.Minute, 2000)
		repeat(t, u, id)
		u.toppedUp(1)
	})
	t.Run("the next day", func(t *testing.T) {
		t.Parallel()
		u := newTopUps(t)
		u.notified(-24*time.Hour, 2000)
		if n := u.notified(0, 2000); u.record(*n.TransactionID).Status != "confirmed" {
			t.Errorf("a payment of its own waits: %+v", n)
		}
	})
}
