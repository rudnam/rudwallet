package mcp

// Tools for what investment accounts hold.

import (
	"encoding/json"
	"slices"
	"time"

	"github.com/rudnam/wallet-app/internal/wallet"
)

var investmentTools = []*tool{
	{
		Name:  "find_funds",
		Title: "Find a fund",
		Description: "Funds whose price Save looks up by itself, by words of their name (e.g. \"slim 米国株式\"), with the code add_fund takes. " +
			"Only some Japanese funds have one; for anything else, the user says what it's worth.",
		InputSchema: object(map[string]any{"query": map[string]any{"type": "string"}}, "query"),
		Annotations: readOnly,
		run:         findFunds,
	},
	{
		Name:  "add_fund",
		Title: "Add a fund",
		Description: "Add a fund, or anything else an investment account holds, to that account. Buying it is then a transfer record into the account " +
			"with this fund_id, and selling it one out: never an expense or income. Look for its code with find_funds first. " +
			"Check get_overview so it isn't added twice.",
		InputSchema: object(map[string]any{
			"account_id":    map[string]any{"type": "integer", "description": "An investment account."},
			"name":          map[string]any{"type": "string", "description": "1 to 100 characters."},
			"code":          map[string]any{"type": "string", "description": "From find_funds. Left out: its value is what set_fund_value says."},
			"opening_units": map[string]any{"type": "integer", "description": "With a code: units held already, before any record."},
			"opening_cost":  map[string]any{"type": "string", "description": "What was paid for what's held already, before any record, a decimal amount."},
			"value":         map[string]any{"type": "string", "description": "Without a code: what it's worth now, a decimal amount. Default: its cost."},
		}, "account_id", "name"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": false, "idempotentHint": false, "openWorldHint": false},
		run:         addFund,
	},
	{
		Name:        "set_fund_value",
		Title:       "Set what a fund is worth",
		Description: "Say what a fund without a code is worth now, all of it (評価額). The difference is the account's gain or loss, not income or spending.",
		InputSchema: object(map[string]any{
			"fund_id": map[string]any{"type": "integer"},
			"value":   map[string]any{"type": "string", "description": "A decimal amount in the user's currency."},
		}, "fund_id", "value"),
		Annotations: changes,
		run:         setFundValue,
	},
	{
		Name:        "investment_history",
		Title:       "How an investment did",
		Description: "What an investment account is worth and what was put in, now and over time, its gain or loss, and each fund in it.",
		InputSchema: object(map[string]any{"account_id": map[string]any{"type": "integer"}, "time_zone": timeZoneArg}, "account_id"),
		Annotations: readOnly,
		run:         investmentHistory,
	},
	{
		Name:        "update_fund",
		Title:       "Update a fund",
		Description: "Correct a fund (IDs from get_overview): its name, code, or what was held before the first record. Give only what changes.",
		InputSchema: object(map[string]any{
			"fund_id":       map[string]any{"type": "integer"},
			"name":          map[string]any{"type": "string"},
			"code":          map[string]any{"type": "string", "description": "From find_funds; empty for one whose value the user gives."},
			"opening_units": map[string]any{"type": "integer", "description": "How many units (口) were held before the first record."},
			"opening_cost":  map[string]any{"type": "string", "description": "What those had cost, a decimal amount."},
		}, "fund_id"),
		Annotations: changes,
		run:         updateFund,
	},
	{
		Name:        "delete_fund",
		Title:       "Delete a fund",
		Description: "Delete a fund no record bought or sold (IDs from get_overview). It can't be undone: ask the user first.",
		InputSchema: object(map[string]any{"fund_id": map[string]any{"type": "integer"}}, "fund_id"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": true, "idempotentHint": true, "openWorldHint": false},
		run:         deleteFund,
	},
}

type outFund struct {
	ID        int64  `json:"id"`
	AccountID int64  `json:"account_id"`
	Name      string `json:"name"`
	Code      string `json:"code,omitempty"`
	Value     string `json:"value"`
	PutIn     string `json:"put_in"`
	Units     *int64 `json:"units,omitempty"`
}

// fund is a fund as the tools answer it; the currency must be loaded.
func (c *call) fund(f wallet.Fund) outFund {
	value, _ := c.money(f.Value)
	putIn, _ := c.money(f.PutIn)
	return outFund{f.ID, f.AccountID, f.Name, f.Code, value, putIn, f.Units}
}

func findFunds(c *call, args json.RawMessage) (any, error) {
	var in struct{ Query string }
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	list, err := c.h.wallet.SearchFunds(c.r.Context(), c.userID, in.Query)
	if err != nil {
		return nil, err
	}
	return map[string]any{"funds": list}, nil
}

// optAmount reads an amount that may be left out; the currency must be loaded.
func (c *call) optAmount(s *string, name string) (*int64, error) {
	if s == nil {
		return nil, nil
	}
	n, ok := wallet.ParseMinor(*s, c.currency)
	if !ok {
		return nil, toolErrorf("%s must be a decimal amount in %s, e.g. 10000", name, c.currency)
	}
	return &n, nil
}

func addFund(c *call, args json.RawMessage) (any, error) {
	var in struct {
		AccountID    int64   `json:"account_id"`
		Name         string  `json:"name"`
		Code         string  `json:"code"`
		OpeningUnits int64   `json:"opening_units"`
		OpeningCost  *string `json:"opening_cost"`
		Value        *string `json:"value"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if _, err := c.money(0); err != nil { // loads the currency
		return nil, err
	}
	cost, err := c.optAmount(in.OpeningCost, "opening_cost")
	if err != nil {
		return nil, err
	}
	value, err := c.optAmount(in.Value, "value")
	if err != nil {
		return nil, err
	}
	f := wallet.Fund{AccountID: in.AccountID, Name: in.Name, Code: in.Code, OpeningUnits: in.OpeningUnits}
	if cost != nil {
		f.OpeningCost = *cost
	}
	if f, err = c.h.wallet.CreateFund(c.r.Context(), c.userID, f, value); err != nil {
		return nil, walletErr(err, "account")
	}
	return c.fund(f), nil
}

func setFundValue(c *call, args json.RawMessage) (any, error) {
	var in struct {
		FundID int64  `json:"fund_id"`
		Value  string `json:"value"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if _, err := c.money(0); err != nil { // loads the currency
		return nil, err
	}
	value, err := c.optAmount(&in.Value, "value")
	if err != nil {
		return nil, err
	}
	f, err := c.h.wallet.SetFundValue(c.r.Context(), c.userID, in.FundID, *value, time.Now())
	if err != nil {
		return nil, walletErr(err, "fund")
	}
	return c.fund(f), nil
}

// maxHistory is how many points of a line are told: enough for its shape.
const maxHistory = 60

// thin keeps at most maxHistory of a list, evenly, its last always among them.
func thin[T any](list []T) []T {
	step := (len(list) + maxHistory - 1) / maxHistory
	if step < 2 {
		return list
	}
	out := []T{}
	for i := (len(list) - 1) % step; i < len(list); i += step {
		out = append(out, list[i])
	}
	return out
}

func investmentHistory(c *call, args json.RawMessage) (any, error) {
	var in struct {
		AccountID int64  `json:"account_id"`
		TimeZone  string `json:"time_zone"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	zone, err := zoneArg(in.TimeZone)
	if err != nil {
		return nil, err
	}
	v, err := c.h.wallet.Investments(c.r.Context(), c.userID, in.AccountID, time.Now(), zone)
	if err != nil {
		return nil, walletErr(err, "investment account")
	}
	value, err := c.money(v.Value)
	if err != nil {
		return nil, err
	}
	putIn, _ := c.money(v.PutIn)
	gain, _ := c.money(v.Gain)
	cash, _ := c.money(v.Cash)
	funds := []outFund{}
	for _, f := range v.Funds {
		funds = append(funds, c.fund(f))
	}
	history := []map[string]string{}
	for _, p := range thin(v.History) {
		value, _ := c.money(p.Value)
		putIn, _ := c.money(p.PutIn)
		history = append(history, map[string]string{"day": p.Day, "value": value, "put_in": putIn})
	}
	return map[string]any{"currency": c.currency, "value": value, "put_in": putIn, "gain": gain, "cash": cash, "funds": funds, "history": history}, nil
}

func updateFund(c *call, args json.RawMessage) (any, error) {
	var in struct {
		FundID       int64   `json:"fund_id"`
		Name         *string `json:"name"`
		Code         *string `json:"code"`
		OpeningUnits *int64  `json:"opening_units"`
		OpeningCost  *string `json:"opening_cost"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if _, err := c.money(0); err != nil { // loads the currency
		return nil, err
	}
	list, err := c.h.wallet.Funds(c.r.Context(), c.userID)
	if err != nil {
		return nil, err
	}
	i := slices.IndexFunc(list, func(f wallet.Fund) bool { return f.ID == in.FundID })
	if i < 0 {
		return nil, toolErrorf("no such fund")
	}
	f := list[i]
	if in.Name != nil {
		f.Name = *in.Name
	}
	if in.Code != nil {
		f.Code = *in.Code
	}
	if in.OpeningUnits != nil {
		f.OpeningUnits = *in.OpeningUnits
	}
	cost, err := c.optAmount(in.OpeningCost, "opening_cost")
	if err != nil {
		return nil, err
	}
	if cost != nil {
		f.OpeningCost = *cost
	}
	if f, err = c.h.wallet.UpdateFund(c.r.Context(), c.userID, f); err != nil {
		return nil, walletErr(err, "fund")
	}
	return c.fund(f), nil
}

func deleteFund(c *call, args json.RawMessage) (any, error) {
	var in struct {
		FundID int64 `json:"fund_id"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if err := c.h.wallet.DeleteFund(c.r.Context(), c.userID, in.FundID); err != nil {
		return nil, walletErr(err, "fund")
	}
	return map[string]any{"deleted_fund_id": in.FundID}, nil
}
