// Package goals is what the user is saving up for: a car next year, or
// enough to retire on. A goal follows money the wallet already knows about:
// everything the user has, one account's balance, or what they put aside
// for it. How far along it is, when it will be there and the years ahead
// (plan.go) are worked out from the records when asked, so a record added
// any way counts.
package goals

import (
	"context"
	"database/sql"
	"errors"
	"slices"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/wallet"
)

// What a goal follows.
const (
	Worth    = "worth"     // everything the user has
	Account  = "account"   // one account's balance
	SetAside = "set_aside" // what they put aside for it
)

const (
	maxName  = 60
	maxGoals = 50
	// maxDeposits bounds one goal's list: 40 years of one a week.
	maxDeposits = 2000
	maxAmount   = 1_000_000_000_000
)

// jst is when a new day begins for money put aside by itself: the app knows
// no user's own time zone when nobody is asking.
var jst = time.FixedZone("JST", 9*60*60)

// InvalidError is a problem with what the user gave, in words for them.
type InvalidError struct{ Msg string }

func (e *InvalidError) Error() string { return e.Msg }

func invalid(msg string) error { return &InvalidError{msg} }

type Goal struct {
	ID   int64  `json:"id"`
	Name string `json:"name"`
	// Icon is a glyph key, as categories have.
	Icon   string `json:"icon"`
	Amount int64  `json:"amount"`
	// Follows is "worth", "account" or "set_aside"; AccountID is the account
	// for "account", null once that account is deleted.
	Follows   string `json:"follows"`
	AccountID *int64 `json:"account_id"`
	// Monthly is what goes towards it each month (0 for one that follows
	// everything: the plan says how fast that grows), and AddDay the day of
	// the month it's put aside by itself; null when the user adds it.
	Monthly int64 `json:"monthly"`
	AddDay  *int  `json:"add_day"`
	// NextAdd is when that is next, YYYY-MM-DD.
	NextAdd *string `json:"next_add"`
	// Spends: the money is spent once it's all there.
	Spends bool       `json:"spends"`
	DoneAt *time.Time `json:"done_at"`

	// Saved is how much is there.
	Saved int64 `json:"saved"`
	// Ready is the month (YYYY-MM) it will all be there, going by the plan;
	// null if never, or if it already is.
	Ready *string `json:"ready"`
	// WorthThen is what the user will have in all that month; null without one.
	WorthThen *int64 `json:"worth_then"`
	// Deposits are what was put aside, newest first.
	Deposits []Deposit `json:"deposits"`
}

type Deposit struct {
	ID     int64     `json:"id"`
	Amount int64     `json:"amount"`
	At     time.Time `json:"at"`
}

// Store scopes every query by user ID.
type Store struct {
	db     *sql.DB
	wallet *wallet.Store
}

func NewStore(conn *sql.DB, w *wallet.Store) *Store { return &Store{db: conn, wallet: w} }

// list reads the user's goals with what's saved for each, but not when
// they'll be ready.
func (s *Store) list(ctx context.Context, userID, worth int64, accounts []wallet.Account) ([]Goal, error) {
	rows, err := s.db.QueryContext(ctx, `
		SELECT id, name, icon, amount, follows, account_id, monthly, add_day, next_add, spends, done_at
		FROM goals WHERE user_id = $1 ORDER BY id`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []Goal{}
	for rows.Next() {
		g := Goal{Deposits: []Deposit{}}
		if err := rows.Scan(&g.ID, &g.Name, &g.Icon, &g.Amount, &g.Follows, &g.AccountID, &g.Monthly, &g.AddDay, &g.NextAdd, &g.Spends, &g.DoneAt); err != nil {
			return nil, err
		}
		switch g.Follows {
		case Worth:
			g.Saved = max(worth, 0)
		case Account:
			for _, a := range accounts {
				if g.AccountID != nil && a.ID == *g.AccountID {
					g.Saved = max(a.Balance, 0)
				}
			}
		}
		out = append(out, g)
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	rows.Close()

	rows, err = s.db.QueryContext(ctx, `
		SELECT d.goal_id, d.id, d.amount, d.at FROM goal_deposits d JOIN goals g ON g.id = d.goal_id
		WHERE g.user_id = $1 ORDER BY d.at DESC, d.id DESC`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	for rows.Next() {
		var goal int64
		var d Deposit
		if err := rows.Scan(&goal, &d.ID, &d.Amount, &d.At); err != nil {
			return nil, err
		}
		i := slices.IndexFunc(out, func(g Goal) bool { return g.ID == goal })
		if i < 0 || out[i].Follows != SetAside {
			continue
		}
		out[i].Saved += d.Amount
		out[i].Deposits = append(out[i].Deposits, d)
	}
	return out, rows.Err()
}

// goal is one of the user's, with what's saved for it.
func (s *Store) goal(ctx context.Context, userID, id int64) (Goal, error) {
	p, err := s.Plan(ctx, userID, time.Now(), time.UTC)
	if err != nil {
		return Goal{}, err
	}
	for _, g := range p.Goals {
		if g.ID == id {
			return g, nil
		}
	}
	return Goal{}, db.ErrNotFound
}

// Check tidies a goal the user is about to add, or says what's wrong with it.
func (s *Store) Check(ctx context.Context, userID int64, g Goal) (Goal, error) {
	err := s.check(ctx, userID, &g)
	return g, err
}

// check tidies what the user gave for a goal, and says what's wrong with it.
func (s *Store) check(ctx context.Context, userID int64, g *Goal) error {
	g.Name = strings.TrimSpace(g.Name)
	if g.Name == "" || utf8.RuneCountInString(g.Name) > maxName {
		return invalid("a goal name must be 1 to 60 characters")
	}
	if len(g.Icon) > 40 {
		return invalid("no such icon")
	}
	if g.Amount <= 0 {
		return invalid("enter an amount above zero")
	}
	if g.Amount > maxAmount || g.Monthly > maxAmount {
		return invalid("that amount is too large")
	}
	if g.Monthly < 0 {
		return invalid("enter an amount of zero or more a month")
	}
	if g.AddDay != nil && (*g.AddDay < 1 || *g.AddDay > 31) {
		return invalid("choose a day from 1 to 31")
	}
	switch g.Follows {
	case Worth:
		g.AccountID, g.AddDay, g.Monthly, g.Spends = nil, nil, 0, false
	case SetAside:
		g.AccountID = nil
	case Account:
		g.AddDay = nil
		if g.AccountID == nil {
			return invalid("choose an account")
		}
		accounts, err := s.wallet.Accounts(ctx, userID)
		if err != nil {
			return err
		}
		if !slices.ContainsFunc(accounts, func(a wallet.Account) bool { return a.ID == *g.AccountID }) {
			return invalid("no such account")
		}
	default:
		return invalid("choose what the goal follows")
	}
	return nil
}

// adds: the goal's money is put aside by itself.
func (g Goal) adds() bool {
	return g.Follows == SetAside && g.AddDay != nil && g.Monthly > 0 && g.DoneAt == nil
}

// nextAdd is the first add day after the day.
func nextAdd(addDay int, after time.Time) string {
	for n := 0; ; n++ {
		first := time.Date(after.Year(), after.Month(), 1, 0, 0, 0, 0, after.Location())
		month := wallet.MonthsFrom(first, n)
		last := month.AddDate(0, 1, -1).Day()
		if day := month.AddDate(0, 0, min(addDay, last)-1); db.Day(day) > db.Day(after) {
			return db.Day(day)
		}
	}
}

// Create adds a goal. One whose money is put aside by itself starts on the
// next such day after today.
func (s *Store) Create(ctx context.Context, userID int64, g Goal) (Goal, error) {
	if err := s.check(ctx, userID, &g); err != nil {
		return g, err
	}
	g.DoneAt, g.NextAdd = nil, nil
	if g.adds() {
		next := nextAdd(*g.AddDay, time.Now().In(jst))
		g.NextAdd = &next
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return g, err
	}
	defer tx.Rollback()
	var n int
	if err := tx.QueryRowContext(ctx, `SELECT count(*) FROM goals WHERE user_id = $1`, userID).Scan(&n); err != nil {
		return g, err
	}
	if n >= maxGoals {
		return g, invalid("you can keep up to 50 goals")
	}
	if err := tx.QueryRowContext(ctx, `
		INSERT INTO goals (user_id, name, icon, amount, follows, account_id, monthly, add_day, next_add, spends)
		VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10) RETURNING id`,
		userID, g.Name, g.Icon, g.Amount, g.Follows, g.AccountID, g.Monthly, g.AddDay, g.NextAdd, g.Spends).Scan(&g.ID); err != nil {
		return g, err
	}
	if err := tx.Commit(); err != nil {
		return g, err
	}
	return s.goal(ctx, userID, g.ID)
}

// Update changes a goal; done says whether it has been met. What was put
// aside for it stays, even while it follows something else.
func (s *Store) Update(ctx context.Context, userID int64, g Goal, done bool) (Goal, error) {
	if err := s.check(ctx, userID, &g); err != nil {
		return g, err
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return g, err
	}
	defer tx.Rollback()
	var was Goal
	err = tx.QueryRowContext(ctx, `SELECT add_day, next_add, done_at FROM goals WHERE user_id = $1 AND id = $2`, userID, g.ID).
		Scan(&was.AddDay, &was.NextAdd, &was.DoneAt)
	if errors.Is(err, sql.ErrNoRows) {
		return g, db.ErrNotFound
	}
	if err != nil {
		return g, err
	}
	g.DoneAt, g.NextAdd = nil, nil
	if done {
		if g.DoneAt = was.DoneAt; g.DoneAt == nil {
			now := db.Now()
			g.DoneAt = &now
		}
	}
	if g.adds() {
		g.NextAdd = was.NextAdd
		if was.NextAdd == nil || was.AddDay == nil || *was.AddDay != *g.AddDay {
			next := nextAdd(*g.AddDay, time.Now().In(jst))
			g.NextAdd = &next
		}
	}
	if _, err := tx.ExecContext(ctx, `
		UPDATE goals SET name = $3, icon = $4, amount = $5, follows = $6, account_id = $7, monthly = $8,
			add_day = $9, next_add = $10, spends = $11, done_at = $12
		WHERE user_id = $1 AND id = $2`,
		userID, g.ID, g.Name, g.Icon, g.Amount, g.Follows, g.AccountID, g.Monthly, g.AddDay, g.NextAdd, g.Spends, g.DoneAt); err != nil {
		return g, err
	}
	if err := tx.Commit(); err != nil {
		return g, err
	}
	return s.goal(ctx, userID, g.ID)
}

func (s *Store) Delete(ctx context.Context, userID, id int64) error {
	return changed(s.db.ExecContext(ctx, `DELETE FROM goals WHERE user_id = $1 AND id = $2`, userID, id))
}

func changed(res sql.Result, err error) error {
	if err != nil {
		return err
	}
	if n, err := res.RowsAffected(); err != nil {
		return err
	} else if n == 0 {
		return db.ErrNotFound
	}
	return nil
}

// setAside is what's been put aside for a goal.
func setAside(ctx context.Context, tx *sql.Tx, id int64) (sum int64, n int, err error) {
	err = tx.QueryRowContext(ctx, `SELECT COALESCE(sum(amount), 0), count(*) FROM goal_deposits WHERE goal_id = $1`, id).Scan(&sum, &n)
	return sum, n, err
}

// AddTo puts money aside for a goal, or below zero takes some back out.
func (s *Store) AddTo(ctx context.Context, userID, id, amount int64, at time.Time) (Goal, error) {
	switch {
	case amount == 0:
		return Goal{}, invalid("enter an amount above zero")
	case amount > maxAmount || amount < -maxAmount:
		return Goal{}, invalid("that amount is too large")
	case at.After(time.Now().Add(time.Minute)):
		return Goal{}, invalid("that time hasn't come yet")
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return Goal{}, err
	}
	defer tx.Rollback()
	var follows string
	err = tx.QueryRowContext(ctx, `SELECT follows FROM goals WHERE user_id = $1 AND id = $2`, userID, id).Scan(&follows)
	if errors.Is(err, sql.ErrNoRows) {
		return Goal{}, db.ErrNotFound
	}
	if err != nil {
		return Goal{}, err
	}
	if follows != SetAside {
		return Goal{}, invalid("this goal follows your accounts, so nothing is added to it by hand")
	}
	saved, n, err := setAside(ctx, tx, id)
	if err != nil {
		return Goal{}, err
	}
	if saved+amount < 0 {
		return Goal{}, invalid("that's more than you've set aside")
	}
	if n >= maxDeposits {
		return Goal{}, invalid("this goal has too many entries")
	}
	if _, err := tx.ExecContext(ctx, `INSERT INTO goal_deposits (goal_id, amount, at) VALUES ($1, $2, $3)`, id, amount, at.UTC()); err != nil {
		return Goal{}, err
	}
	if err := tx.Commit(); err != nil {
		return Goal{}, err
	}
	return s.goal(ctx, userID, id)
}

// DeleteDeposit removes one, unless what was taken out since needs it.
func (s *Store) DeleteDeposit(ctx context.Context, userID, id, deposit int64) error {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	if err := changed(tx.ExecContext(ctx, `
		DELETE FROM goal_deposits WHERE id = $3 AND goal_id IN (SELECT id FROM goals WHERE user_id = $1 AND id = $2)`,
		userID, id, deposit)); err != nil {
		return err
	}
	if sum, _, err := setAside(ctx, tx, id); err != nil {
		return err
	} else if sum < 0 {
		return invalid("some of it was taken out since: delete that first")
	}
	return tx.Commit()
}

// AddMonthly puts aside what's due by itself, for everyone: each goal's
// monthly amount on its day, up to what it needs. Run every hour; a day the
// server was off for is caught up.
func (s *Store) AddMonthly(ctx context.Context, now time.Time) error {
	today := db.Day(now.In(jst))
	rows, err := s.db.QueryContext(ctx, `SELECT id FROM goals WHERE next_add <= $1`, today)
	if err != nil {
		return err
	}
	defer rows.Close()
	var due []int64
	for rows.Next() {
		var id int64
		if err := rows.Scan(&id); err != nil {
			return err
		}
		due = append(due, id)
	}
	if err := rows.Err(); err != nil {
		return err
	}
	rows.Close()
	for _, id := range due {
		if err := s.addMonthly(ctx, id, today); err != nil {
			return err
		}
	}
	return nil
}

func (s *Store) addMonthly(ctx context.Context, id int64, today string) error {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	// Read again: the user may have changed it meanwhile.
	var amount, monthly int64
	var addDay int
	var next string
	err = tx.QueryRowContext(ctx, `
		SELECT amount, monthly, add_day, next_add FROM goals
		WHERE id = $1 AND next_add <= $2 AND add_day IS NOT NULL`, id, today).Scan(&amount, &monthly, &addDay, &next)
	if errors.Is(err, sql.ErrNoRows) {
		return nil
	}
	if err != nil {
		return err
	}
	saved, n, err := setAside(ctx, tx, id)
	if err != nil {
		return err
	}
	for next <= today {
		day, err := time.ParseInLocation(time.DateOnly, next, jst)
		if err != nil {
			return err
		}
		if add := min(monthly, amount-saved); add > 0 && n < maxDeposits {
			// Midday, so it's the same date in most of the world.
			if _, err := tx.ExecContext(ctx, `INSERT INTO goal_deposits (goal_id, amount, at) VALUES ($1, $2, $3)`,
				id, add, day.Add(12*time.Hour).UTC()); err != nil {
				return err
			}
			saved += add
			n++
		}
		next = nextAdd(addDay, day)
	}
	if _, err := tx.ExecContext(ctx, `UPDATE goals SET next_add = $2 WHERE id = $1`, id, next); err != nil {
		return err
	}
	return tx.Commit()
}
