package moments

import (
	"cmp"
	"context"
	"net/http"
	"slices"
	"time"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/goals"
	"github.com/rudnam/wallet-app/internal/httpx"
	"github.com/rudnam/wallet-app/internal/wallet"
)

const (
	// lookBackDays is how long into a month the last one is looked back on.
	lookBackDays = 10
	// usualMonths is how many months before it say what's usual.
	usualMonths = 3
	// changes is how many categories that changed are told.
	changes = 2
)

// MonthEnd is the month that just ended.
type MonthEnd struct {
	Month  string `json:"month"` // YYYY-MM
	Income int64  `json:"income"`
	Spent  int64  `json:"spent"`
	// SetAside went to goals that month.
	SetAside int64 `json:"set_aside"`
	// LeftOver is what came in and was neither spent nor set aside; 0 when
	// more went out than came in.
	LeftOver int64 `json:"left_over"`
	// Changed are the main categories furthest from what's usual.
	Changed []Changed `json:"changed"`
	// GoalID is the goal to offer it to: the next to be ready.
	GoalID *int64 `json:"goal_id"`
}

type Changed struct {
	CategoryID int64 `json:"category_id"`
	Spent      int64 `json:"spent"`
	Usual      int64 `json:"usual"`
}

// MonthEnd is the last month if it's still to look back on, else nil.
func (s *Service) MonthEnd(ctx context.Context, userID int64, now time.Time, zone *time.Location) (*MonthEnd, error) {
	now = now.In(zone)
	if now.Day() > lookBackDays {
		return nil, nil
	}
	_, closed, err := s.answered(ctx, userID)
	if err != nil {
		return nil, err
	}
	to := time.Date(now.Year(), now.Month(), 1, 0, 0, 0, 0, zone)
	from := to.AddDate(0, -1, 0)
	out := &MonthEnd{Month: from.Format("2006-01"), Changed: []Changed{}}
	if closed != nil && *closed >= out.Month {
		return nil, nil
	}
	worth, err := s.wallet.Worth(ctx, userID, now, zone)
	if err != nil {
		return nil, err
	}
	// The first record: a month begun halfway says little.
	first := worth.Months[0].Day
	if first > db.Day(from.AddDate(0, 0, 14)) {
		return nil, nil
	}
	m, err := s.month(ctx, userID, from, first, zone)
	if err != nil {
		return nil, err
	}
	if m.Income == 0 && m.Spent == 0 {
		return nil, nil
	}
	*out = *m
	// A few yen either way isn't a change.
	out.Changed = slices.DeleteFunc(out.Changed, func(c Changed) bool {
		d := abs(c.Spent - c.Usual)
		return d*10 <= c.Usual || d*50 <= out.Spent
	})
	slices.SortStableFunc(out.Changed, func(a, b Changed) int { return cmp.Compare(abs(b.Spent-b.Usual), abs(a.Spent-a.Usual)) })
	out.Changed = out.Changed[:min(len(out.Changed), changes)]

	plan, err := s.goals.Plan(ctx, userID, now, zone)
	if err != nil {
		return nil, err
	}
	for _, g := range plan.Goals {
		if g.Follows == goals.SetAside && g.DoneAt == nil && g.Saved < g.Amount {
			id := g.ID
			out.GoalID = &id
			break
		}
	}
	return out, nil
}

// Month is how the month that begins at from went, the one still going so
// far: Changed has every main category with something in it, and what's
// usual for it, the most spent first. There's no GoalID.
func (s *Service) Month(ctx context.Context, userID int64, from, now time.Time, zone *time.Location) (*MonthEnd, error) {
	worth, err := s.wallet.Worth(ctx, userID, now, zone)
	if err != nil {
		return nil, err
	}
	m, err := s.month(ctx, userID, from, worth.Months[0].Day, zone)
	if err != nil {
		return nil, err
	}
	slices.SortStableFunc(m.Changed, func(a, b Changed) int { return cmp.Compare(b.Spent, a.Spent) })
	return m, nil
}

// month is Month, given the day of the user's first record. Without a whole
// month before it, nothing says what's usual, and Changed is empty.
func (s *Service) month(ctx context.Context, userID int64, from time.Time, first string, zone *time.Location) (*MonthEnd, error) {
	to := from.AddDate(0, 1, 0)
	out := &MonthEnd{Month: from.Format("2006-01"), Changed: []Changed{}}
	st, err := s.wallet.Stats(ctx, userID, from, to, zone.String(), 0)
	if err != nil {
		return nil, err
	}
	out.Income, out.Spent = st.Income, st.Spent
	if _, out.SetAside, err = s.goals.Between(ctx, userID, from, to); err != nil {
		return nil, err
	}
	out.LeftOver = max(out.Income-out.Spent-out.SetAside, 0)

	start, months := from.AddDate(0, -usualMonths, 0), int64(usualMonths)
	for months > 0 && db.Day(start) < first { // whole months only
		start, months = start.AddDate(0, 1, 0), months-1
	}
	if months == 0 {
		return out, nil
	}
	cats, err := s.wallet.Categories(ctx, userID)
	if err != nil {
		return nil, err
	}
	main := map[int64]int64{}
	for _, c := range cats {
		main[c.ID] = c.ID
		if c.ParentID != nil {
			main[c.ID] = *c.ParentID
		}
	}
	byMain := func(st wallet.Stats) map[int64]int64 {
		sums := map[int64]int64{}
		for _, c := range st.Categories {
			if c.Kind == "expense" && c.CategoryID != nil {
				sums[main[*c.CategoryID]] += c.Amount
			}
		}
		return sums
	}
	past, err := s.wallet.Stats(ctx, userID, start, from, zone.String(), 0)
	if err != nil {
		return nil, err
	}
	this, before := byMain(st), byMain(past)
	for _, c := range cats {
		if c.ParentID == nil && (this[c.ID] != 0 || before[c.ID] != 0) {
			out.Changed = append(out.Changed, Changed{CategoryID: c.ID, Spent: this[c.ID], Usual: before[c.ID] / months})
		}
	}
	return out, nil
}

func abs(n int64) int64 { return max(n, -n) }

func (s *Service) getMonthEnd(w http.ResponseWriter, r *http.Request) error {
	zone, err := httpx.Zone(r)
	if err != nil {
		return err
	}
	m, err := s.MonthEnd(r.Context(), userID(r), time.Now(), zone)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, map[string]*MonthEnd{"month_end": m})
	return nil
}

// CloseMonth is the user's answer to MonthEnd: part of what's left goes to a
// goal, or, with nil, stays where it is. One answered already (a second
// tap, another device) adds nothing twice.
func (s *Service) CloseMonth(ctx context.Context, userID int64, month string, part *goals.Part, now time.Time, zone *time.Location) error {
	m, err := s.MonthEnd(ctx, userID, now, zone)
	if err != nil || m == nil || m.Month != month {
		return err
	}
	if part != nil && part.Amount > m.LeftOver {
		return httpx.Errorf(http.StatusBadRequest, "that's more than was left over")
	}
	return s.goals.CloseMonth(ctx, userID, month, part, now)
}

// postMonthEnd is CloseMonth: {"month", "goal": {"id", "amount"}}.
func (s *Service) postMonthEnd(w http.ResponseWriter, r *http.Request) error {
	zone, err := httpx.Zone(r)
	if err != nil {
		return err
	}
	var in struct {
		Month string      `json:"month"`
		Goal  *goals.Part `json:"goal"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	if err := s.CloseMonth(r.Context(), userID(r), in.Month, in.Goal, time.Now(), zone); err != nil {
		return forUser(err)
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}
