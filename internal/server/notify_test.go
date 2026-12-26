package server_test

import (
	"fmt"
	"testing"
	"time"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/notify"
	"github.com/rudnam/wallet-app/internal/wallet"
)

const (
	googleWallet = "com.google.android.apps.walletnfcrel"
	payPay       = "jp.ne.paypay.android.app"
	vpass        = "com.smbc_card.vpass"
)

// vpassAlert is a Vpass ご利用のお知らせ as the app words it.
const vpassAlert = "◇ご利用カード：Ａｍａｚｏｎマスター　◇日時：2026/11/08 10:22　◇利用先：ＡＭＡＺＯＮ．ＣＯ．ＪＰ　◇金額：1,798円"

type notifications struct {
	Notifications []notify.Notification `json:"notifications"`
}

// post sends notifications as the phone would and returns what each became.
func post(t *testing.T, c *client, ns ...notify.Incoming) []notify.Notification {
	t.Helper()
	var out notifications
	if code := c.do("POST", "/api/notifications", map[string]any{"notifications": ns}, &out); code != 200 {
		t.Fatalf("post notifications: %d", code)
	}
	if len(out.Notifications) != len(ns) {
		t.Fatalf("got %d results for %d notifications", len(out.Notifications), len(ns))
	}
	return out.Notifications
}

func records(t *testing.T, c *client) []wallet.Transaction {
	t.Helper()
	var all []wallet.Transaction
	c.do("GET", "/api/transactions", nil, &all)
	return all
}

func TestNotificationPayment(t *testing.T) {
	ts := newTestServer(t)
	alice, bob := newClient(t, ts), newClient(t, ts)
	alice.signup("alice@example.com")
	bob.signup("bob@example.com")
	o := overview(t, alice)

	when := time.Date(2026, 10, 12, 3, 0, 0, 0, time.UTC)
	tap := notify.Incoming{Package: googleWallet, When: when.UnixMilli(), Title: "Lawson", Text: "¥550 with Visa •••• 1234"}
	got := post(t, alice, tap, notify.Incoming{Package: googleWallet, When: when.UnixMilli() + 1, Title: "Card added", Text: "Visa •••• 1234 is ready"})
	if got[0].Status != "payment" || got[0].TransactionID == nil || got[0].App != "Google Wallet" {
		t.Fatalf("payment notification %+v", got[0])
	}
	if got[1].Status != "ignored" || got[1].TransactionID != nil {
		t.Errorf("non-payment notification %+v", got[1])
	}
	all := records(t, alice)
	if len(all) != 1 {
		t.Fatalf("records %+v", all)
	}
	r := all[0]
	if r.Amount != 550 || r.Payee != "Lawson" || r.Status != "review" || r.Source != "notification" ||
		r.SourceLabel != "Google Wallet · Visa ••1234" || r.AccountID != o.Accounts[0].ID || !r.OccurredAt.Equal(when) {
		t.Errorf("record %+v", r)
	}

	// The phone sends it again (a retry, or the app updated the
	// notification): still one record.
	again := post(t, alice, tap)
	if !again[0].Duplicate || again[0].ID != got[0].ID {
		t.Errorf("resent notification %+v", again[0])
	}
	if n := len(records(t, alice)); n != 1 {
		t.Errorf("%d records after resending", n)
	}

	// A second payment of the same amount a minute later is a second record.
	second := post(t, alice, notify.Incoming{Package: googleWallet, When: when.Add(time.Minute).UnixMilli(), Title: "Lawson", Text: "¥550 with Visa •••• 1234"})
	if second[0].Status != "payment" || *second[0].TransactionID == *got[0].TransactionID {
		t.Errorf("second payment %+v", second[0])
	}

	// Confirming teaches the card's account and the shop's category.
	var card wallet.Account
	alice.do("POST", "/api/accounts", map[string]any{"name": "PayPay Card", "kind": "credit_card"}, &card)
	food := categoryID(t, o, "Food & Drinks")
	if code := alice.do("PUT", fmt.Sprintf("/api/transactions/%d", r.ID), map[string]any{
		"kind": "expense", "amount": r.Amount, "account_id": card.ID, "category_id": food,
		"occurred_at": r.OccurredAt, "payee": r.Payee, "status": "confirmed",
	}, nil); code != 200 {
		t.Fatalf("confirm: %d", code)
	}
	third := post(t, alice, notify.Incoming{Package: googleWallet, When: when.Add(48 * time.Hour).UnixMilli(), Title: "Lawson", Text: "¥300 with Visa •••• 1234"})
	for _, x := range records(t, alice) {
		if x.ID == *third[0].TransactionID && (x.AccountID != card.ID || x.CategoryID == nil || *x.CategoryID != food) {
			t.Errorf("rules not applied: %+v", x)
		}
	}

	// The list is the user's own.
	var list notifications
	alice.do("GET", "/api/notifications", nil, &list)
	if len(list.Notifications) != 4 || list.Notifications[0].ID != third[0].ID {
		t.Errorf("alice's notifications %+v", list.Notifications)
	}
	bob.do("GET", "/api/notifications", nil, &list)
	if len(list.Notifications) != 0 {
		t.Errorf("bob sees %+v", list.Notifications)
	}
	// Bob sending the same notification gets his own record.
	if b := post(t, bob, tap); b[0].Duplicate || b[0].Status != "payment" {
		t.Errorf("bob's notification %+v", b[0])
	}
	if overview(t, alice).ReviewCount != 2 { // the second and third; the first is confirmed
		t.Error("bob's notification reached alice")
	}
}

// PayPay's notifications: a card payment and a balance payment learn their
// accounts apart, and an offer is not a payment.
func TestPayPayNotifications(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	got := post(t, c,
		notify.Incoming{Package: payPay, When: time.Date(2026, 10, 16, 11, 19, 30, 0, time.UTC).UnixMilli(),
			Title: "支払いを受け付けました", Text: "お店：ベルマート豊橋店\n金額：1,291円\n日時：2026年10月16日 20:19"},
		notify.Incoming{Package: payPay, When: time.Date(2026, 10, 16, 12, 0, 0, 0, time.UTC).UnixMilli(),
			Title: "PayPay", Text: "Uber Eatsへの支払いが完了しました。\n金額: 3,994円\n取引番号: 05093583565634363396"},
		notify.Incoming{Package: payPay, When: time.Date(2026, 10, 16, 13, 0, 0, 0, time.UTC).UnixMilli(),
			Title: "PayPay", Text: "今だけ最大10%戻ってくる！"},
	)
	if got[0].Status != "payment" || got[1].Status != "payment" || got[2].Status != "ignored" || got[0].App != "PayPay" {
		t.Fatalf("notifications %+v", got)
	}
	byID := map[int64]wallet.Transaction{}
	for _, r := range records(t, c) {
		byID[r.ID] = r
	}
	card, balance := byID[*got[0].TransactionID], byID[*got[1].TransactionID]
	// The card payment's time is the one in its text, in Japan time.
	if card.Payee != "ベルマート豊橋店" || card.Amount != 1291 || card.SourceLabel != "PayPay Card" ||
		!card.OccurredAt.Equal(time.Date(2026, 10, 16, 11, 19, 0, 0, time.UTC)) {
		t.Errorf("card payment %+v", card)
	}
	if balance.Payee != "Uber Eats" || balance.Amount != 3994 || balance.SourceLabel != "PayPay" {
		t.Errorf("balance payment %+v", balance)
	}
}

// A PayPay withdrawal is a transfer from the PayPay balance to a bank
// account; once the user puts it in the right one, the next goes there too.
func TestPayPayWithdrawalNotification(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	balance := newAccount(t, c, "PayPay", "e_money")
	newAccount(t, c, "Rakuten", "bank")
	mufg := newAccount(t, c, "MUFG", "bank")
	withdraw := func(when time.Time) wallet.Transaction {
		t.Helper()
		n := post(t, c, notify.Incoming{Package: payPay, When: when.UnixMilli(), Title: "PayPay",
			Text: "*****45の 2,000円の出金を受け付けました。\n2026-12-16に処理されます。\n取引番号：02428007234321375236"})[0]
		if n.Status != "payment" || n.TransactionID == nil {
			t.Fatalf("notification %+v", n)
		}
		for _, r := range records(t, c) {
			if r.ID == *n.TransactionID {
				return r
			}
		}
		t.Fatalf("no record %d", *n.TransactionID)
		return wallet.Transaction{}
	}
	first := withdraw(time.Date(2026, 12, 16, 0, 9, 0, 0, time.UTC))
	if first.Kind != "transfer" || first.Amount != 2000 || first.AccountID != balance || first.ToAccountID == nil ||
		first.Payee != "*****45" || first.Status != "review" || first.CategoryID != nil {
		t.Fatalf("withdrawal %+v", first)
	}
	if code := c.do("PUT", fmt.Sprintf("/api/transactions/%d", first.ID), map[string]any{
		"kind": "transfer", "amount": first.Amount, "account_id": balance, "to_account_id": mufg,
		"occurred_at": first.OccurredAt, "payee": first.Payee, "status": "confirmed",
	}, nil); code != 200 {
		t.Fatalf("confirm: %d", code)
	}
	if next := withdraw(time.Date(2026, 12, 20, 0, 9, 0, 0, time.UTC)); next.ToAccountID == nil || *next.ToAccountID != mufg || next.AccountID != balance {
		t.Errorf("next withdrawal %+v, want to %d", next, mufg)
	}
}

// A PayPay charge is a transfer into the PayPay balance; once the user puts
// the funding side in the right account, the next charge uses it too. A
// same-amount withdrawal right after is not flagged as a duplicate, and an
// MUFG statement import matches the charge rather than adding it again.
func TestPayPayChargeNotification(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	balance := newAccount(t, c, "PayPay", "e_money")
	newAccount(t, c, "Rakuten", "bank")
	mufg := newAccount(t, c, "MUFG", "bank")
	payPayBank := newAccount(t, c, "PayPay Bank", "bank")
	findTx := func(id int64) wallet.Transaction {
		t.Helper()
		for _, r := range records(t, c) {
			if r.ID == id {
				return r
			}
		}
		t.Fatalf("no record %d", id)
		return wallet.Transaction{}
	}
	charge := func(when time.Time, text string) wallet.Transaction {
		t.Helper()
		n := post(t, c, notify.Incoming{Package: payPay, When: when.UnixMilli(), Title: "PayPay", Text: text})[0]
		if n.Status != "payment" || n.TransactionID == nil {
			t.Fatalf("notification %+v", n)
		}
		return findTx(*n.TransactionID)
	}
	t0 := time.Date(2026, 12, 17, 21, 20, 0, 0, time.UTC) // 2026-12-18 06:20 JST
	first := charge(t0, "PayPay残高を50,000円チャージしました（取引番号：02429040354345066500）")
	if first.Kind != "transfer" || first.Amount != 50000 || first.ToAccountID == nil || *first.ToAccountID != balance ||
		first.AccountID == balance || first.SourceLabel != "PayPay charge" || first.Status != "review" || first.CategoryID != nil {
		t.Fatalf("charge %+v", first)
	}
	if code := c.do("PUT", fmt.Sprintf("/api/transactions/%d", first.ID), map[string]any{
		"kind": "transfer", "amount": first.Amount, "account_id": mufg, "to_account_id": balance,
		"occurred_at": first.OccurredAt, "payee": first.Payee, "status": "confirmed",
	}, nil); code != 200 {
		t.Fatalf("confirm: %d", code)
	}
	second := charge(t0.Add(7*time.Minute), "PayPay残高を250,000円チャージしました（取引番号：02429043910577356800）")
	if second.AccountID != mufg || second.ToAccountID == nil || *second.ToAccountID != balance {
		t.Errorf("second charge %+v, want %d -> %d", second, mufg, balance)
	}

	// A same-amount withdrawal right after (MUFG -> PayPay -> PayPay Bank)
	// must be recorded as its own transfer from PayPay, not set aside.
	wn := post(t, c, notify.Incoming{Package: payPay, When: t0.Add(24 * time.Minute).UnixMilli(), Title: "PayPay",
		Text: "*****45の 50,000円の出金を受け付けました。\n2026-12-18に処理されます。\n取引番号：02429044099555360768"})[0]
	if wn.Status != "payment" || wn.TransactionID == nil {
		t.Fatalf("withdrawal notification %+v", wn)
	}
	w := findTx(*wn.TransactionID)
	if w.Kind != "transfer" || w.Amount != 50000 || w.AccountID != balance || w.Payee != "*****45" {
		t.Errorf("withdrawal %+v (payPayBank=%d)", w, payPayBank)
	}

	// Importing the MUFG statement matches the ¥50,000 charge instead of duplicating it.
	csv := "日付,摘要,摘要内容,支払い金額,預かり金額,差引残高,メモ,未資金化区分,入払区分\r\n" +
		`"2026/12/18","口座振替","ＲＴＫ　ペイペイ","50,000","","519,898","","","振替支払い"` + "\r\n"
	var res wallet.MUFGResult
	if code := c.do("POST", "/api/import/mufg", map[string]any{
		"csv": csv,
		"accounts": []map[string]any{
			{"name": wallet.MUFGBank, "account_id": mufg},
			{"name": wallet.MUFGPayPay, "account_id": balance},
		},
	}, &res); code != 200 {
		t.Fatalf("mufg import: %d", code)
	}
	if res.Matched != 1 || res.Imported != 0 {
		t.Errorf("mufg import %+v, want 1 matched and 0 imported", res.ImportResult)
	}
}

// A billed PayPay Card payment gives only its date. Notified days later, it
// is recorded at noon that day; notified the same day, at the notification's
// time.
func TestPayPayBilledNotification(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	billed := func(when time.Time, day string) wallet.Transaction {
		t.Helper()
		n := post(t, c, notify.Incoming{Package: payPay, When: when.UnixMilli(),
			Title: "支払いが完了しました", Text: "お店：ソフトバンクM\n金額：7,065円\n日時：" + day})[0]
		if n.Status != "payment" || n.TransactionID == nil {
			t.Fatalf("notification %+v", n)
		}
		for _, r := range records(t, c) {
			if r.ID == *n.TransactionID {
				return r
			}
		}
		t.Fatalf("no record %d", *n.TransactionID)
		return wallet.Transaction{}
	}
	late := billed(time.Date(2026, 10, 17, 22, 25, 0, 0, time.UTC), "2026年10月15日")
	if late.Payee != "ソフトバンクM" || late.Amount != 7065 || late.SourceLabel != "PayPay Card" ||
		!late.OccurredAt.Equal(time.Date(2026, 10, 15, 3, 0, 0, 0, time.UTC)) {
		t.Errorf("billed days later %+v", late)
	}
	when := time.Date(2026, 9, 15, 1, 30, 0, 0, time.UTC) // 10:30 in Japan
	if r := billed(when, "2026年9月15日"); !r.OccurredAt.Equal(when) {
		t.Errorf("billed the same day %+v", r)
	}
}

// PayPay can report a card payment twice: 支払いを受け付けました as it is
// made, then 支払いが完了しました, with only the date, hours or a day later.
// The second is the same payment, not a new one.
func TestPayPayCompletedAfterAccepted(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	accepted := post(t, c, notify.Incoming{Package: payPay, When: time.Date(2026, 10, 15, 1, 23, 0, 0, time.UTC).UnixMilli(),
		Title: "支払いを受け付けました", Text: "お店：ソフトバンクM\n金額：7,065円\n日時：2026年10月15日 10:23"})[0]
	completed := post(t, c, notify.Incoming{Package: payPay, When: time.Date(2026, 10, 16, 0, 40, 0, 0, time.UTC).UnixMilli(),
		Title: "支払いが完了しました", Text: "お店：ソフトバンクM\n金額：7,065円\n日時：2026年10月15日"})[0]
	if accepted.Status != "payment" || completed.Status != "matched" || *completed.TransactionID != *accepted.TransactionID {
		t.Fatalf("accepted %+v, completed %+v", accepted, completed)
	}
	if n := len(records(t, c)); n != 1 {
		t.Errorf("%d records, want 1", n)
	}
	// Another payment of the same amount that day is a payment of its own.
	again := post(t, c, notify.Incoming{Package: payPay, When: time.Date(2026, 10, 16, 0, 41, 0, 0, time.UTC).UnixMilli(),
		Title: "支払いが完了しました", Text: "お店：ソフトバンクM\n金額：7,065円\n日時：2026年10月15日"})[0]
	if again.Status != "payment" || *again.TransactionID == *accepted.TransactionID {
		t.Errorf("second completed %+v", again)
	}
}

// A PayPay Card payment abroad gives the amount in yen and what was charged.
// It is recorded in yen, with the foreign amount in the note.
func TestPayPayCardAbroad(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	n := post(t, c, notify.Incoming{Package: payPay, When: time.Date(2026, 11, 2, 23, 9, 0, 0, time.UTC).UnixMilli(),
		Title: "支払いを受け付けました", Text: "お店：Visa海外加盟店\n金額：3,477円（22 USD）\n日時：2026年11月3日 08:09"})[0]
	if n.Status != "payment" || n.TransactionID == nil {
		t.Fatalf("notification %+v", n)
	}
	r := records(t, c)[0]
	if r.ID != *n.TransactionID || r.Amount != 3477 || r.Payee != "Visa海外加盟店" || r.Note != "Charged 22 USD." {
		t.Errorf("record %+v", r)
	}
}

func TestNotificationMatchesManualRecord(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	o := overview(t, c)
	when := time.Date(2026, 10, 12, 3, 0, 0, 0, time.UTC)
	var manual wallet.Transaction
	c.do("POST", "/api/transactions", map[string]any{
		"kind": "expense", "amount": 550, "account_id": o.Accounts[0].ID, "occurred_at": when, "payee": "Lawson",
	}, &manual)
	n := post(t, c, notify.Incoming{Package: googleWallet, When: when.Add(2 * time.Minute).UnixMilli(), Title: "Lawson", Text: "¥550"})[0]
	if n.Status != "matched" || *n.TransactionID != manual.ID {
		t.Errorf("notification %+v", n)
	}
	// Each record matches one notification: a second tap is a second payment.
	n = post(t, c, notify.Incoming{Package: googleWallet, When: when.Add(3 * time.Minute).UnixMilli(), Title: "Lawson", Text: "¥550"})[0]
	if n.Status != "payment" || *n.TransactionID == manual.ID {
		t.Errorf("second notification %+v", n)
	}
}

func TestNotificationRejects(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	if code := c.do("POST", "/api/notifications", map[string]any{"notifications": []notify.Incoming{}}, nil); code != 401 {
		t.Errorf("signed out: %d", code)
	}
	c.signup("a@example.com")
	if code := c.do("POST", "/api/notifications", map[string]any{"notifications": []notify.Incoming{{Title: "x"}}}, nil); code != 400 {
		t.Errorf("no package: %d", code)
	}
	many := make([]notify.Incoming, 51)
	for i := range many {
		many[i] = notify.Incoming{Package: googleWallet, When: int64(i + 1)}
	}
	if code := c.do("POST", "/api/notifications", map[string]any{"notifications": many}, nil); code != 413 {
		t.Errorf("too many: %d", code)
	}
}

// Email automation and users' own Claude keys are gone; older Android builds
// still ask about them, and get an empty answer rather than an error.
func TestRemovedFeaturesAnswerEmpty(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	if code := c.do("GET", "/api/inbox", nil, nil); code != 401 {
		t.Errorf("signed out: %d", code)
	}
	c.signup("a@example.com")
	var inbox struct {
		Address string `json:"address"`
		Emails  []any  `json:"emails"`
	}
	if code := c.do("GET", "/api/inbox", nil, &inbox); code != 200 || inbox.Address != "" || inbox.Emails == nil || len(inbox.Emails) != 0 {
		t.Errorf("inbox: %d %+v", code, inbox)
	}
	var ai struct {
		CanSave bool `json:"can_save"`
		HasKey  bool `json:"has_key"`
	}
	if code := c.do("GET", "/api/ai", nil, &ai); code != 200 || ai.CanSave || ai.HasKey {
		t.Errorf("ai: %d %+v", code, ai)
	}
	if code := c.send("/api/inbound/email", "message/rfc822", []byte("Subject: hi\r\n\r\nhello"), nil, nil); code != 404 {
		t.Errorf("inbound email: %d, want 404", code)
	}
}

// A restored record from a notification keeps where it came from, its
// notification, and the flag on the record it duplicates.
func TestRestoreNotifiedRecord(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	when := time.Date(2026, 10, 5, 23, 0, 0, 0, time.UTC)
	n := post(t, c, notify.Incoming{Package: payPay, When: when.UnixMilli(), Title: "支払いを受け付けました",
		Text: "お店：大戸屋\n金額：1,820円\n日時：2026年10月6日 08:00"})[0]
	if n.Status != "payment" || n.TransactionID == nil {
		t.Fatalf("notification %+v", n)
	}
	notified := *n.TransactionID
	link := func() *int64 {
		var list notifications
		c.do("GET", "/api/notifications", nil, &list)
		return list.Notifications[0].TransactionID
	}

	c.do("DELETE", fmt.Sprintf("/api/transactions/%d", notified), nil, nil)
	if link() != nil {
		t.Fatal("notification still linked to a deleted record")
	}
	if code := c.do("POST", "/api/transactions/restore", map[string]any{"ids": []int64{notified}}, nil); code != 200 {
		t.Fatalf("restore: %d", code)
	}
	var review []wallet.Transaction
	c.do("GET", "/api/transactions?status=review", nil, &review)
	if len(review) != 1 || review[0].ID != notified || review[0].Source != "notification" || review[0].SourceLabel == "" {
		t.Errorf("restored %+v", review)
	}
	if l := link(); l == nil || *l != notified {
		t.Errorf("notification links to %v, want %d", l, notified)
	}
	// A record the user deleted isn't a duplicate set aside.
	if o := overview(t, c); o.SetAsideCount != 0 {
		t.Errorf("set aside %d", o.SetAsideCount)
	}
}

type setAsideList struct {
	Duplicates []wallet.SetAsideRecord `json:"duplicates"`
}

// A notification that looks like a record the user already has is set
// aside, not left to review, and can be brought back.
func TestSetAsideDuplicate(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	o := overview(t, c)
	when := time.Date(2026, 10, 5, 23, 0, 0, 0, time.UTC)
	var manual wallet.Transaction
	c.do("POST", "/api/transactions", map[string]any{"kind": "expense", "amount": 1820, "account_id": o.Accounts[0].ID,
		"occurred_at": when.Add(-time.Hour), "payee": "lunch", "status": "confirmed"}, &manual)
	n := post(t, c, notify.Incoming{Package: payPay, When: when.UnixMilli(), Title: "支払いを受け付けました",
		Text: "お店：大戸屋\n金額：1,820円\n日時：2026年10月6日 08:00"})[0]
	if n.Status != "matched" || n.TransactionID != nil || n.Detail != wallet.SetAsideDetail {
		t.Fatalf("notification %+v", n)
	}
	review := func() []wallet.Transaction {
		var l []wallet.Transaction
		c.do("GET", "/api/transactions?status=review", nil, &l)
		return l
	}
	if r := review(); len(r) != 0 {
		t.Fatalf("left to review %+v", r)
	}
	if o := overview(t, c); o.SetAsideCount != 1 || o.ReviewCount != 0 {
		t.Errorf("overview counts: set aside %d, review %d", o.SetAsideCount, o.ReviewCount)
	}
	var list setAsideList
	if code := c.do("GET", "/api/transactions/duplicates", nil, &list); code != 200 || len(list.Duplicates) != 1 {
		t.Fatalf("duplicates: %d %+v", code, list)
	}
	d := list.Duplicates[0]
	if d.Payee != "大戸屋" || d.Amount != 1820 || d.Source != "notification" || d.SetAsideAt.IsZero() ||
		d.DuplicateOf == nil || d.DuplicateOf.ID != manual.ID {
		t.Errorf("set aside %+v", d)
	}

	// Another user sees none of it, and can't bring it back.
	bob := newClient(t, ts)
	bob.signup("b@example.com")
	var theirs setAsideList
	bob.do("GET", "/api/transactions/duplicates", nil, &theirs)
	if len(theirs.Duplicates) != 0 {
		t.Errorf("bob sees %+v", theirs)
	}
	if code := bob.do("POST", "/api/transactions/restore", map[string]any{"ids": []int64{d.ID}}, nil); code != 404 {
		t.Errorf("bob restores alice's duplicate: %d", code)
	}

	// Not a duplicate after all: it comes back to review, no longer flagged,
	// and its notification points at it again.
	if code := c.do("POST", "/api/transactions/restore", map[string]any{"ids": []int64{d.ID}}, nil); code != 200 {
		t.Fatalf("restore: %d", code)
	}
	r := review()
	if len(r) != 1 || r[0].ID != d.ID || r[0].DuplicateOfID != nil {
		t.Fatalf("brought back %+v", r)
	}
	var ns notifications
	c.do("GET", "/api/notifications", nil, &ns)
	if got := ns.Notifications[0]; got.Status != "payment" || got.TransactionID == nil || *got.TransactionID != d.ID {
		t.Errorf("notification after restore %+v", got)
	}
	c.do("GET", "/api/transactions/duplicates", nil, &list)
	if len(list.Duplicates) != 0 {
		t.Errorf("still set aside %+v", list)
	}

	// The same notification sent again changes nothing.
	again := post(t, c, notify.Incoming{Package: payPay, When: when.UnixMilli(), Title: "支払いを受け付けました",
		Text: "お店：大戸屋\n金額：1,820円\n日時：2026年10月6日 08:00"})[0]
	if !again.Duplicate {
		t.Errorf("sent again %+v", again)
	}
	if r := review(); len(r) != 1 {
		t.Errorf("review after resend %+v", r)
	}
}

// A Vpass alert (三井住友カード) is recorded at the time in its text, with
// the card's name, so the card can be given its own account.
func TestVpassNotification(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	got := post(t, c,
		notify.Incoming{Package: vpass, When: time.Date(2026, 11, 8, 1, 23, 10, 0, time.UTC).UnixMilli(),
			Title: "ご利用のお知らせ", Text: vpassAlert},
		notify.Incoming{Package: vpass, When: time.Date(2026, 11, 8, 2, 0, 0, 0, time.UTC).UnixMilli(),
			Title: "キャンペーン", Text: "最大10,000円キャッシュバック！"},
	)
	if got[0].Status != "payment" || got[1].Status != "ignored" || got[0].App != "Vpass" {
		t.Fatalf("notifications %+v", got)
	}
	var r wallet.Transaction
	for _, x := range records(t, c) {
		if x.ID == *got[0].TransactionID {
			r = x
		}
	}
	if r.Payee != "AMAZON.CO.JP" || r.Amount != 1798 || r.Kind != "expense" || r.SourceLabel != "Vpass · Amazonマスター" ||
		!r.OccurredAt.Equal(time.Date(2026, 11, 8, 1, 22, 0, 0, time.UTC)) {
		t.Errorf("record %+v", r)
	}
}

// A shop rule can point at an income category (rules have no kind). A
// payment from that shop is still recorded, without the category, rather
// than failing and leaving the notification unprocessed.
func TestNotificationShopRuleWithIncomeCategory(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	overview(t, c) // the wallet, with its default categories
	var refunds wallet.Category
	if code := c.do("POST", "/api/categories", map[string]any{"name": "Amazon refunds", "kind": "income"}, &refunds); code != 201 {
		t.Fatalf("create category: %d", code)
	}
	if code := c.do("PUT", "/api/rules/payees", map[string]any{"payee": "AMAZON.CO.JP", "category_id": refunds.ID}, nil); code != 200 {
		t.Fatalf("add rule: %d", code)
	}
	got := post(t, c, notify.Incoming{Package: vpass, When: time.Date(2026, 11, 8, 1, 23, 0, 0, time.UTC).UnixMilli(),
		Title: "ご利用のお知らせ", Text: vpassAlert})
	if got[0].Status != "payment" || got[0].TransactionID == nil {
		t.Fatalf("notification %+v", got[0])
	}
	for _, r := range records(t, c) {
		if r.ID == *got[0].TransactionID && (r.Kind != "expense" || r.Amount != 1798 || r.CategoryID != nil) {
			t.Errorf("record %+v", r)
		}
	}
}

// A notification an error left unprocessed (claimed, never finished) is
// processed again when the phone next sends notifications, and when it sends
// that one again.
func TestUnfinishedNotificationRetried(t *testing.T) {
	ts, conn := newTestServerDB(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	alert := notify.Incoming{Package: vpass, When: time.Date(2026, 11, 8, 1, 23, 0, 0, time.UTC).UnixMilli(),
		Title: "ご利用のお知らせ", Text: vpassAlert}
	first := post(t, c, alert)[0]
	// As if recording it had failed: back to how it was claimed, without its record.
	if _, err := conn.Exec(`UPDATE payment_notifications SET status = 'unparsed', detail = 'Could not be processed.',
		transaction_id = NULL, created_at = $2 WHERE id = $1`, first.ID, db.Now().Add(-5*time.Minute)); err != nil {
		t.Fatal(err)
	}
	if _, err := conn.Exec(`DELETE FROM transactions WHERE id = $1`, *first.TransactionID); err != nil {
		t.Fatal(err)
	}

	// Another notification arrives: the unfinished one is processed too.
	post(t, c, notify.Incoming{Package: payPay, When: time.Date(2026, 11, 8, 3, 0, 0, 0, time.UTC).UnixMilli(),
		Title: "PayPay", Text: "今だけ最大10%戻ってくる！"})
	var recent notifications
	c.do("GET", "/api/notifications", nil, &recent)
	var retried *notify.Notification
	for i := range recent.Notifications {
		if recent.Notifications[i].ID == first.ID {
			retried = &recent.Notifications[i]
		}
	}
	if retried == nil || retried.Status != "payment" || retried.TransactionID == nil {
		t.Fatalf("not retried: %+v", retried)
	}

	// Sent again while unfinished, it is processed rather than returned as seen.
	if _, err := conn.Exec(`UPDATE payment_notifications SET status = 'unparsed', detail = 'Could not be processed.', transaction_id = NULL WHERE id = $1`, first.ID); err != nil {
		t.Fatal(err)
	}
	if _, err := conn.Exec(`DELETE FROM transactions WHERE id = $1`, *retried.TransactionID); err != nil {
		t.Fatal(err)
	}
	again := post(t, c, alert)[0]
	if again.Duplicate || again.Status != "payment" || again.TransactionID == nil {
		t.Errorf("sent again: %+v", again)
	}
	n := 0
	for _, r := range records(t, c) {
		if r.Amount == 1798 {
			n++
		}
	}
	if n != 1 {
		t.Errorf("%d records of the payment, want 1", n)
	}
}

// A payment from a card the user hasn't placed, with no default account,
// goes to the account named like the card, never to cash first, and waits
// for review even with auto-confirm on and the shop's category known.
func TestNotificationFromUnknownCard(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	o := overview(t, c)
	cash := o.Accounts[0].ID
	card := newAccount(t, c, "PayPay Card", "credit_card")
	balance := newAccount(t, c, "PayPay Balance", "e_money")
	amazon := newAccount(t, c, "Amazon Mastercard", "credit_card")
	if code := c.do("PUT", "/api/settings", map[string]any{"currency": "JPY", "auto_confirm": true}, nil); code != 200 {
		t.Fatalf("settings: %d", code)
	}
	shopping := categoryID(t, o, "Shopping")
	c.do("PUT", "/api/rules/payees", map[string]any{"payee": "ＡＭＡＺＯＮ．ＣＯ．ＪＰ", "category_id": shopping}, nil)
	c.do("PUT", "/api/rules/payees", map[string]any{"payee": "ブルボン", "category_id": shopping}, nil)

	when := time.Date(2026, 11, 8, 1, 30, 0, 0, time.UTC)
	got := post(t, c,
		notify.Incoming{Package: vpass, When: when.UnixMilli(), Title: "ご利用のお知らせ", Text: vpassAlert},
		notify.Incoming{Package: payPay, When: when.Add(time.Hour).UnixMilli(),
			Title: "支払いを受け付けました", Text: "お店：ブルボン\n金額：200円\n日時：2026年11月08日 11:30"},
		notify.Incoming{Package: payPay, When: when.Add(2 * time.Hour).UnixMilli(),
			Title: "PayPay", Text: "取引が完了しました。\n金額：190円\n取引番号：1\n店舗名：ブルボン"},
		notify.Incoming{Package: googleWallet, When: when.Add(3 * time.Hour).UnixMilli(), Title: "Lawson", Text: "¥550 with Visa •••• 1234"},
	)
	byID := map[int64]wallet.Transaction{}
	for _, r := range records(t, c) {
		byID[r.ID] = r
	}
	for i, want := range []int64{amazon, card, balance, card} {
		r := byID[*got[i].TransactionID]
		if r.AccountID != want || r.AccountID == cash || r.Status != "review" {
			t.Errorf("notification %d: account %d status %s, want account %d in review", i, r.AccountID, r.Status, want)
		}
	}

	// Confirming the guess places the card: its next payment is confirmed
	// as before.
	first := byID[*got[0].TransactionID]
	if code := c.do("PUT", fmt.Sprintf("/api/transactions/%d", first.ID), map[string]any{
		"kind": "expense", "amount": first.Amount, "account_id": amazon, "category_id": shopping,
		"occurred_at": first.OccurredAt, "payee": first.Payee, "status": "confirmed",
	}, nil); code != 200 {
		t.Fatalf("confirm: %d", code)
	}
	next := post(t, c, notify.Incoming{Package: vpass, When: when.Add(48 * time.Hour).UnixMilli(), Title: "ご利用のお知らせ",
		Text: "◇ご利用カード：Ａｍａｚｏｎマスター　◇日時：2026/11/10 10:22　◇利用先：ＡＭＡＺＯＮ．ＣＯ．ＪＰ　◇金額：980円"})
	for _, r := range records(t, c) {
		if r.ID == *next[0].TransactionID && (r.AccountID != amazon || r.Status != "confirmed") {
			t.Errorf("payment by a placed card %+v", r)
		}
	}
}

// An app the user picked (their e-wallet, or the messaging app their bank
// texts them in): its payments wait in "to check" even with auto-confirm on
// and the shop known, the account is learned for the app, and what isn't a
// payment is dropped, keeping only why.
func TestNotificationFromPickedApp(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	o := overview(t, c)
	gcash := newAccount(t, c, "GCash", "e_money")
	if code := c.do("PUT", "/api/settings", map[string]any{"currency": "PHP", "auto_confirm": true}, nil); code != 200 {
		t.Fatalf("settings: %d", code)
	}
	food := categoryID(t, o, "Food & Drinks")
	c.do("PUT", "/api/rules/payees", map[string]any{"payee": "JOLLIBEE FOODS CORP", "category_id": food}, nil)

	when := time.Date(2026, 12, 1, 2, 22, 0, 0, time.UTC)
	const app = "com.globe.gcash.android"
	got := post(t, c,
		notify.Incoming{Package: app, App: "GCash", When: when.UnixMilli(), Title: "GCash",
			Text: "You have paid PHP 250.00 to JOLLIBEE FOODS CORP on 12-01-2026 10:22 AM. Ref. No. 1234567890."},
		notify.Incoming{Package: "com.google.android.apps.messaging", App: "Messages", When: when.Add(time.Hour).UnixMilli(),
			Title: "Sam", Text: "Lunch was PHP 300, see you at 7"},
	)
	if got[0].Status != "payment" || got[0].TransactionID == nil || got[0].App != "GCash" {
		t.Fatalf("payment %+v", got[0])
	}
	if got[1].Status != "ignored" || got[1].App != "Messages" || got[1].Detail == "" || !got[1].Teachable || got[0].Teachable == false {
		t.Errorf("a message that isn't a payment %+v", got[1])
	}
	all := records(t, c)
	if len(all) != 1 {
		t.Fatalf("records %+v", all)
	}
	r := all[0]
	if r.Amount != 25000 || r.Payee != "JOLLIBEE FOODS CORP" || r.Status != "review" || r.SourceLabel != "GCash" ||
		r.CategoryID == nil || *r.CategoryID != food {
		t.Errorf("record %+v", r)
	}

	// Confirmed in the GCash account, the app's next payment goes there, still to check.
	if code := c.do("PUT", fmt.Sprintf("/api/transactions/%d", r.ID), map[string]any{
		"kind": "expense", "amount": r.Amount, "account_id": gcash, "category_id": food,
		"occurred_at": r.OccurredAt, "payee": r.Payee, "status": "confirmed",
	}, nil); code != 200 {
		t.Fatalf("confirm: %d", code)
	}
	next := post(t, c, notify.Incoming{Package: app, App: "GCash", When: when.Add(48 * time.Hour).UnixMilli(), Title: "GCash",
		Text: "You have paid PHP 99.00 to JOLLIBEE FOODS CORP on 12-03-2026 10:22 AM."})
	for _, r := range records(t, c) {
		if r.ID == *next[0].TransactionID && (r.AccountID != gcash || r.Status != "review") {
			t.Errorf("the app's next payment %+v", r)
		}
	}

	// The list shows the app by the name the phone gave.
	var list notifications
	c.do("GET", "/api/notifications", nil, &list)
	if len(list.Notifications) != 3 || list.Notifications[0].App != "GCash" {
		t.Errorf("recent %+v", list.Notifications)
	}
}

// The user teaches RudWallet how an app words its payments, from one of its
// notifications it didn't read: that one is recorded at once, and the app's
// next ones worded the same way are read surely, so they may confirm
// themselves.
func TestTeachingAnApp(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	if code := c.do("PUT", "/api/settings", map[string]any{"currency": "JPY", "auto_confirm": true}, nil); code != 200 {
		t.Fatalf("settings: %d", code)
	}
	const app = "jp.co.rakuten_bank.rakutenbank"
	when := time.Date(2026, 12, 1, 1, 22, 0, 0, time.UTC)
	text := "デビットカードのご利用がありました。利用金額：1,280円 利用先：ローソン 利用日時：2026/12/01 10:22"
	got := post(t, c, notify.Incoming{Package: app, App: "楽天銀行", When: when.UnixMilli(), Title: "楽天銀行", Text: text})
	n := got[0]
	if n.Status == "payment" && n.TransactionID != nil || !n.Teachable {
		// General rules may read it or not; either way it can be taught.
		if !n.Teachable {
			t.Fatalf("not teachable: %+v", n)
		}
	}
	full := []rune(n.Title + "\n" + n.Text)
	at := func(s string) []int {
		r := []rune(s)
		for i := range full {
			if i+len(r) <= len(full) && string(full[i:i+len(r)]) == s {
				return []int{i, i + len(r)}
			}
		}
		t.Fatalf("%q not in it", s)
		return nil
	}

	// Mistakes are said plainly; another user's notification isn't there.
	var bad struct{ Error string }
	if code := c.do("POST", "/api/notification-templates", map[string]any{"notification_id": n.ID, "amount": at("ローソン")}, &bad); code != 400 || bad.Error != "That isn't an amount." {
		t.Errorf("not an amount: %d %+v", code, bad)
	}
	other := newClient(t, ts)
	other.signup("b@example.com")
	if code := other.do("POST", "/api/notification-templates", map[string]any{"notification_id": n.ID, "amount": at("1,280")}, nil); code != 404 {
		t.Errorf("another user's notification: %d", code)
	}

	var taught struct {
		Template     notify.Template     `json:"template"`
		Notification notify.Notification `json:"notification"`
	}
	if code := c.do("POST", "/api/notification-templates", map[string]any{
		"notification_id": n.ID, "amount": at("1,280"), "shop": at("ローソン"), "money_in": false,
	}, &taught); code != 200 {
		t.Fatalf("teach: %d", code)
	}
	if taught.Template.Package != app || taught.Template.App != "楽天銀行" || !taught.Template.Shop || taught.Notification.Teachable {
		t.Errorf("taught %+v", taught)
	}
	if n.Status != "payment" && (taught.Notification.Status != "payment" || taught.Notification.TransactionID == nil) {
		t.Errorf("the notification taught from isn't recorded: %+v", taught.Notification)
	}

	// Confirmed in the bank's account, with shops filed, the app's next
	// payment is read by what was taught, and sure: confirmed by itself.
	bank := newAccount(t, c, "楽天銀行", "bank")
	food := categoryID(t, overview(t, c), "Food & Drinks")
	c.do("PUT", "/api/rules/payees", map[string]any{"payee": "ユニクロ", "category_id": food}, nil)
	for _, r := range records(t, c) {
		if code := c.do("PUT", fmt.Sprintf("/api/transactions/%d", r.ID), map[string]any{
			"kind": "expense", "amount": r.Amount, "account_id": bank, "category_id": food,
			"occurred_at": r.OccurredAt, "payee": r.Payee, "status": "confirmed",
		}, nil); code != 200 {
			t.Fatalf("confirm: %d", code)
		}
	}
	next := post(t, c, notify.Incoming{Package: app, App: "楽天銀行", When: when.Add(time.Hour).UnixMilli(), Title: "楽天銀行",
		Text: "デビットカードのご利用がありました。利用金額：3,450円 利用先：ユニクロ 利用日時：2026/12/01 11:22"})
	if next[0].Status != "payment" {
		t.Fatalf("next %+v", next[0])
	}
	for _, r := range records(t, c) {
		if r.ID == *next[0].TransactionID && (r.Amount != 3450 || r.Payee != "ユニクロ" || r.Status != "confirmed" || r.SourceLabel != "楽天銀行") {
			t.Errorf("record %+v", r)
		}
	}

	// Read wrong, it is taught again from that notification: the new one takes the old one's place.
	if !next[0].Teachable {
		t.Errorf("one a template read can't be taught again: %+v", next[0])
	}
	again := []rune(next[0].Title + "\n" + next[0].Text)
	idx := func(s string) []int {
		r := []rune(s)
		for i := range again {
			if i+len(r) <= len(again) && string(again[i:i+len(r)]) == s {
				return []int{i, i + len(r)}
			}
		}
		t.Fatalf("%q not in it", s)
		return nil
	}
	if code := c.do("POST", "/api/notification-templates", map[string]any{"notification_id": next[0].ID, "amount": idx("3,450円")}, nil); code != 200 {
		t.Fatalf("teach again: %d", code)
	}

	var list struct{ Templates []notify.Template }
	c.do("GET", "/api/notification-templates", nil, &list)
	if len(list.Templates) != 1 {
		t.Fatalf("templates %+v", list)
	}
	current := list.Templates[0].ID
	other.do("GET", "/api/notification-templates", nil, &list)
	if len(list.Templates) != 0 {
		t.Errorf("another user's templates %+v", list)
	}
	if code := other.do("DELETE", fmt.Sprintf("/api/notification-templates/%d", current), nil, nil); code != 404 {
		t.Errorf("another user deletes: %d", code)
	}
	// The first one was replaced when taught again; the one now is deleted.
	if code := c.do("DELETE", fmt.Sprintf("/api/notification-templates/%d", taught.Template.ID), nil, nil); code != 404 {
		t.Errorf("the replaced one: %d", code)
	}
	if code := c.do("DELETE", fmt.Sprintf("/api/notification-templates/%d", current), nil, nil); code != 204 {
		t.Errorf("delete: %d", code)
	}
}

// Someone who pays with PayPay Card through the PayPay app has "PayPay"
// learned as PayPay Card. Withdrawals and charges are still the balance's:
// they come from and go to PayPay Balance, and confirming one doesn't move
// where PayPay payments go.
func TestPayPayBalanceApartFromPayments(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	mufg := newAccount(t, c, "MUFG", "bank")
	payPayBank := newAccount(t, c, "PayPay Bank", "bank")
	card := newAccount(t, c, "PayPay Card", "credit_card")
	balance := newAccount(t, c, "PayPay Balance", "e_money")
	notified := func(when time.Time, text string) wallet.Transaction {
		t.Helper()
		n := post(t, c, notify.Incoming{Package: payPay, When: when.UnixMilli(), Title: "PayPay", Text: text})[0]
		if n.Status != "payment" || n.TransactionID == nil {
			t.Fatalf("notification %+v", n)
		}
		for _, r := range records(t, c) {
			if r.ID == *n.TransactionID {
				return r
			}
		}
		t.Fatalf("no record %d", *n.TransactionID)
		return wallet.Transaction{}
	}
	confirm := func(r wallet.Transaction, from int64, to *int64) {
		t.Helper()
		body := map[string]any{"kind": r.Kind, "amount": r.Amount, "account_id": from,
			"occurred_at": r.OccurredAt, "payee": r.Payee, "status": "confirmed"}
		if to != nil {
			body["to_account_id"] = *to
		}
		if code := c.do("PUT", fmt.Sprintf("/api/transactions/%d", r.ID), body, nil); code != 200 {
			t.Fatalf("confirm %d: %d", r.ID, code)
		}
	}
	t0 := time.Date(2026, 12, 17, 21, 0, 0, 0, time.UTC)
	paid := notified(t0, "取引が完了しました。\n金額：220円\n取引番号：1\n店舗名：ブルボン")
	confirm(paid, card, nil)

	charge := notified(t0.Add(20*time.Minute), "PayPay残高を300,000円チャージしました（取引番号：2）")
	if charge.Kind != "transfer" || charge.ToAccountID == nil || *charge.ToAccountID != balance || charge.AccountID != mufg {
		t.Errorf("charge %+v, want %d -> %d", charge, mufg, balance)
	}
	out := notified(t0.Add(40*time.Minute), "*****45の 50,000円の出金を受け付けました。\n2026-12-18に処理されます。\n取引番号：3")
	if out.Kind != "transfer" || out.AccountID != balance || out.ToAccountID == nil {
		t.Fatalf("withdrawal %+v, want from %d", out, balance)
	}
	confirm(out, balance, &payPayBank)
	next := notified(t0.Add(41*time.Minute), "*****45の 250,000円の出金を受け付けました。\n2026-12-18に処理されます。\n取引番号：4")
	if next.AccountID != balance || next.ToAccountID == nil || *next.ToAccountID != payPayBank {
		t.Errorf("next withdrawal %+v, want %d -> %d", next, balance, payPayBank)
	}
	again := notified(t0.Add(2*time.Hour), "取引が完了しました。\n金額：180円\n取引番号：5\n店舗名：ローソン")
	if again.AccountID != card {
		t.Errorf("payment after a withdrawal went to %d, want PayPay Card %d", again.AccountID, card)
	}
}

// A PayPay Card charge reported only as Visa国内加盟店 is the recurring
// payment due that week on the card with exactly its amount: it's recorded
// under that payment's name and the shop's category. Other placeholder
// charges, and a second one of that amount, stay as reported.
func TestPlaceholderChargeNamedByRecurringPayment(t *testing.T) {
	ts := newTestServer(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	o := overview(t, c)
	sport := categoryID(t, o, "Sport & Fitness")
	var card wallet.Account
	c.do("POST", "/api/accounts", map[string]any{"name": "PayPay Card", "kind": "credit_card"}, &card)
	charge := func(shop, amount, at string, when time.Time) wallet.Transaction {
		t.Helper()
		n := post(t, c, notify.Incoming{Package: payPay, When: when.UnixMilli(),
			Title: "支払いを受け付けました", Text: "お店：" + shop + "\n金額：" + amount + "\n日時：" + at})[0]
		for _, r := range records(t, c) {
			if r.ID == *n.TransactionID {
				return r
			}
		}
		t.Fatalf("no record for %+v", n)
		return wallet.Transaction{}
	}

	// November's payment, confirmed: the card's account and the gym's category are learned.
	nov := charge("フィットイージー", "7,128円", "2026年11月15日 09:28", time.Date(2026, 11, 15, 0, 28, 0, 0, time.UTC))
	if code := c.do("PUT", fmt.Sprintf("/api/transactions/%d", nov.ID), map[string]any{
		"kind": "expense", "amount": nov.Amount, "account_id": card.ID, "category_id": sport,
		"occurred_at": nov.OccurredAt, "payee": nov.Payee, "status": "confirmed",
	}, nil); code != 200 {
		t.Fatalf("confirm: %d", code)
	}
	if code := c.do("POST", "/api/recurring", map[string]any{"name": "フィットイージー", "kind": "subscription",
		"amount": 7128, "months": 1, "account_id": card.ID}, nil); code != 201 {
		t.Fatalf("add recurring: %d", code)
	}

	small := charge("Visa国内加盟店", "225円", "2026年12月7日 19:55", time.Date(2026, 12, 7, 10, 55, 0, 0, time.UTC))
	if small.Payee != "Visa国内加盟店" || small.Note != "" {
		t.Errorf("a charge no recurring payment fits: %+v", small)
	}
	gym := charge("Visa国内加盟店", "7,128円", "2026年12月11日 18:16", time.Date(2026, 12, 11, 9, 16, 0, 0, time.UTC))
	if gym.Payee != "フィットイージー" || gym.CategoryID == nil || *gym.CategoryID != sport ||
		gym.AccountID != card.ID || gym.Note != "Reported as Visa国内加盟店." {
		t.Errorf("the gym's charge: %+v", gym)
	}
	again := charge("Visa国内加盟店", "7,128円", "2026年12月13日 12:00", time.Date(2026, 12, 13, 3, 0, 0, 0, time.UTC))
	if again.Payee != "Visa国内加盟店" {
		t.Errorf("a second charge of the amount that week: %+v", again)
	}
}
