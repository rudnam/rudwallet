package goals

import (
	"context"
	"database/sql"
	"errors"
	"slices"
	"time"

	"github.com/rudnam/wallet-app/internal/db"
)

// Part is what one goal gets of the user's pay (internal/moments).
type Part struct {
	GoalID int64 `json:"id"`
	Amount int64 `json:"amount"`
}

// Between is what was put aside from from on, before to, and for which goal.
func (s *Store) Between(ctx context.Context, userID int64, from, to time.Time) (map[int64]int64, int64, error) {
	rows, err := s.db.QueryContext(ctx, `
		SELECT d.goal_id, sum(d.amount) FROM goal_deposits d JOIN goals g ON g.id = d.goal_id
		WHERE g.user_id = $1 AND g.follows = 'set_aside' AND d.at >= $2 AND d.at < $3 GROUP BY 1`, userID, from.UTC(), to.UTC())
	if err != nil {
		return nil, 0, err
	}
	defer rows.Close()
	out, total := map[int64]int64{}, int64(0)
	for rows.Next() {
		var id, sum int64
		if err := rows.Scan(&id, &sum); err != nil {
			return nil, 0, err
		}
		out[id] = sum
		total += sum
	}
	return out, total, rows.Err()
}

// Share puts part of a pay aside for goals: each part is what its goal gets
// between from and until in all, so what was put aside since from already
// counts. An amount is what the goal gets from the next pay too. A goal
// whose money is put aside by itself has had it until then. pay names the
// pay shared out.
func (s *Store) Share(ctx context.Context, userID int64, parts []Part, pay int64, from, until, now time.Time) error {
	put, _, err := s.Between(ctx, userID, from, now.Add(time.Minute))
	if err != nil {
		return err
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	var seen []int64
	for _, p := range parts {
		if slices.Contains(seen, p.GoalID) {
			return invalid("a goal is there twice")
		}
		seen = append(seen, p.GoalID)
		if p.Amount < 0 || p.Amount > maxAmount {
			return invalid("enter an amount of zero or more")
		}
		var amount, monthly int64
		var addDay *int
		err := tx.QueryRowContext(ctx, `
			SELECT amount, monthly, add_day FROM goals
			WHERE user_id = $1 AND id = $2 AND follows = 'set_aside' AND done_at IS NULL`, userID, p.GoalID).Scan(&amount, &monthly, &addDay)
		if errors.Is(err, sql.ErrNoRows) {
			return db.ErrNotFound
		}
		if err != nil {
			return err
		}
		saved, n, err := setAside(ctx, tx, p.GoalID)
		if err != nil {
			return err
		}
		add := p.Amount - put[p.GoalID]
		if saved+add > amount {
			add = max(amount-saved, 0) // no more than it needs
		}
		if saved+add < 0 {
			return invalid("that's more than you've set aside")
		}
		if n >= maxDeposits {
			return invalid("this goal has too many entries")
		}
		if add != 0 {
			if _, err := tx.ExecContext(ctx, `INSERT INTO goal_deposits (goal_id, amount, at) VALUES ($1, $2, $3)`, p.GoalID, add, now.UTC()); err != nil {
				return err
			}
		}
		// Nothing this time isn't nothing from now on, nor is a last, smaller part.
		if p.Amount > 0 && saved+add < amount {
			monthly = p.Amount
		}
		var next *string
		if addDay != nil && monthly > 0 {
			day := nextAdd(*addDay, until.AddDate(0, 0, -1))
			next = &day
		}
		if _, err := tx.ExecContext(ctx, `UPDATE goals SET monthly = $2, next_add = $3 WHERE id = $1`, p.GoalID, monthly, next); err != nil {
			return err
		}
	}
	if _, err := tx.ExecContext(ctx, `UPDATE user_settings SET payday_shared = $2 WHERE user_id = $1`, userID, pay); err != nil {
		return err
	}
	return tx.Commit()
}

// CloseMonth puts what a month left over towards a goal (nothing with a
// zero amount), and remembers the month (YYYY-MM) was looked back on.
func (s *Store) CloseMonth(ctx context.Context, userID int64, month string, part *Part, now time.Time) error {
	if part != nil && part.Amount != 0 {
		if part.Amount < 0 {
			return invalid("enter an amount above zero")
		}
		if _, err := s.AddTo(ctx, userID, part.GoalID, part.Amount, now); err != nil {
			return err
		}
	}
	_, err := s.db.ExecContext(ctx, `UPDATE user_settings SET month_closed = $2 WHERE user_id = $1`, userID, month)
	return err
}
