package wallet

import (
	"context"
	"net/http"
	"slices"
	"time"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/httpx"
)

const (
	// worthDays is how many days back Worth gives day by day.
	worthDays = 30
	// maxWorthMonths bounds the months it gives: 50 years.
	maxWorthMonths = 600
)

// Worth is what the user's accounts are worth together over time, oldest
// first. The last point of each list is now: the accounts' balances added
// up. Archived accounts aren't in it, as they aren't in the app's total.
type Worth struct {
	// Days are the last 30 days.
	Days []WorthPoint `json:"days"`
	// Months are this day of every month, from the day of the first record.
	Months []WorthPoint `json:"months"`
}

type WorthPoint struct {
	Day   string `json:"day"` // YYYY-MM-DD
	Value int64  `json:"value"`
}

// MonthsFrom is the day n months after day, or before it below zero: the
// month's last when it has no such day.
func MonthsFrom(day time.Time, n int) time.Time {
	first := time.Date(day.Year(), day.Month()+time.Month(n), 1, 0, 0, 0, 0, day.Location())
	last := first.AddDate(0, 1, -1).Day()
	return first.AddDate(0, 0, min(day.Day(), last)-1)
}

// Worth is the user's worth on days in zone, worked out from their records:
// a starting balance was there from the first one.
func (s *Store) Worth(ctx context.Context, userID int64, now time.Time, zone *time.Location) (Worth, error) {
	out := Worth{}
	accounts, err := s.Accounts(ctx, userID)
	if err != nil {
		return out, err
	}
	var total, base int64
	counted := map[int64]bool{} // the accounts whose records are added up
	invested := false
	for _, a := range accounts {
		if a.Archived {
			continue
		}
		total += a.Balance
		if a.Kind == kindInvestment {
			invested = true
		} else {
			counted[a.ID] = true
			base += a.InitialBalance
		}
	}

	// What each record did to the total, oldest first.
	type step struct {
		at    time.Time
		delta int64
	}
	var steps []step
	first := now
	rows, err := s.db.QueryContext(ctx, `
		SELECT kind, amount, account_id, COALESCE(to_account_id, 0), occurred_at FROM transactions
		WHERE user_id = $1 AND status = 'confirmed' ORDER BY occurred_at`, userID)
	if err != nil {
		return out, err
	}
	defer rows.Close()
	for rows.Next() {
		var kind string
		var amount, from, to, delta int64
		var at time.Time
		if err := rows.Scan(&kind, &amount, &from, &to, &at); err != nil {
			return out, err
		}
		if at.Before(first) {
			first = at
		}
		if counted[from] {
			if kind == "income" {
				delta += amount
			} else {
				delta -= amount
			}
		}
		if kind == "transfer" && counted[to] {
			delta += amount
		}
		if delta != 0 {
			steps = append(steps, step{at, delta})
		}
	}
	if err := rows.Err(); err != nil {
		return out, err
	}
	rows.Close()

	var held []*portfolio
	if invested {
		all, err := s.portfolios(ctx, userID)
		if err != nil {
			return out, err
		}
		for _, a := range accounts {
			if p := all[a.ID]; p != nil && !a.Archived {
				held = append(held, p)
			}
		}
	}

	midnight := func(t time.Time) time.Time {
		t = t.In(zone)
		return time.Date(t.Year(), t.Month(), t.Day(), 0, 0, 0, 0, zone)
	}
	today, start := midnight(now), midnight(first)
	// points are the worth at the end of each day, given oldest first.
	points := func(days []time.Time) []WorthPoint {
		list := make([]WorthPoint, 0, len(days)+1)
		value, n := base, 0
		for _, day := range days {
			end := day.AddDate(0, 0, 1)
			for n < len(steps) && steps[n].at.Before(end) {
				value += steps[n].delta
				n++
			}
			p := WorthPoint{db.Day(day), value}
			for _, h := range held {
				v, _, _ := h.worth(end, p.Day)
				p.Value += v
			}
			list = append(list, p)
		}
		return append(list, WorthPoint{db.Day(today), total})
	}

	var days []time.Time
	for n := worthDays; n > 0; n-- {
		if day := today.AddDate(0, 0, -n); !day.Before(start) {
			days = append(days, day)
		}
	}
	out.Days = points(days)

	var months []time.Time
	for n := 1; n <= maxWorthMonths; n++ {
		day := MonthsFrom(today, -n)
		if !day.After(start) {
			break
		}
		months = append(months, day)
	}
	if start.Before(today) && len(months) < maxWorthMonths {
		months = append(months, start)
	}
	slices.Reverse(months)
	out.Months = points(months)
	return out, nil
}

func (h *Handler) worth(w http.ResponseWriter, r *http.Request) error {
	zone, err := httpx.Zone(r)
	if err != nil {
		return err
	}
	out, err := h.store.Worth(r.Context(), userID(r), time.Now(), zone)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, out)
	return nil
}
