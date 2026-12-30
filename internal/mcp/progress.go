package mcp

// Tools for how it's going: what the user has over time, how a month went,
// and what the last pay has to last for.

import (
	"encoding/json"
	"errors"
	"time"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/goals"
	"github.com/rudnam/wallet-app/internal/httpx"
	"github.com/rudnam/wallet-app/internal/moments"
	"github.com/rudnam/wallet-app/internal/wallet"
)

var progressTools = []*tool{
	{
		Name:        "net_worth",
		Title:       "Net worth over time",
		Description: "Everything the user has less what they owe: now, day by day over the last 30 days, and month by month since their first record.",
		InputSchema: object(map[string]any{"time_zone": timeZoneArg}),
		Annotations: readOnly,
		run:         netWorth,
	},
	{
		Name:  "month_review",
		Title: "How a month went",
		Description: "A month's income, spending, what went to goals and what was left over, and each main category (its subcategories counted in) beside " +
			"what's usual: the average of the three months before, or none yet. The month still going is as it stands so far, so compare it with care.",
		InputSchema: object(map[string]any{
			"month":     map[string]any{"type": "string", "description": "YYYY-MM. Default: this month."},
			"time_zone": timeZoneArg,
		}),
		Annotations: readOnly,
		run:         monthReview,
	},
	{
		Name:  "payday",
		Title: "Until the next payday",
		Description: "The user's last pay and what's left of it to spend until the next: what came in, less what was spent, the bills still to come and what goes to goals. " +
			"Also how much of the pay each goal gets, and whether the user has shared it out yet. payday is null without a regular pay.",
		InputSchema: object(map[string]any{"time_zone": timeZoneArg}),
		Annotations: readOnly,
		run:         payday,
	},
	{
		Name:  "share_pay",
		Title: "Share out the pay",
		Description: "Put parts of the last pay aside for goals, once the user agreed on them: pay_id and the goals are from payday. " +
			"Each amount is what the goal gets from this pay in all, so sending it again changes it rather than adding to it. No money moves between accounts.",
		InputSchema: object(map[string]any{
			"pay_id": map[string]any{"type": "integer"},
			"goals": map[string]any{"type": "array", "items": object(map[string]any{
				"goal_id": map[string]any{"type": "integer"},
				"amount":  map[string]any{"type": "string", "description": "A decimal amount in the user's currency, zero or more."},
			}, "goal_id", "amount")},
			"time_zone": timeZoneArg,
		}, "pay_id", "goals"),
		Annotations: changes,
		run:         sharePay,
	},
}

// zoneOnly reads the arguments of a tool that takes a time_zone alone.
func zoneOnly(args json.RawMessage) (*time.Location, error) {
	var in struct {
		TimeZone string `json:"time_zone"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	return zoneArg(in.TimeZone)
}

// standing is how the user is doing now, for get_overview: the short of what
// the tools below, list_budgets, list_goals and the upcoming ones tell.
func (c *call) standing(zone *time.Location) (map[string]any, error) {
	ctx, now := c.r.Context(), time.Now().In(zone)
	if _, err := c.money(0); err != nil { // loads the currency
		return nil, err
	}
	money := func(n int64) string { s, _ := c.money(n); return s }
	args, _ := json.Marshal(map[string]string{"time_zone": zone.String()})

	worth, err := c.h.wallet.Worth(ctx, c.userID, now, zone)
	if err != nil {
		return nil, err
	}
	today := worth.Days[len(worth.Days)-1].Value
	month, err := monthReview(c, args)
	if err != nil {
		return nil, err
	}
	budgets, err := budgets(c, args)
	if err != nil {
		return nil, err
	}
	pay, err := payday(c, args)
	if err != nil {
		return nil, err
	}
	saving, err := listGoals(c, args)
	if err != nil {
		return nil, err
	}
	up, err := c.h.upcoming.UpcomingFor(ctx, c.userID, zone)
	if err != nil {
		return nil, err
	}
	soon := []map[string]any{}
	for _, it := range up.Upcoming {
		if it.Status != "paid" && it.DueDate.Before(now.AddDate(0, 0, 14)) {
			soon = append(soon, map[string]any{"name": it.Name, "kind": it.Kind, "amount": money(it.Amount), "due_date": it.DueDate.String(), "account_would_be_short": it.Short})
		}
	}
	found, err := c.h.upcoming.OverviewFor(ctx, c.userID, zone)
	if err != nil {
		return nil, err
	}
	return map[string]any{
		"today":               now.Format("2006-01-02"),
		"net_worth":           map[string]string{"now": money(today), "change_in_30_days": money(today - worth.Days[0].Value)},
		"this_month":          month,
		"budgets":             budgets.(map[string]any)["budgets"],
		"payday":              pay.(map[string]any)["payday"],
		"goals":               saving.(map[string]any)["goals"],
		"savings_plan":        saving.(map[string]any)["plan"],
		"due_in_two_weeks":    soon,
		"subscriptions_found": len(found.Suggestions),
	}, nil
}

func netWorth(c *call, args json.RawMessage) (any, error) {
	zone, err := zoneOnly(args)
	if err != nil {
		return nil, err
	}
	w, err := c.h.wallet.Worth(c.r.Context(), c.userID, time.Now(), zone)
	if err != nil {
		return nil, err
	}
	if _, err := c.money(0); err != nil { // loads the currency
		return nil, err
	}
	line := func(list []wallet.WorthPoint) []map[string]string {
		out := []map[string]string{}
		for _, p := range list {
			value, _ := c.money(p.Value)
			out = append(out, map[string]string{"day": p.Day, "net_worth": value})
		}
		return out
	}
	months := line(thin(w.Months))
	return map[string]any{"currency": c.currency, "now": months[len(months)-1]["net_worth"], "days": line(w.Days), "months": months}, nil
}

func monthReview(c *call, args json.RawMessage) (any, error) {
	var in struct {
		Month    string
		TimeZone string `json:"time_zone"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	zone, err := zoneArg(in.TimeZone)
	if err != nil {
		return nil, err
	}
	now := time.Now().In(zone)
	if in.Month == "" {
		in.Month = now.Format("2006-01")
	}
	from, err := time.ParseInLocation("2006-01", in.Month, zone)
	if err != nil || from.After(now) {
		return nil, toolErrorf("month must be YYYY-MM, this month or before it")
	}
	m, err := c.h.moments.Month(c.r.Context(), c.userID, from, now, zone)
	if err != nil {
		return nil, err
	}
	name, err := c.names()
	if err != nil {
		return nil, err
	}
	money := func(n int64) string { s, _ := c.money(n); return s }
	cats := []map[string]any{}
	for _, ch := range m.Changed {
		cats = append(cats, map[string]any{"category_id": ch.CategoryID, "category": name.categories[ch.CategoryID], "spent": money(ch.Spent), "usual": money(ch.Usual)})
	}
	return map[string]any{"currency": c.currency, "month": m.Month, "still_going": now.Before(from.AddDate(0, 1, 0)), "income": money(m.Income), "spent": money(m.Spent),
		"set_aside_for_goals": money(m.SetAside), "left_over": money(m.LeftOver), "against_usual": cats}, nil
}

// pay is a payday as the tools answer it.
func (c *call) pay(p *moments.Payday) (any, error) {
	if p == nil {
		return map[string]any{"payday": nil}, nil
	}
	if _, err := c.money(0); err != nil { // loads the currency
		return nil, err
	}
	money := func(n int64) string { s, _ := c.money(n); return s }
	parts := []map[string]any{}
	for _, g := range p.Goals {
		parts = append(parts, map[string]any{"goal_id": g.GoalID, "amount": money(g.Amount), "put_aside": money(g.Put), "at_most": money(g.Needs)})
	}
	return map[string]any{"currency": c.currency, "payday": map[string]any{"pay_id": p.TransactionID, "from": p.Payee, "amount": money(p.Amount), "date": p.Date.String(),
		"next_payday": p.Until.String(), "left_to_spend": money(p.Left), "bills_to_come": map[string]any{"payments": p.Bills.Count, "total": money(p.Bills.Total)},
		"shared_out": p.Shared, "goals": parts}}, nil
}

func payday(c *call, args json.RawMessage) (any, error) {
	zone, err := zoneOnly(args)
	if err != nil {
		return nil, err
	}
	p, err := c.h.moments.Payday(c.r.Context(), c.userID, time.Now(), zone)
	if err != nil {
		return nil, err
	}
	return c.pay(p)
}

func sharePay(c *call, args json.RawMessage) (any, error) {
	var in struct {
		PayID int64 `json:"pay_id"`
		Goals []struct {
			GoalID int64  `json:"goal_id"`
			Amount string `json:"amount"`
		} `json:"goals"`
		TimeZone string `json:"time_zone"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	zone, err := zoneArg(in.TimeZone)
	if err != nil {
		return nil, err
	}
	if _, err := c.money(0); err != nil { // loads the currency
		return nil, err
	}
	parts := []goals.Part{}
	for _, g := range in.Goals {
		amount, err := c.optAmount(&g.Amount, "amount")
		if err != nil {
			return nil, err
		}
		parts = append(parts, goals.Part{GoalID: g.GoalID, Amount: *amount})
	}
	p, err := c.h.moments.SharePay(c.r.Context(), c.userID, in.PayID, parts, time.Now(), zone)
	var shown *httpx.Error
	switch {
	case errors.As(err, &shown):
		return nil, toolErrorf("%s", shown.Message)
	case errors.Is(err, db.ErrNotFound):
		return nil, toolErrorf("a goal isn't one the pay can be shared to")
	case err != nil:
		return nil, goalErr(err)
	}
	return c.pay(p)
}
