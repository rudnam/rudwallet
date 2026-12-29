package goals

import (
	"context"
	"math"
	"slices"
	"time"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/wallet"
)

const (
	// keptMonths is how many whole months the usual saving is worked out from.
	keptMonths = 6
	// maxAhead is how far ahead the plan looks, in months.
	maxAhead = 60 * 12
	// maxGrowth is 20% a year, in hundredths of a percent.
	maxGrowth = 2000
	// maxAheadPoints is about how many points the years ahead have.
	maxAheadPoints = 120
)

// Settings are what the years ahead are worked out from.
type Settings struct {
	// Monthly is what's saved each month in all, or null: Usual.
	Monthly *int64 `json:"monthly"`
	// Usual is what the last whole months kept on average, income less
	// spending, rounded down; 0 while there are none.
	Usual int64 `json:"usual"`
	// Growth is what the money grows a year, in hundredths of a percent.
	Growth int `json:"growth"`
	// BirthYear gives the user's age; null: not given.
	BirthYear *int `json:"birth_year"`
}

// Plan is the user's goals and what they'll have in the years ahead, saving
// each month what Settings says.
type Plan struct {
	Settings Settings `json:"settings"`
	// Goals are the next to be ready first, then those that won't be, then
	// the done ones, the latest first.
	Goals []Goal `json:"goals"`
	// Past is what the user had, a point a month; the last is now.
	Past []wallet.WorthPoint `json:"past"`
	// Ahead is what they'll have at the end of each month from now on, up to
	// just after the last goal.
	Ahead []MonthPoint `json:"ahead"`
}

type MonthPoint struct {
	Month string `json:"month"` // YYYY-MM
	Value int64  `json:"value"`
}

func month(t time.Time) string { return t.Format("2006-01") }

func (s *Store) settings(ctx context.Context, userID int64, first string, now time.Time, zone *time.Location) (Settings, error) {
	var out Settings
	if _, err := s.wallet.Settings(ctx, userID); err != nil { // makes the row for a new user
		return out, err
	}
	if err := s.db.QueryRowContext(ctx, `SELECT plan_monthly, plan_growth, birth_year FROM user_settings WHERE user_id = $1`, userID).
		Scan(&out.Monthly, &out.Growth, &out.BirthYear); err != nil {
		return out, err
	}
	// Whole months only: the first one began partway through.
	to := time.Date(now.Year(), now.Month(), 1, 0, 0, 0, 0, zone)
	from := to.AddDate(0, -keptMonths, 0)
	for from.Before(to) && db.Day(from) < first {
		from = from.AddDate(0, 1, 0)
	}
	if !from.Before(to) {
		return out, nil
	}
	st, err := s.wallet.Stats(ctx, userID, from, to, zone.String(), 0)
	if err != nil {
		return out, err
	}
	months := int64(to.Year()-from.Year())*12 + int64(to.Month()-from.Month())
	out.Usual = roundDown(max((st.Income-st.Spent)/months, 0))
	return out, nil
}

// roundDown keeps an amount's first three digits: 128,734 is about 128,000.
func roundDown(v int64) int64 {
	unit := int64(1)
	for v/unit >= 1000 {
		unit *= 10
	}
	return v / unit * unit
}

// SetSettings keeps the plan's settings; Usual is not one of them.
func (s *Store) SetSettings(ctx context.Context, userID int64, in Settings) error {
	if in.Monthly != nil && (*in.Monthly < 0 || *in.Monthly > maxAmount) {
		return invalid("enter an amount of zero or more a month")
	}
	if in.Growth < 0 || in.Growth > maxGrowth {
		return invalid("growth must be from 0% to 20% a year")
	}
	if in.BirthYear != nil && (*in.BirthYear < 1900 || *in.BirthYear > time.Now().Year()) {
		return invalid("enter the year you were born, like 1995")
	}
	if _, err := s.wallet.Settings(ctx, userID); err != nil { // makes the row for a new user
		return err
	}
	_, err := s.db.ExecContext(ctx, `UPDATE user_settings SET plan_monthly = $2, plan_growth = $3, birth_year = $4 WHERE user_id = $1`,
		userID, in.Monthly, in.Growth, in.BirthYear)
	return err
}

// Plan works out the user's goals and the years ahead.
func (s *Store) Plan(ctx context.Context, userID int64, now time.Time, zone *time.Location) (Plan, error) {
	now = now.In(zone)
	out := Plan{Past: []wallet.WorthPoint{}, Ahead: []MonthPoint{}}
	worth, err := s.wallet.Worth(ctx, userID, now, zone)
	if err != nil {
		return out, err
	}
	out.Past = worth.Months[max(len(worth.Months)-13, 0):]
	total := worth.Months[len(worth.Months)-1].Value
	accounts, err := s.wallet.Accounts(ctx, userID)
	if err != nil {
		return out, err
	}
	if out.Settings, err = s.settings(ctx, userID, worth.Months[0].Day, now, zone); err != nil {
		return out, err
	}
	if out.Goals, err = s.list(ctx, userID, total, accounts); err != nil {
		return out, err
	}
	out.Ahead = ahead(out.Goals, out.Settings, total, now)
	slices.SortStableFunc(out.Goals, func(a, b Goal) int {
		rank := func(g Goal) int {
			switch {
			case g.DoneAt != nil:
				return 3
			case g.Saved >= g.Amount:
				return 0
			case g.Ready != nil:
				return 1
			}
			return 2
		}
		if d := rank(a) - rank(b); d != 0 {
			return d
		}
		switch rank(a) {
		case 1:
			if *a.Ready != *b.Ready {
				if *a.Ready < *b.Ready {
					return -1
				}
				return 1
			}
		case 3:
			return b.DoneAt.Compare(*a.DoneAt)
		}
		return 0
	})
	return out, nil
}

// readyIn is how many months from now a goal the user saves up for will
// have it all; -1 for never. Money put aside by itself may still come this
// month.
func (g Goal) readyIn(now time.Time) int {
	left := g.Amount - g.Saved
	if left <= 0 {
		return 0
	}
	if g.Monthly == 0 {
		return -1
	}
	n := int((left + g.Monthly - 1) / g.Monthly)
	if g.NextAdd != nil && (*g.NextAdd)[:7] == month(now) {
		n--
	}
	if n > maxAhead {
		return -1
	}
	return n
}

// ahead works out what the user will have each month from now on, and when
// each goal is ready.
func ahead(goals []Goal, st Settings, total int64, now time.Time) []MonthPoint {
	monthly := st.Usual
	if st.Monthly != nil {
		monthly = *st.Monthly
	}
	growth := math.Pow(1+float64(st.Growth)/10_000, 1.0/12)
	first := time.Date(now.Year(), now.Month(), 1, 0, 0, 0, 0, time.UTC)
	ready := make([]int, len(goals)) // months from now; -1 for never
	open := func(i int) bool { return goals[i].DoneAt == nil && goals[i].Saved < goals[i].Amount }
	for i, g := range goals {
		ready[i] = -1
		if open(i) && g.Follows != Worth {
			ready[i] = g.readyIn(now)
		}
	}

	value := float64(total)
	values := make([]int64, 0, maxAhead+1) // before that month's goals are spent
	for n := 0; n <= maxAhead; n++ {
		if n > 0 {
			// Money owed doesn't shrink by itself.
			if value > 0 {
				value *= growth
			}
			value += float64(monthly)
		}
		value = min(value, 1e15) // far from overflowing
		values = append(values, int64(math.Round(value)))
		for i, g := range goals {
			switch {
			case !open(i):
			case g.Follows == Worth && ready[i] < 0 && value >= float64(g.Amount):
				ready[i] = n
			case g.Spends && ready[i] == n:
				value -= float64(g.Amount)
			}
		}
	}

	last, marks := 0, map[int]bool{}
	for i := range goals {
		if ready[i] < 0 || !open(i) {
			continue
		}
		at := month(first.AddDate(0, ready[i], 0))
		then := values[ready[i]]
		goals[i].Ready, goals[i].WorthThen = &at, &then
		last = max(last, ready[i])
		marks[ready[i]] = true
	}
	if last == 0 {
		last = 10 * 12
	}
	last = min(last+max(last/12, 2), maxAhead)
	step := last/maxAheadPoints + 1
	out := []MonthPoint{}
	for n := 0; n <= last; n++ {
		// The first two years month by month, and each goal's month.
		if n <= 24 || n%step == 0 || n == last || marks[n] {
			out = append(out, MonthPoint{month(first.AddDate(0, n, 0)), values[n]})
		}
	}
	return out
}
