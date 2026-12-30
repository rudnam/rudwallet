package mcp

// Tools for payments to check, and what the app learned from the ones
// checked: where each shop's go, and each card's.

import (
	"encoding/json"
	"time"
)

var shopTools = []*tool{
	{
		Name:  "confirm_record",
		Title: "Confirm a payment",
		Description: "Confirm a payment waiting for a check (list_records with status review), under category_id. It then counts in balances and spending, " +
			"and the shop's next payments go there too. Do it only when the user said so, or the shop's earlier records leave no doubt. " +
			"Fix a wrong amount, date or account with update_record first; one that wasn't a payment of theirs is deleted with delete_records.",
		InputSchema: object(map[string]any{
			"record_id":   map[string]any{"type": "integer"},
			"category_id": map[string]any{"type": "integer", "description": "Of the record's kind."},
		}, "record_id", "category_id"),
		Annotations: changes,
		run:         confirmRecord,
	},
	{
		Name:  "list_duplicates",
		Title: "Possible duplicates",
		Description: "Payments set aside because they look like one already recorded, each with that one. They don't count, and are deleted after 60 days. " +
			"If one was a payment of its own, restore_records with its ID brings it back.",
		InputSchema: object(map[string]any{}),
		Annotations: readOnly,
		run:         listDuplicates,
	},
	{
		Name:        "get_shop",
		Title:       "A shop's history",
		Description: "What the user spent at a shop (or got from a payer): the last six months, the latest records, and which categories they're filed under.",
		InputSchema: object(map[string]any{
			"payee":     map[string]any{"type": "string", "description": "As a record spells it."},
			"kind":      kindArg,
			"time_zone": timeZoneArg,
		}, "payee"),
		Annotations: readOnly,
		run:         getShop,
	},
	{
		Name:  "list_rules",
		Title: "Learned rules",
		Description: "What the app learned from the user's payments: the category each shop's go under, and the account each card's go to. " +
			"Change one with set_shop_category or set_card_account.",
		InputSchema: object(map[string]any{}),
		Annotations: readOnly,
		run:         listRules,
	},
	{
		Name:  "set_shop_category",
		Title: "Set a shop's category",
		Description: "Put a shop's future payments under a category, and with past_records every one already recorded too. " +
			"category_id null forgets the shop, leaving its records as they are.",
		InputSchema: object(map[string]any{
			"payee":        map[string]any{"type": "string"},
			"category_id":  map[string]any{"type": []string{"integer", "null"}},
			"past_records": map[string]any{"type": "boolean", "description": "Also refile what's recorded. Default: false. Ask the user first."},
		}, "payee", "category_id"),
		Annotations: changes,
		run:         setShopCategory,
	},
	{
		Name:        "set_card_account",
		Title:       "Set a card's account",
		Description: "Put a card's future payments into an account (its name from list_rules). account_id null forgets the card.",
		InputSchema: object(map[string]any{
			"card":       map[string]any{"type": "string"},
			"account_id": map[string]any{"type": []string{"integer", "null"}},
		}, "card", "account_id"),
		Annotations: changes,
		run:         setCardAccount,
	},
}

func confirmRecord(c *call, args json.RawMessage) (any, error) {
	var in struct {
		RecordID   int64 `json:"record_id"`
		CategoryID int64 `json:"category_id"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	ctx := c.r.Context()
	t, err := c.h.wallet.Get(ctx, c.userID, in.RecordID)
	if err != nil {
		return nil, walletErr(err, "record")
	}
	// A second try finds it done.
	if t.Status != "review" && (t.CategoryID == nil || *t.CategoryID != in.CategoryID) {
		return nil, toolErrorf("that record is confirmed already: change its category with set_record_category")
	}
	if t, err = c.h.wallet.File(ctx, c.userID, in.RecordID, in.CategoryID); err != nil {
		return nil, walletErr(err, "record")
	}
	name, err := c.names()
	if err != nil {
		return nil, err
	}
	return name.record(c, t), nil
}

func listDuplicates(c *call, _ json.RawMessage) (any, error) {
	list, err := c.h.wallet.SetAsideRecords(c.r.Context(), c.userID)
	if err != nil {
		return nil, err
	}
	name, err := c.names()
	if err != nil {
		return nil, err
	}
	type duplicate struct {
		outRecord
		LooksLike *outRecord `json:"looks_like,omitempty"`
	}
	out := []duplicate{}
	for _, d := range list {
		o := duplicate{outRecord: name.record(c, d.Transaction)}
		if d.DuplicateOf != nil {
			like := name.record(c, *d.DuplicateOf)
			o.LooksLike = &like
		}
		out = append(out, o)
	}
	return map[string]any{"currency": c.currency, "duplicates": out}, nil
}

func getShop(c *call, args json.RawMessage) (any, error) {
	var in struct {
		Payee, Kind string
		TimeZone    string `json:"time_zone"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	zone, err := zoneArg(in.TimeZone)
	if err != nil {
		return nil, err
	}
	if in.Kind == "" {
		in.Kind = "expense"
	}
	if in.Kind != "expense" && in.Kind != "income" {
		return nil, toolErrorf("kind must be expense or income")
	}
	s, err := c.h.wallet.Shop(c.r.Context(), c.userID, in.Payee, in.Kind, time.Now(), zone)
	if err != nil {
		return nil, walletErr(err, "shop")
	}
	name, err := c.names()
	if err != nil {
		return nil, err
	}
	months, latest, cats := []map[string]any{}, []outRecord{}, []map[string]any{}
	for _, m := range s.Months {
		total, _ := c.money(m.Amount)
		months = append(months, map[string]any{"month": m.Month, "total": total, "records": m.Count})
	}
	for _, t := range s.Latest {
		latest = append(latest, name.record(c, t))
	}
	for _, t := range s.Categories {
		cat := map[string]any{"category_id": t.CategoryID, "records": t.Count}
		if t.CategoryID != nil {
			cat["category"] = name.categories[*t.CategoryID]
		}
		cats = append(cats, cat)
	}
	return map[string]any{"currency": c.currency, "payee": s.Payee, "records": s.Records, "months": months, "latest": latest, "categories": cats}, nil
}

func listRules(c *call, _ json.RawMessage) (any, error) {
	rules, err := c.h.wallet.Rules(c.r.Context(), c.userID)
	if err != nil {
		return nil, err
	}
	name, err := c.names()
	if err != nil {
		return nil, err
	}
	shops, cards := []map[string]any{}, []map[string]any{}
	for _, r := range rules.Payees {
		shops = append(shops, map[string]any{"payee": r.Payee, "category_id": r.CategoryID, "category": name.categories[r.CategoryID], "records": r.Records})
	}
	for _, r := range rules.Cards {
		cards = append(cards, map[string]any{"card": r.Source, "account_id": r.AccountID, "account": name.accounts[r.AccountID], "records": r.Records})
	}
	return map[string]any{"shops": shops, "cards": cards}, nil
}

func setShopCategory(c *call, args json.RawMessage) (any, error) {
	var in struct {
		Payee       string
		CategoryID  *int64 `json:"category_id"`
		PastRecords bool   `json:"past_records"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	ctx, w := c.r.Context(), c.h.wallet
	switch {
	case in.CategoryID == nil && in.PastRecords:
		return nil, toolErrorf("past_records needs a category_id")
	case in.CategoryID == nil:
		if err := w.DeletePayeeRule(ctx, c.userID, in.Payee); err != nil {
			return nil, walletErr(err, "rule")
		}
		return map[string]any{"payee": in.Payee, "category_id": nil}, nil
	case in.PastRecords:
		n, err := w.FileShop(ctx, c.userID, in.Payee, *in.CategoryID)
		if err != nil {
			return nil, walletErr(err, "category")
		}
		return map[string]any{"payee": in.Payee, "category_id": *in.CategoryID, "changed_records": n}, nil
	}
	r, err := w.SetPayeeRule(ctx, c.userID, in.Payee, *in.CategoryID)
	if err != nil {
		return nil, walletErr(err, "category")
	}
	return map[string]any{"payee": r.Payee, "category_id": r.CategoryID}, nil
}

func setCardAccount(c *call, args json.RawMessage) (any, error) {
	var in struct {
		Card      string
		AccountID *int64 `json:"account_id"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	var err error
	if in.AccountID == nil {
		err = c.h.wallet.DeleteCardRule(c.r.Context(), c.userID, in.Card)
	} else {
		err = c.h.wallet.SetCardRule(c.r.Context(), c.userID, in.Card, *in.AccountID)
	}
	if err != nil {
		return nil, walletErr(err, "card or account")
	}
	return map[string]any{"card": in.Card, "account_id": in.AccountID}, nil
}
