package moments

import (
	"context"
	"net/http"
	"slices"
	"time"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/goals"
	"github.com/rudnam/wallet-app/internal/httpx"
	"github.com/rudnam/wallet-app/internal/recurring"
	"github.com/rudnam/wallet-app/internal/wallet"
)

// askDays is how long after payday the app still asks.
const askDays = 7

// Payday is the user's last pay and what's left of it to spend until the
// next.
type Payday struct {
	TransactionID int64  `json:"transaction_id"`
	Payee         string `json:"payee"`
	Amount        int64  `json:"amount"`
	// Date is when it came, and Until the next payday.
	Date  recurring.Date `json:"date"`
	Until recurring.Date `json:"until"`
	// Shared: the user shared this pay out. Ask: they haven't, it's recent,
	// and they have a goal to put money aside for.
	Shared bool `json:"shared"`
	Ask    bool `json:"ask"`
	// Follow: they share their pay out, so Home follows Left.
	Follow bool  `json:"follow"`
	Bills  Bills `json:"bills"`
	// Goals are those money is put aside for, the next to be ready first.
	Goals []Share `json:"goals"`
	// Left is what came in since payday less what was spent, the bills
	// still to come and what goes to the goals.
	Left int64 `json:"left"`
	// Moved is what went to savings accounts since payday. That much of what's
	// set aside is off Left already, whichever goal it's for.
	Moved int64 `json:"moved"`
}

// Bills are the payments still to come before the next payday.
type Bills struct {
	Count int   `json:"count"`
	Total int64 `json:"total"`
}

// Share is a goal's part of the pay.
type Share struct {
	GoalID int64 `json:"id"`
	// Amount is what it gets from this pay: what the user chose, or before
	// that, what it usually gets.
	Amount int64 `json:"amount"`
	// Put is how much of that is put aside already.
	Put int64 `json:"put"`
	// Needs is the most it can get: what's missing, with Put.
	Needs int64 `json:"needs"`
}

// Payday works it out as of now; nil without a pay to go by.
func (s *Service) Payday(ctx context.Context, userID int64, now time.Time, zone *time.Location) (*Payday, error) {
	shared, _, err := s.answered(ctx, userID)
	if err != nil {
		return nil, err
	}
	pay, err := s.recurring.LastPay(ctx, userID, now, zone)
	if err != nil || pay == nil {
		return nil, err
	}
	out := &Payday{TransactionID: pay.TransactionID, Payee: pay.Payee, Amount: pay.Amount, Date: pay.Day, Until: pay.Until,
		Shared: shared != nil && *shared == pay.TransactionID, Follow: shared != nil, Goals: []Share{}}
	from := midnight(pay.Day.Time, zone)

	accounts, err := s.wallet.Accounts(ctx, userID)
	if err != nil {
		return nil, err
	}
	kinds := map[int64]string{}
	for _, a := range accounts {
		kinds[a.ID] = a.Kind
	}
	invests := func(to *int64) bool { return to != nil && kinds[*to] == "investment" }

	plan, err := s.goals.Plan(ctx, userID, now, zone)
	if err != nil {
		return nil, err
	}
	put, _, err := s.goals.Between(ctx, userID, from, now.Add(time.Minute))
	if err != nil {
		return nil, err
	}
	var aside int64
	for _, g := range plan.Goals {
		if g.Follows != goals.SetAside || g.DoneAt != nil {
			continue
		}
		p := Share{GoalID: g.ID, Put: put[g.ID]}
		p.Needs = max(g.Amount-g.Saved+p.Put, 0)
		if p.Needs == 0 {
			continue
		}
		p.Amount = p.Put
		if !out.Shared {
			p.Amount = max(p.Put, min(g.Monthly, p.Needs))
		}
		aside += p.Amount
		out.Goals = append(out.Goals, p)
	}

	up, err := s.recurring.UpcomingAt(ctx, userID, now, zone)
	if err != nil {
		return nil, err
	}
	for _, it := range up.Upcoming {
		// What's put into a fund every month is a bill here. Paying a card
		// isn't: what it paid for was spent already.
		if it.Status == "paid" || !it.DueDate.Before(pay.Until.Time) || it.Kind != "expense" && (it.Kind != "transfer" || !invests(it.ToAccountID)) {
			continue
		}
		out.Bills.Count++
		out.Bills.Total += it.Amount
	}

	records, err := s.wallet.List(ctx, userID, wallet.Filter{From: from})
	if err != nil {
		return nil, err
	}
	var saved int64
	out.Left = -out.Bills.Total
	for _, t := range records {
		if t.DuplicateOfID != nil {
			continue
		}
		switch t.Kind {
		case "income":
			out.Left += t.Amount
		case "expense":
			out.Left -= t.Amount
		case "transfer":
			to, from := kinds[*t.ToAccountID], kinds[t.AccountID]
			switch {
			case to == "investment" && from != "investment":
				out.Left -= t.Amount
			case from == "investment" && to != "investment":
				out.Left += t.Amount
			case to == "savings" && from != "savings":
				saved += t.Amount
			case from == "savings" && to != "savings":
				saved -= t.Amount
			}
		}
	}
	// Money moved to a savings account is most likely what's set aside for
	// the goals, so it's taken off once.
	out.Moved = max(saved, 0)
	out.Left -= max(aside, out.Moved)

	y, m, d := now.In(zone).Date()
	today := time.Date(y, m, d, 0, 0, 0, 0, time.UTC)
	out.Ask = !out.Shared && len(out.Goals) > 0 && today.Before(pay.Day.AddDate(0, 0, askDays))
	return out, nil
}

type paydayAnswer struct {
	Payday *Payday `json:"payday"`
}

func (s *Service) getPayday(w http.ResponseWriter, r *http.Request) error {
	zone, err := httpx.Zone(r)
	if err != nil {
		return err
	}
	p, err := s.Payday(r.Context(), userID(r), time.Now(), zone)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, paydayAnswer{p})
	return nil
}

// SharePay shares the pay out: each part is what its goal gets from this
// pay in all.
func (s *Service) SharePay(ctx context.Context, userID, pay int64, parts []goals.Part, now time.Time, zone *time.Location) (*Payday, error) {
	p, err := s.Payday(ctx, userID, now, zone)
	if err != nil {
		return nil, err
	}
	if p == nil || p.TransactionID != pay {
		return nil, httpx.Errorf(http.StatusNotFound, "no such pay")
	}
	for _, g := range parts {
		if !slices.ContainsFunc(p.Goals, func(s Share) bool { return s.GoalID == g.GoalID }) {
			return nil, db.ErrNotFound
		}
	}
	if err := s.goals.Share(ctx, userID, parts, pay, midnight(p.Date.Time, zone), midnight(p.Until.Time, zone), now); err != nil {
		return nil, err
	}
	return s.Payday(ctx, userID, now, zone)
}

// postPayday is SharePay: {"transaction_id", "goals": [{"id", "amount"}]}.
func (s *Service) postPayday(w http.ResponseWriter, r *http.Request) error {
	zone, err := httpx.Zone(r)
	if err != nil {
		return err
	}
	var in struct {
		TransactionID int64        `json:"transaction_id"`
		Goals         []goals.Part `json:"goals"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	p, err := s.SharePay(r.Context(), userID(r), in.TransactionID, in.Goals, time.Now(), zone)
	if err != nil {
		return forUser(err)
	}
	httpx.WriteJSON(w, http.StatusOK, paydayAnswer{p})
	return nil
}
