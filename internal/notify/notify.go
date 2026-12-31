// Package notify turns the phone's payment notifications into records. The
// Android app listens for notifications from payment apps (Google Wallet
// and PayPay) (android/…/notify/PaymentListener.java), keeps them while offline,
// and sends them to POST /api/notifications.
//
// A payment is recorded once, however it is reported: the same notification
// sent again is recognised by its app and time, and a payment already
// recorded another way (an import, or by hand) is matched
// rather than added (wallet.CreateFromNotification).
package notify

import (
	"context"
	"crypto/sha256"
	"database/sql"
	"encoding/hex"
	"errors"
	"log/slog"
	"net/http"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/rudnam/wallet-app/internal/account"
	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/httpx"
	"github.com/rudnam/wallet-app/internal/recurring"
	"github.com/rudnam/wallet-app/internal/wallet"
)

// Incoming is one notification as the phone sends it.
type Incoming struct {
	Package string `json:"package"`
	// When is the time the notification carries (Notification.when), in
	// milliseconds since 1970: for a payment, when it was made.
	When  int64  `json:"when"`
	Title string `json:"title"`
	Text  string `json:"text"`
	// App is the app's name on the phone. Only apps the user picked
	// (Settings › Payment notifications › Other apps) need it; older phones
	// don't send it.
	App string `json:"app,omitempty"`
}

type Notification struct {
	ID            int64     `json:"id"`
	Package       string    `json:"package"`
	App           string    `json:"app"`
	Title         string    `json:"title"`
	Text          string    `json:"text"`
	PostedAt      time.Time `json:"posted_at"`
	Status        string    `json:"status"`
	Detail        string    `json:"detail"`
	TransactionID *int64    `json:"transaction_id"`
	// Teachable is set when the user may teach RudWallet how this app words
	// its payments from this notification (templates.go), or teach it again:
	// it is from an app they picked, and its text is kept.
	Teachable bool `json:"teachable"`
	// Learned is set when what the user taught RudWallet of the app read it.
	Learned bool `json:"learned"`
	// Duplicate is set when this notification had already been received.
	Duplicate bool `json:"duplicate,omitempty"`
	// Ask is set when the payment waits for the user, for the phone to ask
	// where it goes (only when it's received).
	Ask *wallet.Ask `json:"ask,omitempty"`

	templateID *int64
}

// ---------- Store ----------

type Store struct{ db *sql.DB }

func NewStore(conn *sql.DB) *Store { return &Store{db: conn} }

const columns = `id, package, title, body, posted_at, status, detail, transaction_id, app_name, template_id`

func scan(row interface{ Scan(...any) error }) (Notification, error) {
	var n Notification
	var tx, tp sql.NullInt64
	err := row.Scan(&n.ID, &n.Package, &n.Title, &n.Text, &n.PostedAt, &n.Status, &n.Detail, &tx, &n.App, &tp)
	if tx.Valid {
		n.TransactionID = &tx.Int64
	}
	if tp.Valid {
		n.templateID = &tp.Int64
		n.Learned = true
	}
	if app, ok := apps[n.Package]; ok {
		n.App = app
	} else {
		if n.App == "" {
			n.App = n.Package
		}
		// One a template read may be taught again, if it read it wrong.
		n.Teachable = n.Status != "matched" && (n.Title != "" || n.Text != "")
	}
	return n, err
}

// Recent returns the user's latest notifications, newest first.
func (s *Store) Recent(ctx context.Context, userID int64, limit int) ([]Notification, error) {
	rows, err := s.db.QueryContext(ctx,
		`SELECT `+columns+` FROM payment_notifications WHERE user_id = $1 AND package <> 'email' ORDER BY created_at DESC, id DESC LIMIT $2`, userID, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []Notification{}
	for rows.Next() {
		n, err := scan(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, n)
	}
	return out, rows.Err()
}

// unfinished is the detail of a notification claimed but not processed yet;
// one left like this (an error while recording it) is processed again later.
const unfinished = "Could not be processed."

// claim records that a notification arrived, before it is processed. An
// app may update a notification it already posted: one that wasn't read as
// a payment is read again with its new text. One left unfinished is
// processed again. ok is false if it was received before and needs nothing
// more.
func (s *Store) claim(ctx context.Context, userID int64, key string, in Incoming, at time.Time) (n Notification, ok bool, err error) {
	n, err = scan(s.db.QueryRowContext(ctx,
		`INSERT INTO payment_notifications (user_id, dedup_key, package, title, body, posted_at, status, detail, app_name)
		 VALUES ($1, $2, $3, $4, $5, $6, 'unparsed', $7, $8)
		 ON CONFLICT (user_id, dedup_key) DO UPDATE SET title = EXCLUDED.title, body = EXCLUDED.body
		   WHERE payment_notifications.status IN ('ignored', 'unparsed')
		     AND ((payment_notifications.title, payment_notifications.body) <> (EXCLUDED.title, EXCLUDED.body)
		       OR (payment_notifications.status = 'unparsed' AND payment_notifications.detail = $7))
		 RETURNING `+columns,
		userID, key, clip(in.Package, 200), clip(in.Title, 300), clip(in.Text, 1000), at, unfinished, clip(in.App, 100)))
	if errors.Is(err, sql.ErrNoRows) {
		n, err = scan(s.db.QueryRowContext(ctx,
			`SELECT `+columns+` FROM payment_notifications WHERE user_id = $1 AND dedup_key = $2`, userID, key))
		return n, false, err
	}
	return n, true, err
}

// stuck returns the user's notifications left unfinished: claimed more than
// a minute ago (so not one being processed now), in the last week.
func (s *Store) stuck(ctx context.Context, userID int64, now time.Time, limit int) ([]Notification, error) {
	rows, err := s.db.QueryContext(ctx,
		`SELECT `+columns+` FROM payment_notifications
		 WHERE user_id = $1 AND status = 'unparsed' AND detail = $2 AND package <> 'email'
		   AND created_at >= $3 AND created_at <= $5
		 ORDER BY created_at LIMIT $4`, userID, unfinished, now.Add(-7*24*time.Hour), limit, now.Add(-time.Minute))
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []Notification
	for rows.Next() {
		n, err := scan(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, n)
	}
	return out, rows.Err()
}

// sameBalance reports whether a transit card's payment was notified before,
// within a day either side, and its record if it still has one. The text
// gives the balance left as well as the amount, so two payments differ in it.
func (s *Store) sameBalance(ctx context.Context, userID int64, n Notification) (*int64, bool, error) {
	var tx sql.NullInt64
	err := s.db.QueryRowContext(ctx,
		`SELECT transaction_id FROM payment_notifications
		 WHERE user_id = $1 AND id <> $2 AND package = $3 AND title = $4 AND body = $5
		   AND status IN ('payment', 'matched') AND posted_at >= $6 AND posted_at <= $7
		 ORDER BY id LIMIT 1`,
		userID, n.ID, n.Package, n.Title, n.Text, n.PostedAt.Add(-24*time.Hour), n.PostedAt.Add(24*time.Hour)).Scan(&tx)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, false, nil
	}
	if err != nil || !tx.Valid {
		return nil, err == nil, err
	}
	return &tx.Int64, true, nil
}

func (s *Store) finish(ctx context.Context, userID int64, n Notification) (Notification, error) {
	return scan(s.db.QueryRowContext(ctx,
		`UPDATE payment_notifications SET status = $3, detail = $4, transaction_id = $5, template_id = $6
		 WHERE user_id = $1 AND id = $2 RETURNING `+columns,
		userID, n.ID, n.Status, clip(n.Detail, 500), n.TransactionID, n.templateID))
}

// keepUnread is how long the text of a notification from an app the user
// picked is kept when it wasn't read as a payment: long enough to teach
// RudWallet from it (templates.go), and no longer, since such an app (a
// messaging app) may send things that aren't payments at all.
const keepUnread = 3 * 24 * time.Hour

// ForgetUnread blanks the text of every user's notifications from apps they
// picked that weren't read as payments, once kept keepUnread.
func (s *Store) ForgetUnread(ctx context.Context, now time.Time) error {
	builtIn := make([]string, 0, len(apps))
	for pkg := range apps {
		builtIn = append(builtIn, pkg)
	}
	_, err := s.db.ExecContext(ctx,
		`UPDATE payment_notifications SET title = '', body = ''
		 WHERE status = 'ignored' AND package NOT IN (SELECT value FROM json_each($1)) AND created_at < $2 AND (title <> '' OR body <> '')`,
		db.JSONList(builtIn), now.UTC().Add(-keepUnread))
	return err
}

func clip(s string, n int) string {
	if utf8.RuneCountInString(s) <= n {
		return s
	}
	return string([]rune(s)[:n])
}

// ---------- Processing ----------

type Service struct {
	store     *Store
	wallet    *wallet.Store
	recurring *recurring.Store
}

func NewService(st *Store, w *wallet.Store, rec *recurring.Store) *Service {
	return &Service{store: st, wallet: w, recurring: rec}
}

// Receive processes one notification. Receiving it again returns the first
// result, marked Duplicate.
func (s *Service) Receive(ctx context.Context, userID int64, in Incoming, now time.Time) (Notification, error) {
	at := now
	if in.When > 0 {
		at = time.UnixMilli(in.When)
	}
	if at.After(now.Add(time.Hour)) { // a phone with its clock wrong
		at = now
	}
	// The app and the notification's own time identify it; its text may
	// change when the app updates it. Without a time, its text has to do.
	key := in.Package + "|" + strconv.FormatInt(in.When, 10)
	if in.When <= 0 {
		sum := sha256.Sum256([]byte(in.Title + "\x00" + in.Text))
		key = in.Package + "|" + hex.EncodeToString(sum[:16])
	}
	n, fresh, err := s.store.claim(ctx, userID, key, in, at)
	if err != nil || !fresh {
		n.Duplicate = !fresh
		return n, err
	}
	return s.processOrLeave(ctx, userID, n, at), nil
}

// processOrLeave processes a claimed notification. If that fails, the error
// is logged and the notification is left unfinished, to be tried again
// (RetryStuck, or when the phone sends it again), rather than failing the
// phone's whole batch: one notification that can't be recorded mustn't hold
// up the others.
func (s *Service) processOrLeave(ctx context.Context, userID int64, n Notification, at time.Time) Notification {
	done, err := s.process(ctx, userID, n, at)
	if err != nil {
		slog.Error("payment notification not processed", "notification_id", n.ID, "user_id", userID, "package", n.Package, "err", err)
		return n
	}
	return done
}

// RetryStuck processes again the user's notifications left unfinished by an
// error (a few at a time), so they don't wait for the phone to send them
// again, which it doesn't once the server has them.
func (s *Service) RetryStuck(ctx context.Context, userID int64, now time.Time) {
	ns, err := s.store.stuck(ctx, userID, now, 5)
	if err != nil {
		slog.Error("payment notifications: finding unfinished ones", "user_id", userID, "err", err)
		return
	}
	for _, n := range ns {
		s.processOrLeave(ctx, userID, n, n.PostedAt)
	}
}

// process reads a claimed notification and records its payment, if it is one.
func (s *Service) process(ctx context.Context, userID int64, n Notification, at time.Time) (Notification, error) {
	st, err := s.wallet.Settings(ctx, userID)
	if err != nil {
		return n, err
	}
	r, err := s.read(ctx, userID, &n, st.Currency)
	if err != nil {
		return n, err
	}
	n.Status, n.Detail = r.Status, r.Detail
	if r.Status != "payment" {
		return s.store.finish(ctx, userID, n)
	}
	p := r.Payment
	if p.TransitCard {
		tx, again, err := s.store.sameBalance(ctx, userID, n)
		if err != nil {
			return n, err
		}
		if again {
			n.Status, n.Detail, n.TransactionID = "matched", "Already recorded, so it wasn't added again.", tx
			return s.store.finish(ctx, userID, n)
		}
	}
	switch {
	case p.OccurredAt.IsZero(): // the time the notification itself gives, if any, is better
		p.OccurredAt = at
	case !p.Day.IsZero() && !at.Before(p.Day) && at.Before(p.Day.Add(24*time.Hour)):
		p.OccurredAt = at // the notification came the day it was paid
	}
	if err := s.name(ctx, userID, &p, st.Currency); err != nil {
		return n, err
	}
	return s.record(ctx, userID, n, p)
}

// record records the payment a claimed notification or email reports, or
// links it to the record already there, and finishes it.
func (s *Service) record(ctx context.Context, userID int64, n Notification, p wallet.Payment) (Notification, error) {
	t, matched, err := s.wallet.CreateFromNotification(ctx, userID, p)
	if err != nil {
		return n, err
	}
	n.TransactionID = &t.ID
	if matched {
		n.Status, n.Detail = "matched", "Already recorded, so it wasn't added again."
	}
	if !matched && t.DuplicateOfID != nil && !t.Repeat {
		// A possible duplicate is set aside rather than left to review,
		// unless only the same app reported it: nothing else says whether
		// it's one payment or two, so the user does.
		// The notification is linked first, so bringing the record back
		// links it again.
		if n, err = s.store.finish(ctx, userID, n); err != nil {
			return n, err
		}
		aside, err := s.wallet.SetAside(ctx, userID, t.ID)
		if err != nil {
			return n, err
		}
		if aside {
			n.Status, n.Detail, n.TransactionID = "matched", wallet.SetAsideDetail, nil
		}
	}
	return s.store.finish(ctx, userID, n)
}

// name gives a payment its card reported only as a placeholder (placeholder)
// the name of the recurring payment it is, when exactly one fits
// (recurring.Store.Identify), keeping the card's wording in the note. The
// shop's learned category then follows as for any named payment.
func (s *Service) name(ctx context.Context, userID int64, p *wallet.Payment, mine string) error {
	if p.Refund || p.Transfer || !strings.EqualFold(p.Currency, mine) || !placeholder(p.Merchant) {
		return nil
	}
	account, err := s.wallet.LearnedAccount(ctx, userID, p.Source)
	if err != nil || account == nil {
		return err
	}
	name, err := s.recurring.Identify(ctx, userID, *account, p.Amount, p.OccurredAt)
	if err != nil || name == "" {
		return err
	}
	p.Note = strings.TrimSpace("Reported as " + p.Merchant + ". " + p.Note)
	p.Merchant = name
	return nil
}

// read reads a notification: a built-in app's by its own code (Parse), an
// app the user picked by what they taught RudWallet of it, newest first,
// else by general rules (ParseAny). It notes the template that read it.
func (s *Service) read(ctx context.Context, userID int64, n *Notification, mine string) (Read, error) {
	if _, known := apps[n.Package]; known {
		return Parse(n.Package, n.Title, n.Text, mine), nil
	}
	n.templateID = nil
	ts, err := s.store.Templates(ctx, userID, n.Package)
	if err != nil {
		return Read{}, err
	}
	for _, t := range ts {
		if r, ok := t.read(n.App, n.Title, n.Text, mine); ok {
			n.templateID = &t.ID
			return r, nil
		}
	}
	return ParseAny(n.App, n.Title, n.Text, mine), nil
}

// ---------- HTTP ----------

// maxBatch is the most notifications one request may carry. The phone sends
// what it kept while offline, oldest first, in batches.
const maxBatch = 50

type Handler struct {
	store   *Store
	service *Service
}

func NewHandler(st *Store, svc *Service) *Handler { return &Handler{store: st, service: svc} }

func (h *Handler) Register(mux *http.ServeMux, requireUser func(http.Handler) http.Handler) {
	mux.Handle("GET /api/notifications", requireUser(httpx.HandlerFunc(h.recent)))
	mux.Handle("POST /api/notifications", requireUser(httpx.HandlerFunc(h.receive)))
	mux.Handle("GET /api/notification-templates", requireUser(httpx.HandlerFunc(h.templates)))
	mux.Handle("POST /api/notification-templates", requireUser(httpx.HandlerFunc(h.teach)))
	mux.Handle("DELETE /api/notification-templates/{id}", requireUser(httpx.HandlerFunc(h.forgetTemplate)))
}

type list struct {
	Notifications []Notification `json:"notifications"`
}

func (h *Handler) recent(w http.ResponseWriter, r *http.Request) error {
	ns, err := h.store.Recent(r.Context(), account.UserFrom(r).ID, 30)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, list{ns})
	return nil
}

// receive takes {notifications: [...]} and answers with what each became,
// in the same order.
func (h *Handler) receive(w http.ResponseWriter, r *http.Request) error {
	var body struct {
		Notifications []Incoming `json:"notifications"`
	}
	if err := httpx.ReadJSON(w, r, 256<<10, &body); err != nil {
		return err
	}
	if len(body.Notifications) > maxBatch {
		return httpx.Errorf(http.StatusRequestEntityTooLarge, "send at most %d notifications at a time", maxBatch)
	}
	userID := account.UserFrom(r).ID
	out := list{Notifications: []Notification{}}
	for _, in := range body.Notifications {
		if in.Package == "" {
			return httpx.Errorf(http.StatusBadRequest, "each notification needs its app's package")
		}
		n, err := h.service.Receive(r.Context(), userID, in, time.Now())
		if err != nil {
			return err
		}
		if n.Status == "payment" && n.TransactionID != nil && !n.Duplicate {
			// Recorded either way: without the question, it waits in the app.
			if n.Ask, err = h.service.wallet.Ask(r.Context(), userID, *n.TransactionID); err != nil {
				slog.Error("payment notification: what to ask", "notification_id", n.ID, "user_id", userID, "err", err)
			}
		}
		out.Notifications = append(out.Notifications, n)
	}
	// The phone is online and sending: a good moment to try again any that an error left unfinished.
	h.service.RetryStuck(r.Context(), userID, time.Now())
	httpx.WriteJSON(w, http.StatusOK, out)
	return nil
}
