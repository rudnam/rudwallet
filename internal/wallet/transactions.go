package wallet

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"regexp"
	"slices"
	"strconv"
	"strings"
	"time"
	"unicode"

	"github.com/rudnam/wallet-app/internal/db"
)

// Filter narrows List. Zero values mean "any".
type Filter struct {
	From, To   time.Time // To is exclusive
	AccountID  int64
	CategoryID int64
	// WithSubcategories: CategoryID's subcategories' records too.
	WithSubcategories bool
	// Uncategorized lists only records without a category.
	Uncategorized bool
	Query         string
	Status        string
	// Tag lists only records with this tag, ignoring case.
	Tag string
}

// maxList caps one page of records; a month of even heavy use fits.
const maxList = 2000

// txColumns are a record's columns; its tags are rows of transaction_tags,
// which withTags reads.
const txColumns = `id, kind, amount, account_id, to_account_id, category_id, occurred_at, payee, note,
	status, source, source_label, duplicate_of_id, created_at, fund_id, units`

func scanTx(row interface{ Scan(...any) error }) (Transaction, error) {
	var t Transaction
	var to, cat, dup, fund, units sql.NullInt64
	err := row.Scan(&t.ID, &t.Kind, &t.Amount, &t.AccountID, &to, &cat, &t.OccurredAt, &t.Payee, &t.Note,
		&t.Status, &t.Source, &t.SourceLabel, &dup, &t.CreatedAt, &fund, &units)
	t.ToAccountID, t.CategoryID, t.DuplicateOfID = ptr(to), ptr(cat), ptr(dup)
	t.FundID, t.Units = ptr(fund), ptr(units)
	t.Tags = []string{}
	return t, err
}

func ptr(n sql.NullInt64) *int64 {
	if !n.Valid {
		return nil
	}
	return &n.Int64
}

// List returns matching records, newest first.
func (s *Store) List(ctx context.Context, userID int64, f Filter) ([]Transaction, error) {
	where := []string{"user_id = $1"}
	args := []any{userID}
	add := func(cond string, v any) {
		args = append(args, v)
		where = append(where, fmt.Sprintf(cond, len(args)))
	}
	if !f.From.IsZero() {
		add("occurred_at >= $%d", f.From)
	}
	if !f.To.IsZero() {
		add("occurred_at < $%d", f.To)
	}
	if f.AccountID != 0 {
		add("(account_id = $%[1]d OR to_account_id = $%[1]d)", f.AccountID)
	}
	if f.CategoryID != 0 && f.WithSubcategories {
		add("(category_id = $%[1]d OR category_id IN (SELECT id FROM categories WHERE user_id = $1 AND parent_id = $%[1]d))", f.CategoryID)
	} else if f.CategoryID != 0 {
		add("category_id = $%d", f.CategoryID)
	}
	if f.Uncategorized {
		where = append(where, "category_id IS NULL AND kind <> 'transfer'")
	}
	if f.Status != "" {
		add("status = $%d", f.Status)
	}
	if q := strings.TrimSpace(f.Query); q != "" {
		// lower() is Unicode-aware (internal/db); SQLite's LIKE alone ignores
		// the case of A–Z only.
		add(`(lower(payee) LIKE lower($%[1]d) ESCAPE '\' OR lower(note) LIKE lower($%[1]d) ESCAPE '\'
			OR EXISTS (SELECT 1 FROM transaction_tags g WHERE g.transaction_id = transactions.id
				AND lower(g.tag) LIKE lower($%[1]d) ESCAPE '\'))`,
			"%"+escapeLike(q)+"%")
	}
	if tag := strings.TrimSpace(f.Tag); tag != "" {
		add("EXISTS (SELECT 1 FROM transaction_tags g WHERE g.transaction_id = transactions.id AND lower(g.tag) = lower($%d))", tag)
	}
	rows, err := s.db.QueryContext(ctx,
		`SELECT `+txColumns+` FROM transactions WHERE `+strings.Join(where, " AND ")+
			fmt.Sprintf(` ORDER BY occurred_at DESC, id DESC LIMIT %d`, maxList), args...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []Transaction{}
	for rows.Next() {
		t, err := scanTx(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, t)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	rows.Close()
	return out, withTags(ctx, s.db, out)
}

func escapeLike(s string) string {
	return strings.NewReplacer(`\`, `\\`, `%`, `\%`, `_`, `\_`).Replace(s)
}

func (s *Store) Get(ctx context.Context, userID, id int64) (Transaction, error) {
	t, err := tagged(ctx, s.db)(scanTx(s.db.QueryRowContext(ctx,
		`SELECT `+txColumns+` FROM transactions WHERE user_id = $1 AND id = $2`, userID, id)))
	if errors.Is(err, sql.ErrNoRows) {
		return t, db.ErrNotFound
	}
	return t, err
}

// InvalidError is a validation problem the user can fix.
type InvalidError struct{ Msg string }

func (e *InvalidError) Error() string { return e.Msg }

func invalid(format string, args ...any) error { return &InvalidError{fmt.Sprintf(format, args...)} }

// checkRefs makes sure the record's accounts and category are the user's
// own, and fit its kind.
func (s *Store) checkRefs(ctx context.Context, userID int64, t Transaction) error {
	if _, err := s.account(ctx, userID, t.AccountID); errors.Is(err, db.ErrNotFound) {
		return invalid("no such account")
	} else if err != nil {
		return err
	}
	if t.Kind == "transfer" {
		if t.ToAccountID == nil || *t.ToAccountID == t.AccountID {
			return invalid("a transfer needs two different accounts")
		}
		if _, err := s.account(ctx, userID, *t.ToAccountID); errors.Is(err, db.ErrNotFound) {
			return invalid("no such account")
		} else if err != nil {
			return err
		}
		if t.CategoryID != nil {
			return invalid("a transfer has no category")
		}
		return nil
	}
	if t.ToAccountID != nil {
		return invalid("only a transfer has a second account")
	}
	if t.CategoryID != nil {
		c, err := s.category(ctx, userID, *t.CategoryID)
		if errors.Is(err, db.ErrNotFound) {
			return invalid("no such category")
		} else if err != nil {
			return err
		}
		if c.Kind != t.Kind {
			return invalid("%q is an %s category", c.Name, c.Kind)
		}
	}
	return nil
}

func (s *Store) Create(ctx context.Context, userID int64, t Transaction) (Transaction, error) {
	if err := s.setUp(ctx, userID); err != nil {
		return t, err
	}
	if err := s.checkRefs(ctx, userID, t); err != nil {
		return t, err
	}
	if err := s.fitFund(ctx, userID, &t); err != nil {
		return t, err
	}
	if t.Source == "" {
		t.Source = "manual"
	}
	if t.Status == "" {
		t.Status = "confirmed"
	}
	tags, err := s.spellTags(ctx, userID, t.Tags)
	if err != nil {
		return t, err
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return t, err
	}
	defer tx.Rollback()
	// A record sent again with the same ClientID is the one saved the first time.
	created, err := scanTx(tx.QueryRowContext(ctx,
		`INSERT INTO transactions (user_id, kind, amount, account_id, to_account_id, category_id, occurred_at,
			payee, note, status, source, source_label, duplicate_of_id, client_id, created_at, fund_id, units)
		 VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13, NULLIF($14, ''), $15, $16, $17)
		 ON CONFLICT (user_id, client_id) WHERE client_id IS NOT NULL DO NOTHING
		 RETURNING `+txColumns,
		userID, t.Kind, t.Amount, t.AccountID, t.ToAccountID, t.CategoryID, t.OccurredAt,
		t.Payee, t.Note, t.Status, t.Source, t.SourceLabel, t.DuplicateOfID, t.ClientID, db.Now(), t.FundID, t.Units))
	if errors.Is(err, sql.ErrNoRows) {
		return tagged(ctx, tx)(scanTx(tx.QueryRowContext(ctx,
			`SELECT `+txColumns+` FROM transactions WHERE user_id = $1 AND client_id = $2`, userID, t.ClientID)))
	}
	if err != nil {
		return created, err
	}
	if err := setTags(ctx, tx, created.ID, tags); err != nil {
		return created, err
	}
	created.Tags = tags
	return created, tx.Commit()
}

// Update saves the user's edits. When they confirm or correct a record that
// came from an email or a notification, the merchant's category and the card's account are
// remembered for next time; the category only if remember is set. Nil tags
// keep the record's tags: older apps don't send them.
func (s *Store) Update(ctx context.Context, userID int64, t Transaction, remember bool) (Transaction, error) {
	old, err := s.Get(ctx, userID, t.ID)
	if err != nil {
		return t, err
	}
	if err := s.checkRefs(ctx, userID, t); err != nil {
		return t, err
	}
	if t.KeepFund {
		t.FundID, t.Units = old.FundID, old.Units
		if t.Amount != old.Amount {
			t.Units = nil // how many the old amount bought
		}
	}
	if err := s.fitFund(ctx, userID, &t); err != nil {
		return t, err
	}
	if t.Status == "confirmed" {
		t.DuplicateOfID = nil
	} else {
		t.DuplicateOfID = old.DuplicateOfID
	}
	tags := old.Tags
	if t.Tags != nil {
		if tags, err = s.spellTags(ctx, userID, t.Tags); err != nil {
			return t, err
		}
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return t, err
	}
	defer tx.Rollback()
	updated, err := scanTx(tx.QueryRowContext(ctx,
		`UPDATE transactions SET kind = $3, amount = $4, account_id = $5, to_account_id = $6, category_id = $7,
			occurred_at = $8, payee = $9, note = $10, status = $11, duplicate_of_id = $12, fund_id = $13, units = $14
		 WHERE user_id = $1 AND id = $2 RETURNING `+txColumns,
		userID, t.ID, t.Kind, t.Amount, t.AccountID, t.ToAccountID, t.CategoryID,
		t.OccurredAt, t.Payee, t.Note, t.Status, t.DuplicateOfID, t.FundID, t.Units))
	if errors.Is(err, sql.ErrNoRows) {
		return t, db.ErrNotFound
	}
	if err != nil {
		return t, err
	}
	if err := setTags(ctx, tx, updated.ID, tags); err != nil {
		return t, err
	}
	if err := tx.Commit(); err != nil {
		return t, err
	}
	updated.Tags = tags
	if (old.Source == "email" || old.Source == "notification") && updated.Status == "confirmed" {
		if err := s.learn(ctx, userID, updated, remember); err != nil {
			return updated, err
		}
	}
	return updated, nil
}

func (s *Store) learn(ctx context.Context, userID int64, t Transaction, category bool) error {
	if key := PayeeKey(t.Payee); category && key != "" && t.CategoryID != nil {
		if _, err := s.db.ExecContext(ctx,
			`INSERT INTO payee_rules (user_id, payee_key, category_id) VALUES ($1, $2, $3)
			 ON CONFLICT (user_id, payee_key) DO UPDATE SET category_id = EXCLUDED.category_id`,
			userID, key, *t.CategoryID); err != nil {
			return err
		}
	}
	if t.SourceLabel != "" && t.Source != "email" {
		if _, err := s.db.ExecContext(ctx,
			`INSERT INTO source_rules (user_id, source, account_id) VALUES ($1, $2, $3)
			 ON CONFLICT (user_id, source) DO UPDATE SET account_id = EXCLUDED.account_id`,
			userID, t.SourceLabel, t.AccountID); err != nil {
			return err
		}
	}
	if t.Source == "email" && t.Kind != "transfer" {
		// The senders are the ones the user set up: a correction changes
		// one's account, and nothing brings back one they removed. A
		// transfer can be money into the sender's account, not from it.
		if _, err := s.db.ExecContext(ctx,
			`UPDATE source_rules SET account_id = $3 WHERE user_id = $1 AND source = $2`,
			userID, t.SourceLabel, t.AccountID); err != nil {
			return err
		}
	}
	if rule := transferRule(t); rule != "" && t.ToAccountID != nil {
		if _, err := s.db.ExecContext(ctx,
			`INSERT INTO source_rules (user_id, source, account_id) VALUES ($1, $2, $3)
			 ON CONFLICT (user_id, source) DO UPDATE SET account_id = EXCLUDED.account_id`,
			userID, rule, *t.ToAccountID); err != nil {
			return err
		}
	}
	return nil
}

func (s *Store) Delete(ctx context.Context, userID, id int64) error {
	n, err := s.trash(ctx, userID, []int64{id}, false)
	if err == nil && n == 0 {
		return db.ErrNotFound
	}
	return err
}

// PayeeKey normalises a merchant name for matching: full-width letters and
// digits become ASCII, case and spacing are ignored, and trailing markers
// such as "*" are dropped.
func PayeeKey(payee string) string {
	var b strings.Builder
	for _, r := range payee {
		switch {
		case r >= 0xFF01 && r <= 0xFF5E: // full-width ASCII
			r -= 0xFEE0
		case r == 0x3000:
			r = ' '
		}
		b.WriteRune(unicode.ToLower(r))
	}
	return strings.TrimRight(strings.Join(strings.Fields(b.String()), " "), "*・ ")
}

// ---------- Records from notifications ----------

// Payment is a payment read from a phone notification, ready to record.
type Payment struct {
	Amount     int64
	Currency   string
	Refund     bool
	Merchant   string
	OccurredAt time.Time
	// Source names what paid (e.g. the card), so the account can be learned.
	Source string
	Note   string
	// Day is set when the notification gave the date but not the time: the
	// start of that day. Such a notification can come after another one
	// from the same source that reported the payment as it was made
	// (PayPay's 支払いが完了しました after 支払いを受け付けました), so that
	// record, the same amount on the same day, is this payment.
	Day time.Time
	// Untimed is set when a notification that usually gives the payment's
	// time didn't, so OccurredAt is only when it came: one sent again hours
	// later looks like another payment (see repeats).
	Untimed bool
	// TransitCard is set when the phone's own Suica or PASMO paid: from the
	// account named after the card, and, unless the user filed the card's
	// payments elsewhere, under public transport.
	TransitCard bool
	// Unsure is set when the payment was read by general rules (an app the
	// user picked), which can be wrong: it always waits for review.
	Unsure bool
	// Transfer is set when the money went to another of the user's
	// accounts (PayPay's withdrawal to the bank): To names it as the
	// notification does ("*****45"), and is the record's payee.
	// When ToSource is set (e.g. a PayPay balance charge), the transfer
	// goes into the account for ToSource, and Source ("PayPay charge")
	// learns the funding account.
	Transfer bool
	To       string
	ToSource string

	// The rest is for a payment an assistant read from the user's mail
	// (internal/notify/email.go). Email is set for one, and Source is then
	// the address that sent it.
	Email bool
	// AccountID and ToAccountID are where the money moved, as the assistant
	// read it: else the sender's account (learned), and a guess.
	AccountID, ToAccountID *int64
	// CategoryID is the assistant's suggestion, for a shop without a learned
	// category. A suggestion waits for review.
	CategoryID    *int64
	FundID, Units *int64
	// RecordID is a record this email also reports: it only fills in the
	// record's fund and units.
	RecordID *int64
}

// EmailPackage is the package payment_notifications keeps emails under.
const EmailPackage = "email"

// via is how the payment was reported, as transactions.source says it.
func (p Payment) via() string {
	if p.Email {
		return "email"
	}
	return "notification"
}

// SameMoment is how far apart two reports of one payment can be: a record
// typed in at the till and the phone's notification are minutes apart.
const SameMoment = 15 * time.Minute

// repeatWindow is how long after a payment its notification may come again.
// Short of a day, so the same purchase every morning isn't taken for one.
const repeatWindow = 12 * time.Hour

// CreateFromNotification records a payment from a phone notification or an email,
// unless it was already recorded another way (an import, or by hand): that
// record is returned instead (matched). Each record matches at most one
// notification and one email, so two equal payments in a row stay two.
//
// A new record gets the account learned for the card (else the default
// account, else a guess: see guessAccount) and the category learned for the
// merchant. It waits for review unless the user turned on auto-confirm, the
// category is known, the account wasn't a guess and the payment wasn't read
// by general rules (Unsure). A record with the same amount within a day is flagged
// as a possible duplicate, and never confirmed automatically; so is one whose
// notification may be an earlier one sent again (Repeat).
func (s *Store) CreateFromNotification(ctx context.Context, userID int64, p Payment) (Transaction, bool, error) {
	st, err := s.Settings(ctx, userID)
	if err != nil {
		return Transaction{}, false, err
	}
	t := Transaction{
		Kind: "expense", Amount: p.Amount, OccurredAt: p.OccurredAt, Payee: p.Merchant, Note: p.Note,
		Status: "review", Source: p.via(), SourceLabel: p.Source, FundID: p.FundID, Units: p.Units,
	}
	if p.Refund {
		t.Kind = "income"
	}
	if p.Transfer {
		t.Kind, t.Payee = "transfer", p.To
	}
	if t.OccurredAt.IsZero() {
		t.OccurredAt = time.Now()
	}
	if p.Currency != "" && !strings.EqualFold(p.Currency, st.Currency) {
		// No exchange rates here: the user enters what it cost in their currency.
		t.Note = strings.TrimSpace(fmt.Sprintf("Charged %s %s. Enter the amount in %s. %s",
			FormatMinor(p.Amount, p.Currency), strings.ToUpper(p.Currency), st.Currency, t.Note))
		t.Amount = 0
	}

	if p.RecordID != nil {
		same, err := s.Get(ctx, userID, *p.RecordID)
		if err != nil {
			return t, false, err
		}
		same, err = s.fillFund(ctx, userID, same, p)
		return same, true, err
	}
	learned := p.AccountID
	if learned == nil {
		if learned, err = s.LearnedAccount(ctx, userID, p.Source); err != nil {
			return t, false, err
		}
	}
	if learned == nil && p.TransitCard {
		if learned, err = s.transitAccount(ctx, userID, p.Merchant); err != nil {
			return t, false, err
		}
	}
	if same, ok, err := s.reportedBefore(ctx, userID, t, p.Day); err != nil || ok {
		return same, ok, err
	}
	if same, ok, err := s.samePayment(ctx, userID, t, learned, p.Day); err != nil {
		return same, ok, err
	} else if ok {
		same, err = s.fillFund(ctx, userID, same, p)
		return same, true, err
	}
	if same, ok, err := s.sameAsTransfer(ctx, userID, t, learned, p, st.AutoConfirm); err != nil || ok {
		return same, ok, err
	}

	// guessed: no rule for the card and no default account, so the account
	// is a guess the user should see before it counts.
	guessed := false
	switch {
	case t.Kind == "transfer" && p.ToSource != "":
		learnedTo, err := s.LearnedAccount(ctx, userID, p.ToSource)
		if err != nil {
			return t, false, err
		}
		var to int64
		if learnedTo != nil {
			to = *learnedTo
		} else {
			if to, err = s.guessAccount(ctx, userID, p.ToSource); err != nil {
				return t, false, err
			}
			guessed = true
		}
		if learned != nil && *learned != to {
			t.AccountID = *learned
		} else {
			if t.AccountID, err = s.otherAccount(ctx, userID, to); err != nil {
				return t, false, err
			}
			guessed = true
		}
		if t.AccountID == 0 {
			t.Kind, t.AccountID = "income", to
		} else {
			t.ToAccountID = &to
		}
	case learned != nil:
		t.AccountID = *learned
	case st.DefaultAccountID != nil:
		t.AccountID = *st.DefaultAccountID
	default:
		if t.AccountID, err = s.guessAccount(ctx, userID, p.Source); err != nil {
			return t, false, err
		}
		guessed = true
	}
	if t.Kind == "transfer" && p.ToAccountID != nil {
		t.ToAccountID = p.ToAccountID
	} else if t.Kind == "transfer" && p.ToSource == "" {
		to, learnedTo, err := s.transferTarget(ctx, userID, t)
		if err != nil {
			return t, false, err
		}
		if to == 0 { // no other account to move it to: what left the account is all there is
			t.Kind = "expense"
		} else {
			t.ToAccountID = &to
			guessed = guessed || !learnedTo
		}
	}
	if t.Kind == "expense" {
		t.CategoryID, err = s.ruleCategory(ctx, userID, p.Merchant)
		if err != nil {
			return t, false, err
		}
	}
	if t.CategoryID == nil && p.TransitCard && t.Kind == "expense" {
		cats, err := s.Categories(ctx, userID)
		if err != nil {
			return t, false, err
		}
		g := ImportCategory{Kind: t.Kind}
		suggestNamed(cats, &g, "Public transport")
		t.CategoryID = g.CategoryID
	}
	suggested := t.CategoryID == nil && p.CategoryID != nil && t.Kind != "transfer"
	if suggested {
		t.CategoryID = p.CategoryID
	}

	var dup int64
	err = s.db.QueryRowContext(ctx,
		`SELECT id FROM transactions
		 WHERE user_id = $1 AND kind = $2 AND amount = $3 AND amount > 0
		   AND occurred_at >= $8 AND occurred_at <= $9
		   -- Two notifications about the same card, or emails from the same
		   -- sender, are two payments (the same one twice is caught before
		   -- this): compare with other sources.
		   AND NOT (source = $10 AND source_label = $5)
		   -- A transit card says what it paid itself, often a fare that costs
		   -- the same as another: only its own account can have it already.
		   AND (account_id = $6 OR NOT ($11 OR source_label LIKE 'Osaifu-Keitai · %'))
		   -- Chained transfers (A -> B and B -> C) are not duplicates of each other.
		   AND ($2 <> 'transfer' OR account_id = $6 OR to_account_id = $7)
		   -- A record made another way that a notification already matched is
		   -- explained by it: the same amount again is another payment (a
		   -- second tap at the till), not this one reported twice.
		   AND NOT (source <> $10
		     AND EXISTS (SELECT 1 FROM payment_notifications n WHERE n.user_id = $1 AND n.transaction_id = transactions.id
		       AND (n.package = 'email') = ($10 = 'email')))
		 ORDER BY abs(julianday(occurred_at) - julianday($4)) LIMIT 1`,
		userID, t.Kind, t.Amount, t.OccurredAt, t.SourceLabel, t.AccountID, t.ToAccountID,
		t.OccurredAt.Add(-24*time.Hour), t.OccurredAt.Add(24*time.Hour), t.Source, p.TransitCard).Scan(&dup)
	switch {
	case err == nil:
		t.DuplicateOfID = &dup
	case !errors.Is(err, sql.ErrNoRows):
		return t, false, err
	}
	if t.DuplicateOfID == nil && p.Untimed {
		if t.DuplicateOfID, err = s.repeats(ctx, userID, t); err != nil {
			return t, false, err
		}
		t.Repeat = t.DuplicateOfID != nil
	}
	if st.AutoConfirm && !p.Unsure && !guessed && !suggested && (t.CategoryID != nil || t.Kind == "transfer") && t.DuplicateOfID == nil && t.Amount > 0 {
		t.Status = "confirmed"
	}
	repeat := t.Repeat
	t, err = s.Create(ctx, userID, t)
	t.Repeat = repeat
	return t, false, err
}

// samePayment finds the record of this payment made another way: one no
// notification has claimed, with the same amount, within SameMoment. A
// record the user already confirmed must also be in the account learned for
// this card, if there is one. Likewise for an email, which may give only
// the day it was: then it's any record of that day.
func (s *Store) samePayment(ctx context.Context, userID int64, t Transaction, learned *int64, day time.Time) (Transaction, bool, error) {
	if t.Amount <= 0 {
		return t, false, nil
	}
	from, to := t.OccurredAt.Add(-SameMoment), t.OccurredAt.Add(SameMoment)
	if t.Source == "email" && !day.IsZero() {
		from, to = day, day.AddDate(0, 0, 1).Add(-time.Millisecond)
	}
	same, err := tagged(ctx, s.db)(scanTx(s.db.QueryRowContext(ctx,
		`SELECT `+txColumns+` FROM transactions
		 WHERE user_id = $1 AND kind = $2 AND amount = $3
		   AND occurred_at >= $5 AND occurred_at <= $7
		   AND (status = 'review' OR $6 IS NULL OR account_id = $6)
		   AND source <> $8
		   AND NOT EXISTS (SELECT 1 FROM payment_notifications n WHERE n.transaction_id = transactions.id
		     AND (n.package = 'email') = ($8 = 'email'))
		 ORDER BY abs(julianday(occurred_at) - julianday($4)), id LIMIT 1`,
		userID, t.Kind, t.Amount, t.OccurredAt, from, learned, to, t.Source)))
	if errors.Is(err, sql.ErrNoRows) {
		return t, false, nil
	}
	if err != nil {
		return t, false, err
	}
	return same, true, nil
}

// sameAsTransfer finds the record of this payment when one report calls it
// an expense and the other a transfer: a card's notification names Suica as
// it would a shop, while the email, or the user, says the money went to
// their Suica. It must be from the same account, within SameMoment, and not
// yet claimed by a report of this kind. The transfer knows more, so an
// expense a notification made becomes it.
func (s *Store) sameAsTransfer(ctx context.Context, userID int64, t Transaction, from *int64, p Payment, autoConfirm bool) (Transaction, bool, error) {
	other := "transfer"
	switch {
	case from == nil || t.Amount <= 0 || !p.Day.IsZero():
		return t, false, nil
	case t.Kind == "transfer" && p.ToAccountID != nil && *p.ToAccountID != *from:
		other = "expense"
	case t.Kind != "expense":
		return t, false, nil
	}
	same, err := tagged(ctx, s.db)(scanTx(s.db.QueryRowContext(ctx,
		`SELECT `+txColumns+` FROM transactions
		 WHERE user_id = $1 AND kind = $2 AND amount = $3 AND account_id = $4
		   AND occurred_at >= $6 AND occurred_at <= $7
		   AND source <> $8 AND (kind = 'transfer' OR source = 'notification')
		   AND NOT EXISTS (SELECT 1 FROM payment_notifications n WHERE n.transaction_id = transactions.id
		     AND (n.package = 'email') = ($8 = 'email'))
		 ORDER BY abs(julianday(occurred_at) - julianday($5)), id LIMIT 1`,
		userID, other, t.Amount, *from, t.OccurredAt, t.OccurredAt.Add(-SameMoment), t.OccurredAt.Add(SameMoment), t.Source)))
	if errors.Is(err, sql.ErrNoRows) {
		return t, false, nil
	}
	if err != nil {
		return t, false, err
	}
	if same.Kind == "expense" {
		same.Kind, same.ToAccountID, same.CategoryID = "transfer", p.ToAccountID, nil
		same.FundID, same.Units, same.Tags = p.FundID, p.Units, nil // nil tags: keep them
		if autoConfirm {
			same.Status = "confirmed"
		}
		same, err = s.Update(ctx, userID, same, false)
	}
	return same, err == nil, err
}

// repeats finds the payment an untimed notification may be reporting again:
// the same shop, amount and account, reported by the same app earlier within
// repeatWindow. Within SameMoment they are two payments, as two taps in a
// row are. The record may have become a transfer since, or been an email's
// that the first notification was matched to.
func (s *Store) repeats(ctx context.Context, userID int64, t Transaction) (*int64, error) {
	rows, err := s.db.QueryContext(ctx,
		`SELECT id, payee FROM transactions
		 WHERE user_id = $1 AND kind IN ($2, 'transfer') AND amount = $3 AND amount > 0 AND account_id = $4
		   AND occurred_at >= $5 AND occurred_at < $6
		   AND (source = 'notification' AND source_label = $7
		     OR source <> 'notification' AND EXISTS (SELECT 1 FROM payment_notifications n
		       WHERE n.user_id = $1 AND n.transaction_id = transactions.id AND n.package <> 'email'))
		 ORDER BY occurred_at DESC, id DESC`,
		userID, t.Kind, t.Amount, t.AccountID, t.OccurredAt.Add(-repeatWindow), t.OccurredAt.Add(-SameMoment), t.SourceLabel)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	for rows.Next() {
		var id int64
		var payee string
		if err := rows.Scan(&id, &payee); err != nil {
			return nil, err
		}
		if PayeeKey(payee) == PayeeKey(t.Payee) {
			return &id, nil
		}
	}
	return nil, rows.Err()
}

// fillFund adds what an email says was bought to a record that doesn't say.
func (s *Store) fillFund(ctx context.Context, userID int64, t Transaction, p Payment) (Transaction, error) {
	if p.FundID == nil || t.FundID != nil && (*t.FundID != *p.FundID || t.Units != nil || p.Units == nil) {
		return t, nil
	}
	if t.Kind != "transfer" {
		return t, invalid("only a transfer into or out of an investment account buys or sells a fund: change that record's kind first")
	}
	t.FundID, t.Units, t.Tags = p.FundID, p.Units, nil
	return s.Update(ctx, userID, t, false)
}

// reportedBefore finds the record an earlier notification from the same
// source made for this payment, when this notification gives only its day:
// the same amount during that day, not already matched by another
// notification.
func (s *Store) reportedBefore(ctx context.Context, userID int64, t Transaction, day time.Time) (Transaction, bool, error) {
	if day.IsZero() || t.Amount <= 0 || t.Source != "notification" {
		return t, false, nil
	}
	same, err := tagged(ctx, s.db)(scanTx(s.db.QueryRowContext(ctx,
		`SELECT `+txColumns+` FROM transactions
		 WHERE user_id = $1 AND kind = $2 AND amount = $3
		   AND occurred_at >= $4 AND occurred_at < $7
		   AND source = 'notification' AND source_label = $5
		   AND NOT EXISTS (SELECT 1 FROM payment_notifications n WHERE n.transaction_id = transactions.id AND n.status = 'matched')
		 ORDER BY (payee = $6) DESC, occurred_at, id LIMIT 1`,
		userID, t.Kind, t.Amount, day, t.SourceLabel, t.Payee, day.Add(24*time.Hour))))
	if errors.Is(err, sql.ErrNoRows) {
		return t, false, nil
	}
	if err != nil {
		return t, false, err
	}
	return same, true, nil
}

// transferRule is what source_rules remembers a notified transfer's
// destination under: the app's label and the destination as it names it.
func transferRule(t Transaction) string {
	if t.Kind != "transfer" || t.Source != "notification" || t.SourceLabel == "" || PayeeKey(t.Payee) == "" {
		return ""
	}
	return "to:" + t.SourceLabel + ":" + PayeeKey(t.Payee)
}

// transferTarget is where a notified transfer goes: the account the user
// chose for this destination before (learned), else another account.
func (s *Store) transferTarget(ctx context.Context, userID int64, t Transaction) (id int64, learned bool, err error) {
	rule, err := s.LearnedAccount(ctx, userID, transferRule(t))
	if err != nil {
		return 0, false, err
	}
	if rule != nil && *rule != t.AccountID {
		return *rule, true, nil
	}
	id, err = s.otherAccount(ctx, userID, t.AccountID)
	return id, false, err
}

// otherAccount picks another account for one side of a transfer: a bank
// account first, else any other account that isn't cash, else any other;
// 0 if excludeID is the only account. Never an investment account: what
// goes there the user says.
func (s *Store) otherAccount(ctx context.Context, userID, excludeID int64) (int64, error) {
	var id int64
	err := s.db.QueryRowContext(ctx,
		`SELECT a.id FROM wallet_accounts a WHERE a.user_id = $1 AND a.id <> $2 AND NOT a.invests
		 ORDER BY a.archived, a.kind = 'bank' DESC, a.kind = 'cash', `+accountOrder+` LIMIT 1`, userID, excludeID).Scan(&id)
	if errors.Is(err, sql.ErrNoRows) {
		return 0, nil
	}
	return id, err
}

// LearnedAccount is the account the user chose for a card before, or nil.
func (s *Store) LearnedAccount(ctx context.Context, userID int64, source string) (*int64, error) {
	if source == "" {
		return nil, nil
	}
	var id int64
	err := s.db.QueryRowContext(ctx,
		`SELECT account_id FROM source_rules WHERE user_id = $1 AND source = $2`, userID, source).Scan(&id)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &id, nil
}

// transitAccount is the account of a phone's transit card, before the user
// has placed it: the only e-money account named after it ("Suica" for
// "モバイルSuica"), or nil.
func (s *Store) transitAccount(ctx context.Context, userID int64, card string) (*int64, error) {
	rows, err := s.db.QueryContext(ctx,
		`SELECT id, name FROM wallet_accounts WHERE user_id = $1 AND kind = 'e_money' AND NOT archived`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	words := cardWords.FindAllString(PayeeKey(card), -1)
	var found *int64
	for rows.Next() {
		var id int64
		var name string
		if err := rows.Scan(&id, &name); err != nil {
			return nil, err
		}
		if !slices.ContainsFunc(words, func(w string) bool { return strings.Contains(PayeeKey(name), w) }) {
			continue
		}
		if found != nil {
			return nil, rows.Err()
		}
		found = &id
	}
	return found, rows.Err()
}

// defaultAccount is the user's default account, else their first.
func (s *Store) defaultAccount(ctx context.Context, userID int64, st Settings) (int64, error) {
	if st.DefaultAccountID != nil {
		return *st.DefaultAccountID, nil
	}
	var id int64
	err := s.db.QueryRowContext(ctx,
		`SELECT a.id FROM wallet_accounts a WHERE a.user_id = $1 AND NOT a.invests ORDER BY a.archived, `+accountOrder+` LIMIT 1`, userID).Scan(&id)
	if errors.Is(err, sql.ErrNoRows) {
		// Every account was deleted; make one so the payment isn't lost.
		err = s.db.QueryRowContext(ctx,
			`INSERT INTO wallet_accounts (user_id, name, kind) VALUES ($1, 'Cash', 'cash')
			 ON CONFLICT (user_id, name) DO UPDATE SET name = EXCLUDED.name RETURNING id`, userID).Scan(&id)
	}
	return id, err
}

// cardWords are the words of a card's name that can name an account:
// "amazon" in Vpass's "Ａｍａｚｏｎマスター", "paypay" and "card" in "PayPay Card".
var cardWords = regexp.MustCompile(`[a-z0-9]{3,}`)

// guessAccount is where a payment from a card the user hasn't placed yet
// goes when they chose no default account: the account whose name fits the
// card best, preferring a card account for a card and an e-money one for a
// wallet's balance; else the first that isn't cash, since a notification
// is never a cash payment; else the first.
func (s *Store) guessAccount(ctx context.Context, userID int64, source string) (int64, error) {
	rows, err := s.db.QueryContext(ctx,
		`SELECT a.id, a.name, a.kind FROM wallet_accounts a WHERE a.user_id = $1 AND NOT a.archived AND NOT a.invests ORDER BY `+accountOrder, userID)
	if err != nil {
		return 0, err
	}
	defer rows.Close()
	label := source
	if _, card, ok := strings.Cut(source, " · "); ok {
		label = card // "Vpass · Ａｍａｚｏｎマスター": the card, not the app
	}
	key := PayeeKey(label)
	words := cardWords.FindAllString(key, -1)
	fits := "e_money"
	if isCard(key) || strings.Contains(label, "••") || strings.HasPrefix(source, "Vpass") {
		fits = "credit_card"
	}
	best, bestScore := int64(0), -1
	for rows.Next() {
		var id int64
		var name, kind string
		if err := rows.Scan(&id, &name, &kind); err != nil {
			return 0, err
		}
		score, named := 0, PayeeKey(name)
		if kind != "cash" {
			score = 1
		}
		if key != "" && named == key {
			score += 8
		}
		for _, w := range words {
			if strings.Contains(named, w) {
				score += 4
			}
		}
		if score > 1 && kind == fits {
			score += 2
		}
		if score > bestScore {
			best, bestScore = id, score
		}
	}
	if err := rows.Err(); err != nil {
		return 0, err
	}
	if bestScore < 0 { // every account archived or deleted
		return s.defaultAccount(ctx, userID, Settings{})
	}
	return best, nil
}

// ruleCategory finds the expense category learned for a merchant: an exact
// match, else the longest learned name the merchant starts with (so a
// chain's branches share one rule). Rules have no kind of their own, so one
// can point at an income category (chosen by hand, or a category whose kind
// changed); that rule is passed over, as an expense can't take it.
func (s *Store) ruleCategory(ctx context.Context, userID int64, merchant string) (*int64, error) {
	key := PayeeKey(merchant)
	if key == "" {
		return nil, nil
	}
	var id int64
	err := s.db.QueryRowContext(ctx,
		`SELECT r.category_id FROM payee_rules r JOIN categories c ON c.id = r.category_id AND c.kind = 'expense'
		 WHERE r.user_id = $1 AND (r.payee_key = $2 OR (length(r.payee_key) >= 3 AND substr($2, 1, length(r.payee_key)) = r.payee_key))
		 ORDER BY length(r.payee_key) DESC LIMIT 1`, userID, key).Scan(&id)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	return &id, nil
}

// ParseMinor reads a decimal amount, e.g. "12.50" or "-1,200", as whole
// minor units of the currency. ok is false for more decimals than the
// currency has, or anything but a number.
func ParseMinor(s, currency string) (int64, bool) {
	s = strings.ReplaceAll(strings.TrimSpace(s), ",", "")
	neg := strings.HasPrefix(s, "-")
	s = strings.TrimPrefix(s, "-")
	exp := CurrencyExponent(currency)
	whole, frac, _ := strings.Cut(s, ".")
	if whole == "" || len(frac) > exp || strings.Trim(whole+frac, "0123456789") != "" {
		return 0, false
	}
	n, err := strconv.ParseInt(whole+frac+strings.Repeat("0", exp-len(frac)), 10, 64)
	if err != nil || n > maxAmount {
		return 0, false
	}
	if neg {
		n = -n
	}
	return n, true
}

// FormatMinor writes whole minor units as a plain decimal, e.g. 1250 USD as "12.50".
func FormatMinor(amount int64, currency string) string {
	exp := CurrencyExponent(currency)
	if exp == 0 {
		return fmt.Sprint(amount)
	}
	sign := ""
	if amount < 0 {
		sign, amount = "-", -amount
	}
	div := int64(1)
	for range exp {
		div *= 10
	}
	return fmt.Sprintf("%s%d.%0*d", sign, amount/div, exp, amount%div)
}
