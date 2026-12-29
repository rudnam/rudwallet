package mcp

// Tools for what the user is saving up for.

import (
	"encoding/json"
	"errors"
	"slices"
	"time"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/goals"
)

var goalFields = map[string]any{
	"name":   map[string]any{"type": "string", "description": "1 to 60 characters."},
	"amount": map[string]any{"type": "string", "description": "How much it takes, a decimal amount in the user's currency."},
	"follows": map[string]any{"type": "string", "enum": []string{goals.Worth, goals.Account, goals.SetAside},
		"description": "What counts towards it: worth (everything the user has, as for retiring), account (the balance of account_id), or set_aside (only what add_to_goal puts aside, as for a car)."},
	"account_id": map[string]any{"type": "integer", "description": "For account."},
	"monthly":    map[string]any{"type": "string", "description": "For account and set_aside: what goes towards it each month, a decimal amount. It decides when the goal is ready."},
	"add_day":    map[string]any{"type": []string{"integer", "null"}, "description": "For set_aside: the day of the month (1 to 31) monthly is put aside by itself; null when the user adds it."},
	"spends":     map[string]any{"type": "boolean", "description": "The money is spent once it's all there, as for a car, so the plan takes it off then."},
}

// goalSchema is goalFields with more, for the tools that change a goal.
func goalSchema(more map[string]any, required ...string) map[string]any {
	props := map[string]any{}
	for _, m := range []map[string]any{goalFields, more} {
		for k, v := range m {
			props[k] = v
		}
	}
	return object(props, required...)
}

var goalTools = []*tool{
	{
		Name:  "list_goals",
		Title: "Goals",
		Description: "What the user is saving up for: how much is there, and the month each will be ready. " +
			"Also the plan the dates come from: what's saved each month in all and yearly growth. Dates are estimates that leave out inflation.",
		InputSchema: object(map[string]any{"time_zone": map[string]any{"type": "string", "description": "IANA name, e.g. Asia/Tokyo. Default UTC."}}),
		Annotations: readOnly,
		run:         listGoals,
	},
	{
		Name:        "create_goal",
		Title:       "Create a goal",
		Description: "Add something the user is saving up for. Check list_goals first, and ask the user before adding one.",
		InputSchema: goalSchema(nil, "name", "amount", "follows"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": false, "idempotentHint": false, "openWorldHint": false},
		run:         createGoal,
	},
	{
		Name:        "update_goal",
		Title:       "Update a goal",
		Description: "Change a goal (IDs from list_goals), or mark it done once it's met. Give only what changes.",
		InputSchema: goalSchema(map[string]any{
			"goal_id": map[string]any{"type": "integer"},
			"done":    map[string]any{"type": "boolean"},
		}, "goal_id"),
		Annotations: changes,
		run:         updateGoal,
	},
	{
		Name:  "add_to_goal",
		Title: "Set money aside for a goal",
		Description: "Put money aside for a goal that follows set_aside, or with a negative amount take some back out. " +
			"No money moves between accounts, and it's not a record.",
		InputSchema: object(map[string]any{
			"goal_id": map[string]any{"type": "integer"},
			"amount":  map[string]any{"type": "string", "description": "A decimal amount in the user's currency; below zero takes out."},
		}, "goal_id", "amount"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": false, "idempotentHint": false, "openWorldHint": false},
		run:         addToGoal,
	},
	{
		Name:        "delete_goal",
		Title:       "Delete a goal",
		Description: "Delete a goal and what was set aside for it (IDs from list_goals). Records aren't touched. It can't be undone: ask the user first.",
		InputSchema: object(map[string]any{"goal_id": map[string]any{"type": "integer"}}, "goal_id"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": true, "idempotentHint": true, "openWorldHint": false},
		run:         deleteGoal,
	},
}

func goalErr(err error) error {
	var inv *goals.InvalidError
	switch {
	case errors.Is(err, db.ErrNotFound):
		return toolErrorf("no such goal")
	case errors.As(err, &inv):
		return toolErrorf("%s", inv.Msg)
	}
	return err
}

// goal is a goal as the tools answer it.
func (c *call) goal(g goals.Goal) (map[string]any, error) {
	amount, err := c.money(g.Amount)
	if err != nil {
		return nil, err
	}
	saved, _ := c.money(g.Saved)
	out := map[string]any{"id": g.ID, "name": g.Name, "amount": amount, "follows": g.Follows, "saved": saved,
		"percent": min(int(float64(g.Saved)/float64(g.Amount)*100), 100), "done": g.DoneAt != nil}
	if g.Follows != goals.Worth {
		monthly, _ := c.money(g.Monthly)
		out["monthly"], out["spends"] = monthly, g.Spends
	}
	if g.AccountID != nil {
		out["account_id"] = *g.AccountID
	}
	if g.AddDay != nil {
		out["add_day"] = *g.AddDay
	}
	if g.Ready != nil {
		out["ready"] = *g.Ready
	}
	return out, nil
}

func listGoals(c *call, args json.RawMessage) (any, error) {
	var in struct {
		TimeZone string `json:"time_zone"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	zone, err := time.LoadLocation(in.TimeZone) // "" is UTC
	if err != nil || in.TimeZone == "Local" {
		return nil, toolErrorf("unknown time zone")
	}
	p, err := c.h.goals.Plan(c.r.Context(), c.userID, time.Now(), zone)
	if err != nil {
		return nil, err
	}
	list := make([]map[string]any, len(p.Goals))
	for i, g := range p.Goals {
		if list[i], err = c.goal(g); err != nil {
			return nil, err
		}
	}
	each := p.Settings.Usual
	if p.Settings.Monthly != nil {
		each = *p.Settings.Monthly
	}
	monthly, err := c.money(each)
	if err != nil {
		return nil, err
	}
	plan := map[string]any{"saving_each_month": monthly, "growth_percent_a_year": float64(p.Settings.Growth) / 100}
	if p.Settings.BirthYear != nil {
		plan["birth_year"] = *p.Settings.BirthYear
	}
	return map[string]any{"currency": c.currency, "goals": list, "plan": plan}, nil
}

// goalArgs are what create_goal and update_goal take; absent ones are left alone.
type goalArgs struct {
	Name      *string         `json:"name"`
	Amount    *string         `json:"amount"`
	Follows   *string         `json:"follows"`
	AccountID *int64          `json:"account_id"`
	Monthly   *string         `json:"monthly"`
	AddDay    json.RawMessage `json:"add_day"`
	Spends    *bool           `json:"spends"`
}

func (c *call) setGoal(g *goals.Goal, in goalArgs) error {
	if _, err := c.money(0); err != nil { // loads the currency
		return err
	}
	if in.Name != nil {
		g.Name = *in.Name
	}
	if in.Follows != nil {
		g.Follows = *in.Follows
	}
	if in.AccountID != nil {
		g.AccountID = in.AccountID
	}
	if in.Spends != nil {
		g.Spends = *in.Spends
	}
	amount, err := c.optAmount(in.Amount, "amount")
	if err != nil {
		return err
	}
	if amount != nil {
		g.Amount = *amount
	}
	monthly, err := c.optAmount(in.Monthly, "monthly")
	if err != nil {
		return err
	}
	if monthly != nil {
		g.Monthly = *monthly
	}
	if in.AddDay != nil {
		g.AddDay = nil
		if err := json.Unmarshal(in.AddDay, &g.AddDay); err != nil {
			return toolErrorf("add_day must be a day from 1 to 31, or null")
		}
	}
	return nil
}

func createGoal(c *call, args json.RawMessage) (any, error) {
	var in goalArgs
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	var g goals.Goal
	if err := c.setGoal(&g, in); err != nil {
		return nil, err
	}
	g, err := c.h.goals.Create(c.r.Context(), c.userID, g)
	if err != nil {
		return nil, goalErr(err)
	}
	return c.goal(g)
}

func updateGoal(c *call, args json.RawMessage) (any, error) {
	var in struct {
		goalArgs
		GoalID int64 `json:"goal_id"`
		Done   *bool `json:"done"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	p, err := c.h.goals.Plan(c.r.Context(), c.userID, time.Now(), time.UTC)
	if err != nil {
		return nil, err
	}
	i := slices.IndexFunc(p.Goals, func(g goals.Goal) bool { return g.ID == in.GoalID })
	if i < 0 {
		return nil, toolErrorf("no such goal")
	}
	g := p.Goals[i]
	if err := c.setGoal(&g, in.goalArgs); err != nil {
		return nil, err
	}
	done := g.DoneAt != nil
	if in.Done != nil {
		done = *in.Done
	}
	if g, err = c.h.goals.Update(c.r.Context(), c.userID, g, done); err != nil {
		return nil, goalErr(err)
	}
	return c.goal(g)
}

func addToGoal(c *call, args json.RawMessage) (any, error) {
	var in struct {
		GoalID int64  `json:"goal_id"`
		Amount string `json:"amount"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if _, err := c.money(0); err != nil { // loads the currency
		return nil, err
	}
	amount, err := c.optAmount(&in.Amount, "amount")
	if err != nil {
		return nil, err
	}
	g, err := c.h.goals.AddTo(c.r.Context(), c.userID, in.GoalID, *amount, time.Now())
	if err != nil {
		return nil, goalErr(err)
	}
	return c.goal(g)
}

func deleteGoal(c *call, args json.RawMessage) (any, error) {
	var in struct {
		GoalID int64 `json:"goal_id"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if err := c.h.goals.Delete(c.r.Context(), c.userID, in.GoalID); err != nil {
		return nil, goalErr(err)
	}
	return map[string]any{"deleted_goal_id": in.GoalID}, nil
}
