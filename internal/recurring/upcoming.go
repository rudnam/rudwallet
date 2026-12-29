package recurring

// Upcoming payments: everything the user expects to pay or be paid, by
// date. A repeating one is a recurring payment (its next payment, worked
// out from its records); a one-off is kept here (upcoming_payments): this
// month's card bill, a transfer the user plans. A one-off is paid by the
// record that turns up for it, of its kind and amount, between its
// accounts, within matchDays of its date, found when asked and kept.
//
// Each account's balance after the payments still to come is worked out,
// so a bank account that won't cover its card bills is seen before the
// debit fails.

import (
	"context"
	"database/sql"
	"errors"
	"net/http"
	"slices"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/httpx"
	"github.com/rudnam/wallet-app/internal/wallet"
)

const (
	maxOneOffs = 200
	maxNote    = 200
	// matchDays is how far from its date a one-off's record may be.
	matchDays = 10
	// horizonDays is how far ahead a repeating payment's next one is listed.
	horizonDays = 62
	// soonDays is what Wallet's "coming up" line counts.
	soonDays = 14
	// keepPaidDays is how long a paid one-off stays listed.
	keepPaidDays = 7
)

var oneOffKinds = []string{"transfer", "expense", "income"}

// OneOff is a payment expected once.
type OneOff struct {
	ID   int64  `json:"id"`
	Name string `json:"name"`
	// Kind is transfer, expense or income.
	Kind        string `json:"kind"`
	Amount      int64  `json:"amount"`
	DueDate     Date   `json:"due_date"`
	AccountID   int64  `json:"account_id"`
	ToAccountID *int64 `json:"to_account_id"`
	CategoryID  *int64 `json:"category_id"`
	Note        string `json:"note"`
	// TransactionID is the record that paid it.
	TransactionID *int64 `json:"transaction_id"`
}

// Item is one upcoming payment, a one-off or a recurring payment's next.
type Item struct {
	ID int64 `json:"id"`
	// Type is one_off (ID is a one-off's) or recurring (a recurring payment's).
	Type string `json:"type"`
	Name string `json:"name"`
	// Kind is the record it will be: transfer, expense or income.
	Kind string `json:"kind"`
	// Months is how often a recurring one comes back; 0 for a one-off.
	Months      int    `json:"months"`
	Amount      int64  `json:"amount"`
	DueDate     Date   `json:"due_date"`
	AccountID   *int64 `json:"account_id"`
	ToAccountID *int64 `json:"to_account_id"`
	CategoryID  *int64 `json:"category_id"`
	Note        string `json:"note"`
	// Status is due, late (its date has passed) or paid.
	Status        string `json:"status"`
	TransactionID *int64 `json:"transaction_id"`
	// BalanceAfter is the account's balance once this and every payment
	// before it are made, for one still to pay from a known account.
	BalanceAfter *int64 `json:"balance_after"`
	// Short: that balance is below zero, in an account that isn't a card.
	Short bool `json:"short"`
}

// Soon is what Wallet's one line says: what goes out in the next two weeks.
type Soon struct {
	Count int   `json:"count"`
	Total int64 `json:"total"`
	// Until is the last of their dates.
	Until *Date `json:"until"`
	// Short: an account won't cover a payment still to come.
	Short bool `json:"short"`
	// ShortAccountID is the first account that won't.
	ShortAccountID *int64 `json:"short_account_id"`
}

// Upcoming is GET /api/upcoming's answer.
type Upcoming struct {
	Upcoming []Item `json:"upcoming"`
	Soon     Soon   `json:"soon"`
}

// ---------- Store ----------

const oneOffColumns = `id, name, kind, amount, due_date, account_id, to_account_id, category_id, note, transaction_id`

func scanOneOff(row interface{ Scan(...any) error }) (OneOff, error) {
	var o OneOff
	var due string
	var to, cat, tx sql.NullInt64
	err := row.Scan(&o.ID, &o.Name, &o.Kind, &o.Amount, &due, &o.AccountID, &to, &cat, &o.Note, &tx)
	if err != nil {
		return o, err
	}
	o.ToAccountID, o.CategoryID, o.TransactionID = ptr(to), ptr(cat), ptr(tx)
	o.DueDate, err = parseDate(due)
	return o, err
}

// OneOffs are the user's one-offs still to pay, and those paid that were
// due on or after since.
func (s *Store) OneOffs(ctx context.Context, userID int64, since Date) ([]OneOff, error) {
	rows, err := s.db.QueryContext(ctx, `SELECT `+oneOffColumns+` FROM upcoming_payments
		WHERE user_id = $1 AND (transaction_id IS NULL OR due_date >= $2)
		ORDER BY due_date, id`, userID, db.Day(since.Time))
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []OneOff{}
	for rows.Next() {
		o, err := scanOneOff(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, o)
	}
	return out, rows.Err()
}

func (s *Store) OneOff(ctx context.Context, userID, id int64) (OneOff, error) {
	o, err := scanOneOff(s.db.QueryRowContext(ctx,
		`SELECT `+oneOffColumns+` FROM upcoming_payments WHERE user_id = $1 AND id = $2`, userID, id))
	if errors.Is(err, sql.ErrNoRows) {
		return o, db.ErrNotFound
	}
	return o, err
}

func (s *Store) CreateOneOff(ctx context.Context, userID int64, o OneOff) (OneOff, error) {
	var n int
	if err := s.db.QueryRowContext(ctx,
		`SELECT count(*) FROM upcoming_payments WHERE user_id = $1 AND transaction_id IS NULL`, userID).Scan(&n); err != nil {
		return o, err
	}
	if n >= maxOneOffs {
		return o, httpx.Errorf(http.StatusConflict, "you can keep up to 200 upcoming payments")
	}
	err := s.db.QueryRowContext(ctx, `
		INSERT INTO upcoming_payments (user_id, name, kind, amount, due_date, account_id, to_account_id, category_id, note)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9) RETURNING id`,
		userID, o.Name, o.Kind, o.Amount, db.Day(o.DueDate.Time), o.AccountID, o.ToAccountID, o.CategoryID, o.Note).Scan(&o.ID)
	return o, err
}

// UpdateOneOff changes what's expected. Changing it lets the record that
// paid it go: it's looked for again.
func (s *Store) UpdateOneOff(ctx context.Context, userID int64, o OneOff) error {
	return rowsChanged(s.db.ExecContext(ctx, `
		UPDATE upcoming_payments SET name = $3, kind = $4, amount = $5, due_date = $6, account_id = $7,
			to_account_id = $8, category_id = $9, note = $10, transaction_id = NULL
		WHERE user_id = $1 AND id = $2`,
		userID, o.ID, o.Name, o.Kind, o.Amount, db.Day(o.DueDate.Time), o.AccountID, o.ToAccountID, o.CategoryID, o.Note))
}

func (s *Store) DeleteOneOff(ctx context.Context, userID, id int64) error {
	return rowsChanged(s.db.ExecContext(ctx, `DELETE FROM upcoming_payments WHERE user_id = $1 AND id = $2`, userID, id))
}

// matchPaid finds the record that paid each one-off still to pay, and
// keeps it. A record pays one one-off at most.
func (s *Store) matchPaid(ctx context.Context, userID int64, list []OneOff, zone *time.Location) error {
	for i := range list {
		o := &list[i]
		if o.TransactionID != nil {
			continue
		}
		day := time.Date(o.DueDate.Year(), o.DueDate.Month(), o.DueDate.Day(), 0, 0, 0, 0, zone)
		var id int64
		err := s.db.QueryRowContext(ctx, `
			SELECT t.id FROM transactions t
			WHERE t.user_id = $1 AND t.kind = $2 AND t.amount = $3 AND t.account_id = $4
			  AND t.to_account_id IS $5
			  AND t.occurred_at >= $6 AND t.occurred_at < $7
			  AND NOT EXISTS (SELECT 1 FROM upcoming_payments u WHERE u.transaction_id = t.id)
			ORDER BY abs(julianday(t.occurred_at) - julianday($8)), t.id LIMIT 1`,
			userID, o.Kind, o.Amount, o.AccountID, o.ToAccountID,
			day.AddDate(0, 0, -matchDays), day.AddDate(0, 0, matchDays+1), day.Add(12*time.Hour)).Scan(&id)
		if errors.Is(err, sql.ErrNoRows) {
			continue
		}
		if err != nil {
			return err
		}
		_, err = s.db.ExecContext(ctx,
			`UPDATE upcoming_payments SET transaction_id = $3 WHERE user_id = $1 AND id = $2 AND transaction_id IS NULL`,
			userID, o.ID, id)
		if db.IsUniqueViolation(err) {
			continue // another request took it first
		}
		if err != nil {
			return err
		}
		o.TransactionID = &id
	}
	return nil
}

// ---------- Working out ----------

// UpcomingFor lists the user's upcoming payments as of now in zone: the
// one-offs, and each active recurring payment's next within horizonDays.
func (h *Handler) UpcomingFor(ctx context.Context, userID int64, zone *time.Location) (Upcoming, error) {
	return h.UpcomingAt(ctx, userID, time.Now(), zone)
}

// UpcomingAt is UpcomingFor as of now.
func (h *Handler) UpcomingAt(ctx context.Context, userID int64, now time.Time, zone *time.Location) (Upcoming, error) {
	today := dateOf(now.In(zone))
	records, err := h.store.payments(ctx, userID, now.Add(-history), zone)
	if err != nil {
		return Upcoming{}, err
	}
	list, err := h.store.List(ctx, userID)
	if err != nil {
		return Upcoming{}, err
	}
	for i := range list {
		list[i].status(records, today)
	}
	oneOffs, err := h.store.OneOffs(ctx, userID, today.addDays(-keepPaidDays))
	if err != nil {
		return Upcoming{}, err
	}
	if err := h.store.matchPaid(ctx, userID, oneOffs, zone); err != nil {
		return Upcoming{}, err
	}
	accounts, err := h.wallet.Accounts(ctx, userID)
	if err != nil {
		return Upcoming{}, err
	}
	return plan(oneOffs, list, accounts, today), nil
}

// plan puts the one-offs and recurring payments in date order and works
// out each account's balance after them. Recurring payments must have
// their status worked out.
func plan(oneOffs []OneOff, list []Recurring, accounts []wallet.Account, today Date) Upcoming {
	items := []Item{}
	for _, o := range oneOffs {
		acc := o.AccountID
		it := Item{ID: o.ID, Type: "one_off", Name: o.Name, Kind: o.Kind, Amount: o.Amount, DueDate: o.DueDate,
			AccountID: &acc, ToAccountID: o.ToAccountID, CategoryID: o.CategoryID, Note: o.Note,
			TransactionID: o.TransactionID, Status: "due"}
		if o.TransactionID != nil {
			it.Status = "paid"
		} else if o.DueDate.before(today) {
			it.Status = "late"
		}
		items = append(items, it)
	}
	horizon := today.addDays(horizonDays)
	for _, r := range list {
		if !r.Active || r.NextDue == nil || horizon.before(*r.NextDue) {
			continue
		}
		it := Item{ID: r.ID, Type: "recurring", Name: r.Name, Kind: recordKind(r.Kind), Months: r.Months,
			Amount: r.Estimate, DueDate: *r.NextDue, AccountID: r.AccountID, CategoryID: r.CategoryID, Status: "due"}
		if r.ToAccountID != nil {
			it.Kind, it.ToAccountID = "transfer", r.ToAccountID
		}
		if r.Late {
			it.Status = "late"
		}
		items = append(items, it)
	}
	slices.SortStableFunc(items, func(a, b Item) int {
		if c := a.DueDate.Compare(b.DueDate.Time); c != 0 {
			return c
		}
		// Money in before money out on the same day: a salary pays that day's bills.
		if a.Kind == "income" != (b.Kind == "income") {
			if a.Kind == "income" {
				return -1
			}
			return 1
		}
		return strings.Compare(a.Type, b.Type)
	})

	balance, card := map[int64]int64{}, map[int64]bool{}
	for _, a := range accounts {
		balance[a.ID], card[a.ID] = a.Balance, a.Kind == "credit_card"
	}
	u := Upcoming{Upcoming: items}
	soon := today.addDays(soonDays)
	for i := range items {
		it := &items[i]
		if it.Status == "paid" || it.AccountID == nil {
			continue
		}
		from := *it.AccountID
		if _, ok := balance[from]; !ok {
			continue
		}
		if it.Kind == "income" {
			balance[from] += it.Amount
		} else {
			balance[from] -= it.Amount
		}
		if it.Kind == "transfer" && it.ToAccountID != nil {
			if _, ok := balance[*it.ToAccountID]; ok {
				balance[*it.ToAccountID] += it.Amount
			}
		}
		b := balance[from]
		it.BalanceAfter = &b
		it.Short = it.Kind != "income" && b < 0 && !card[from]
		if it.DueDate.after(soon) {
			continue
		}
		if it.Short && !u.Soon.Short {
			u.Soon.Short, u.Soon.ShortAccountID = true, &from
		}
		if it.Kind != "income" {
			u.Soon.Count++
			u.Soon.Total += it.Amount
			d := it.DueDate
			u.Soon.Until = &d
		}
	}
	return u
}

func (d Date) after(o Date) bool { return d.After(o.Time) }

// ---------- HTTP ----------

func (h *Handler) upcoming(w http.ResponseWriter, r *http.Request) error {
	z, err := zone(r)
	if err != nil {
		return err
	}
	u, err := h.UpcomingFor(r.Context(), userID(r), z)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, u)
	return nil
}

// OneOffInput is a one-off as sent: Kind is a transfer when ToAccountID is
// given and an expense otherwise, unless said; a transfer's Name is the
// account it goes to unless given.
type OneOffInput struct {
	Name        string `json:"name"`
	Kind        string `json:"kind"`
	Amount      int64  `json:"amount"`
	DueDate     *Date  `json:"due_date"`
	AccountID   int64  `json:"account_id"`
	ToAccountID *int64 `json:"to_account_id"`
	CategoryID  *int64 `json:"category_id"`
	Note        string `json:"note"`
}

// CheckOneOff checks a one-off sent by the user against their accounts and
// categories.
func (h *Handler) CheckOneOff(ctx context.Context, userID int64, in OneOffInput) (OneOff, error) {
	bad := func(msg string) (OneOff, error) {
		return OneOff{}, httpx.Errorf(http.StatusBadRequest, "%s", msg)
	}
	o := OneOff{Name: strings.TrimSpace(in.Name), Kind: in.Kind, Amount: in.Amount, AccountID: in.AccountID,
		ToAccountID: in.ToAccountID, CategoryID: in.CategoryID, Note: strings.TrimSpace(in.Note)}
	if o.Kind == "" {
		o.Kind = "expense"
		if o.ToAccountID != nil {
			o.Kind = "transfer"
		}
	}
	if in.DueDate == nil {
		return bad("give the date it's due")
	}
	o.DueDate = *in.DueDate
	switch {
	case !slices.Contains(oneOffKinds, o.Kind):
		return bad("kind must be transfer, expense or income")
	case o.Amount <= 0 || o.Amount > maxAmount:
		return bad("enter an amount")
	case utf8.RuneCountInString(o.Note) > maxNote:
		return bad("a note can be up to 200 characters")
	case o.Kind == "transfer" && (o.ToAccountID == nil || *o.ToAccountID == o.AccountID):
		return bad("a transfer needs another account to go to")
	case o.Kind != "transfer" && o.ToAccountID != nil:
		return bad("only a transfer goes to another account")
	case o.Kind == "transfer" && o.CategoryID != nil:
		return bad("a transfer has no category")
	}
	ov, err := h.wallet.Overview(ctx, userID)
	if err != nil {
		return o, err
	}
	name := func(id int64) (string, bool) {
		i := slices.IndexFunc(ov.Accounts, func(a wallet.Account) bool { return a.ID == id })
		if i < 0 {
			return "", false
		}
		return ov.Accounts[i].Name, true
	}
	if _, ok := name(o.AccountID); !ok {
		return bad("no such account")
	}
	if o.ToAccountID != nil {
		to, ok := name(*o.ToAccountID)
		if !ok {
			return bad("no such account")
		}
		if o.Name == "" {
			o.Name = to
		}
	}
	if o.Name == "" || utf8.RuneCountInString(o.Name) > maxName {
		return bad("give it a name of up to 60 characters")
	}
	if o.CategoryID != nil {
		i := slices.IndexFunc(ov.Categories, func(c wallet.Category) bool { return c.ID == *o.CategoryID })
		if i < 0 {
			return bad("no such category")
		}
		if ov.Categories[i].Kind != o.Kind {
			return bad("the category must be an " + o.Kind + " category")
		}
	}
	return o, nil
}

func (h *Handler) readOneOff(w http.ResponseWriter, r *http.Request) (OneOff, error) {
	var in OneOffInput
	if err := httpx.ReadJSON(w, r, 16<<10, &in); err != nil {
		return OneOff{}, err
	}
	return h.CheckOneOff(r.Context(), userID(r), in)
}

func oneOffNotFound(err error) error {
	if errors.Is(err, db.ErrNotFound) {
		return httpx.Errorf(http.StatusNotFound, "no such upcoming payment")
	}
	return err
}

func (h *Handler) createOneOff(w http.ResponseWriter, r *http.Request) error {
	o, err := h.readOneOff(w, r)
	if err != nil {
		return err
	}
	if o, err = h.store.CreateOneOff(r.Context(), userID(r), o); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusCreated, o)
	return nil
}

func (h *Handler) updateOneOff(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r)
	if err != nil {
		return oneOffNotFound(db.ErrNotFound)
	}
	// Another user's is not found, before anything in it is checked.
	if _, err := h.store.OneOff(r.Context(), userID(r), id); err != nil {
		return oneOffNotFound(err)
	}
	o, err := h.readOneOff(w, r)
	if err != nil {
		return err
	}
	o.ID = id
	if err := h.store.UpdateOneOff(r.Context(), userID(r), o); err != nil {
		return oneOffNotFound(err)
	}
	httpx.WriteJSON(w, http.StatusOK, o)
	return nil
}

func (h *Handler) deleteOneOff(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r)
	if err != nil {
		return oneOffNotFound(db.ErrNotFound)
	}
	if err := h.store.DeleteOneOff(r.Context(), userID(r), id); err != nil {
		return oneOffNotFound(err)
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}
