package mcp

// Tools for upcoming payments: one-offs (a card's bill, a planned transfer)
// and recurring payments (subscriptions, bills, a salary), listed together
// by date with each account's balance after them.

import (
	"encoding/json"
	"errors"
	"slices"
	"strings"
	"time"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/httpx"
	"github.com/rudnam/wallet-app/internal/recurring"
)

var (
	upcomingTypeArg = map[string]any{"type": "string", "enum": []string{"one_off", "recurring"},
		"description": "Which kind of upcoming payment the ID is, as list_upcoming_payments gives it."}
	monthsArg = map[string]any{"type": "integer", "enum": []int{1, 2, 3, 6, 12},
		"description": "How often it comes back, in months."}
	dueArg = map[string]any{"type": "string", "description": "The date it's due, YYYY-MM-DD in the user's time zone."}
)

var upcomingTools = []*tool{
	{
		Name:  "list_upcoming_payments",
		Title: "Upcoming payments",
		Description: "What the user expects to pay or be paid, by date: one-off payments (a card's bill on its due date, " +
			"a planned transfer) and the next payment of each recurring one (subscriptions, bills, salary; estimated from " +
			"their records). Each still to pay has its account's balance after it, and short is true when a bank, cash or " +
			"e-money account won't cover it. A one-off is paid by the record that turns up for it (same kind, amount and " +
			"accounts, within 10 days of its date); paid ones stay listed for a week. soon sums what goes out in the next two weeks.",
		InputSchema: object(map[string]any{
			"time_zone": map[string]any{"type": "string", "description": "IANA zone dates are in, e.g. Asia/Tokyo. Default: UTC."},
		}),
		Annotations: readOnly,
		run:         listUpcoming,
	},
	{
		Name:  "find_recurring_payments",
		Title: "Find subscriptions and bills",
		Description: "Payments that come back regularly in the user's records (subscriptions, bills, salary) but aren't kept as recurring yet, with what each needs for create_upcoming_payment. " +
			"Ask the user which to add, and dismiss_recurring_payment those they don't want. Also what this month's recurring payments come to.",
		InputSchema: object(map[string]any{"time_zone": timeZoneArg}),
		Annotations: readOnly,
		run:         findRecurring,
	},
	{
		Name:        "dismiss_recurring_payment",
		Title:       "Stop suggesting a payment",
		Description: "Don't suggest a payment from find_recurring_payments again (its key), once the user said no to it.",
		InputSchema: object(map[string]any{"key": map[string]any{"type": "string"}}, "key"),
		Annotations: changes,
		run:         dismissRecurring,
	},
	{
		Name:  "create_upcoming_payment",
		Title: "Add an upcoming payment",
		Description: "Add a payment the user expects. Without repeats_months it's a one-off: e.g. a credit card's bill as a " +
			"transfer from the bank account that pays it (account_id) to the card (to_account_id), for the bill's amount, on " +
			"the day it's debited. With repeats_months it's a recurring payment, matched to records " +
			"whose payee contains its name or matches, or, for a transfer (such as a monthly buy into an investment account), " +
			"to transfers of its amount into to_account_id. Check list_upcoming_payments first so it isn't added twice, and ask " +
			"the user before adding.",
		InputSchema: object(map[string]any{
			"name":           map[string]any{"type": "string", "description": "1 to 60 characters. A transfer's defaults to the account it goes to."},
			"kind":           map[string]any{"type": "string", "enum": []string{"transfer", "expense", "income"}, "description": "Default: transfer with to_account_id, else expense."},
			"amount":         map[string]any{"type": "string", "description": "A decimal amount in the user's currency, e.g. \"121253\"."},
			"due_date":       dueArg,
			"account_id":     map[string]any{"type": "integer", "description": "The account it's paid from (income: paid into)."},
			"to_account_id":  map[string]any{"type": "integer", "description": "A transfer's other account, e.g. the card a bank account pays."},
			"category_id":    map[string]any{"type": "integer", "description": "Optional, of the kind's kind; none for a transfer."},
			"note":           map[string]any{"type": "string", "description": "Optional, up to 200 characters. One-offs only."},
			"repeats_months": monthsArg,
			"recurring_kind": map[string]any{"type": "string", "enum": []string{"subscription", "bill", "income"}, "description": "With repeats_months: subscription (a fixed price) or bill (an amount that moves). Default: income for income, else bill."},
			"matches":        map[string]any{"type": "array", "items": map[string]any{"type": "string"}, "maxItems": 10, "description": "With repeats_months: texts its records' payee contains. Default: the name."},
		}, "amount", "due_date", "account_id"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": false, "idempotentHint": false, "openWorldHint": false},
		run:         createUpcoming,
	},
	{
		Name:  "update_upcoming_payment",
		Title: "Update an upcoming payment",
		Description: "Change an upcoming payment (id and type from list_upcoming_payments): give only what changes. " +
			"A one-off that was paid is looked for again after a change. active false stops a recurring payment (kept, not expected).",
		InputSchema: object(map[string]any{
			"id":             map[string]any{"type": "integer"},
			"type":           upcomingTypeArg,
			"name":           map[string]any{"type": "string"},
			"amount":         map[string]any{"type": "string", "description": "A decimal amount in the user's currency."},
			"due_date":       map[string]any{"type": "string", "description": "YYYY-MM-DD. A recurring payment's sets when it's due if it has no payments yet."},
			"account_id":     map[string]any{"type": "integer"},
			"to_account_id":  map[string]any{"type": []string{"integer", "null"}, "description": "A transfer's other account."},
			"category_id":    map[string]any{"type": []string{"integer", "null"}},
			"note":           map[string]any{"type": "string", "description": "One-offs only."},
			"repeats_months": monthsArg,
			"active":         map[string]any{"type": "boolean", "description": "Recurring only."},
		}, "id", "type"),
		Annotations: changes,
		run:         updateUpcoming,
	},
	{
		Name:        "delete_upcoming_payment",
		Title:       "Delete an upcoming payment",
		Description: "Delete an upcoming payment (id and type from list_upcoming_payments). Records aren't touched. It can't be undone: ask the user first.",
		InputSchema: object(map[string]any{"id": map[string]any{"type": "integer"}, "type": upcomingTypeArg}, "id", "type"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": true, "idempotentHint": true, "openWorldHint": false},
		run:         deleteUpcoming,
	},
}

// upcomingErr turns what the recurring package tells the user into tool errors.
func upcomingErr(err error) error {
	var e *httpx.Error
	switch {
	case errors.As(err, &e):
		return toolErrorf("%s", e.Message)
	case errors.Is(err, db.ErrNotFound):
		return toolErrorf("no such upcoming payment")
	}
	return err
}

func (c *call) amount(s string) (int64, error) { return c.budgetLimit(s) }

func dueDate(s string) (*recurring.Date, error) {
	var d recurring.Date
	if err := d.UnmarshalJSON([]byte(`"` + s + `"`)); err != nil {
		return nil, toolErrorf("due_date must be a date like 2026-12-28")
	}
	return &d, nil
}

type outUpcoming struct {
	ID            int64   `json:"id"`
	Type          string  `json:"type"`
	Name          string  `json:"name"`
	Kind          string  `json:"kind"`
	RepeatsMonths int     `json:"repeats_months,omitempty"`
	Amount        string  `json:"amount"`
	DueDate       string  `json:"due_date"`
	Status        string  `json:"status"`
	AccountID     *int64  `json:"account_id"`
	ToAccountID   *int64  `json:"to_account_id,omitempty"`
	CategoryID    *int64  `json:"category_id,omitempty"`
	Note          string  `json:"note,omitempty"`
	RecordID      *int64  `json:"paid_by_record_id,omitempty"`
	BalanceAfter  *string `json:"account_balance_after,omitempty"`
	Short         bool    `json:"short,omitempty"`
}

func listUpcoming(c *call, args json.RawMessage) (any, error) {
	var in struct {
		TimeZone string `json:"time_zone"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	z := time.UTC
	if in.TimeZone != "" {
		var err error
		if z, err = time.LoadLocation(in.TimeZone); err != nil || in.TimeZone == "Local" {
			return nil, toolErrorf("time_zone must be an IANA zone such as Asia/Tokyo")
		}
	}
	u, err := c.h.upcoming.UpcomingFor(c.r.Context(), c.userID, z)
	if err != nil {
		return nil, err
	}
	out := []outUpcoming{}
	for _, it := range u.Upcoming {
		amount, err := c.money(it.Amount)
		if err != nil {
			return nil, err
		}
		o := outUpcoming{ID: it.ID, Type: it.Type, Name: it.Name, Kind: it.Kind, RepeatsMonths: it.Months, Amount: amount,
			DueDate: it.DueDate.String(), Status: it.Status, AccountID: it.AccountID, ToAccountID: it.ToAccountID,
			CategoryID: it.CategoryID, Note: it.Note, RecordID: it.TransactionID, Short: it.Short}
		if it.BalanceAfter != nil {
			b, _ := c.money(*it.BalanceAfter)
			o.BalanceAfter = &b
		}
		out = append(out, o)
	}
	total, _ := c.money(u.Soon.Total)
	soon := map[string]any{"payments": u.Soon.Count, "total": total, "short": u.Soon.Short}
	if u.Soon.Until != nil {
		soon["until"] = u.Soon.Until.String()
	}
	if u.Soon.ShortAccountID != nil {
		soon["short_account_id"] = *u.Soon.ShortAccountID
	}
	return map[string]any{"upcoming": out, "next_two_weeks": soon}, nil
}

func createUpcoming(c *call, args json.RawMessage) (any, error) {
	var in struct {
		Name          string   `json:"name"`
		Kind          string   `json:"kind"`
		Amount        string   `json:"amount"`
		DueDate       string   `json:"due_date"`
		AccountID     int64    `json:"account_id"`
		ToAccountID   *int64   `json:"to_account_id"`
		CategoryID    *int64   `json:"category_id"`
		Note          string   `json:"note"`
		RepeatsMonths int      `json:"repeats_months"`
		RecurringKind string   `json:"recurring_kind"`
		Matches       []string `json:"matches"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	amount, err := c.amount(in.Amount)
	if err != nil {
		return nil, err
	}
	due, err := dueDate(in.DueDate)
	if err != nil {
		return nil, err
	}
	ctx, up := c.r.Context(), c.h.upcoming
	if in.RepeatsMonths == 0 {
		o, err := up.CheckOneOff(ctx, c.userID, recurring.OneOffInput{Name: in.Name, Kind: in.Kind, Amount: amount, DueDate: due,
			AccountID: in.AccountID, ToAccountID: in.ToAccountID, CategoryID: in.CategoryID, Note: in.Note})
		if err != nil {
			return nil, upcomingErr(err)
		}
		if o, err = up.Store().CreateOneOff(ctx, c.userID, o); err != nil {
			return nil, upcomingErr(err)
		}
		return map[string]any{"id": o.ID, "type": "one_off", "name": o.Name, "kind": o.Kind, "due_date": o.DueDate.String()}, nil
	}
	if in.Kind == "transfer" && in.ToAccountID == nil {
		return nil, toolErrorf("a transfer needs a to_account_id")
	}
	kind := in.RecurringKind
	if kind == "" {
		kind = "bill"
		if in.Kind == "income" {
			kind = "income"
		}
	}
	if (kind == "income") != (in.Kind == "income") && in.Kind != "" {
		return nil, toolErrorf("recurring_kind income goes with kind income")
	}
	if in.Name == "" && in.ToAccountID != nil {
		accounts, err := c.h.wallet.Accounts(ctx, c.userID)
		if err != nil {
			return nil, err
		}
		for _, a := range accounts {
			if a.ID == *in.ToAccountID {
				in.Name = a.Name
			}
		}
	}
	acc := in.AccountID
	r, err := up.Check(ctx, c.userID, recurring.Input{Name: in.Name, Kind: kind, Matches: in.Matches, Amount: amount,
		Months: in.RepeatsMonths, StartDate: due, CategoryID: in.CategoryID, AccountID: &acc, ToAccountID: in.ToAccountID})
	if err != nil {
		return nil, upcomingErr(err)
	}
	if r, err = up.Store().Create(ctx, c.userID, r); err != nil {
		return nil, upcomingErr(err)
	}
	return map[string]any{"id": r.ID, "type": "recurring", "name": r.Name, "kind": r.Kind, "repeats_months": r.Months}, nil
}

func updateUpcoming(c *call, args json.RawMessage) (any, error) {
	var in struct {
		ID            int64           `json:"id"`
		Type          string          `json:"type"`
		Name          *string         `json:"name"`
		Amount        *string         `json:"amount"`
		DueDate       *string         `json:"due_date"`
		AccountID     *int64          `json:"account_id"`
		ToAccountID   json.RawMessage `json:"to_account_id"`
		CategoryID    json.RawMessage `json:"category_id"`
		Note          *string         `json:"note"`
		RepeatsMonths *int            `json:"repeats_months"`
		Active        *bool           `json:"active"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	ctx, up := c.r.Context(), c.h.upcoming
	var amount *int64
	if in.Amount != nil {
		n, err := c.amount(*in.Amount)
		if err != nil {
			return nil, err
		}
		amount = &n
	}
	var due *recurring.Date
	if in.DueDate != nil {
		var err error
		if due, err = dueDate(*in.DueDate); err != nil {
			return nil, err
		}
	}
	category, setCategory, err := optID(in.CategoryID, "category_id")
	if err != nil {
		return nil, err
	}
	switch in.Type {
	case "one_off":
		if in.RepeatsMonths != nil || in.Active != nil {
			return nil, toolErrorf("repeats_months and active are for recurring payments; delete the one-off and add a recurring one instead")
		}
		o, err := up.Store().OneOff(ctx, c.userID, in.ID)
		if err != nil {
			return nil, upcomingErr(err)
		}
		next := recurring.OneOffInput{Name: o.Name, Kind: o.Kind, Amount: o.Amount, DueDate: &o.DueDate, AccountID: o.AccountID,
			ToAccountID: o.ToAccountID, CategoryID: o.CategoryID, Note: o.Note}
		if in.Name != nil {
			next.Name = *in.Name
		}
		if amount != nil {
			next.Amount = *amount
		}
		if due != nil {
			next.DueDate = due
		}
		if in.AccountID != nil {
			next.AccountID = *in.AccountID
		}
		if to, set, err := optID(in.ToAccountID, "to_account_id"); err != nil {
			return nil, err
		} else if set {
			next.ToAccountID = to
		}
		if setCategory {
			next.CategoryID = category
		}
		if in.Note != nil {
			next.Note = *in.Note
		}
		checked, err := up.CheckOneOff(ctx, c.userID, next)
		if err != nil {
			return nil, upcomingErr(err)
		}
		checked.ID = o.ID
		if err := up.Store().UpdateOneOff(ctx, c.userID, checked); err != nil {
			return nil, upcomingErr(err)
		}
		return map[string]any{"id": o.ID, "type": "one_off", "updated": true}, nil
	case "recurring":
		if in.Note != nil {
			return nil, toolErrorf("note is for one-offs")
		}
		list, err := up.Store().List(ctx, c.userID)
		if err != nil {
			return nil, err
		}
		i := slices.IndexFunc(list, func(r recurring.Recurring) bool { return r.ID == in.ID })
		if i < 0 {
			return nil, toolErrorf("no such upcoming payment")
		}
		r := list[i]
		next := recurring.Input{Name: r.Name, Kind: r.Kind, Matches: r.Matches, Amount: r.Amount, Months: r.Months,
			StartDate: &r.StartDate, CategoryID: r.CategoryID, AccountID: r.AccountID, ToAccountID: r.ToAccountID, Active: &r.Active}
		if to, set, err := optID(in.ToAccountID, "to_account_id"); err != nil {
			return nil, err
		} else if set {
			next.ToAccountID = to
		}
		if in.Name != nil {
			next.Name = *in.Name
		}
		if amount != nil {
			next.Amount = *amount
		}
		if due != nil {
			next.StartDate = due
		}
		if in.AccountID != nil {
			next.AccountID = in.AccountID
		}
		if setCategory {
			next.CategoryID = category
		}
		if in.RepeatsMonths != nil {
			next.Months = *in.RepeatsMonths
		}
		if in.Active != nil {
			next.Active = in.Active
		}
		checked, err := up.Check(ctx, c.userID, next)
		if err != nil {
			return nil, upcomingErr(err)
		}
		checked.ID = r.ID
		if err := up.Store().Update(ctx, c.userID, checked); err != nil {
			return nil, upcomingErr(err)
		}
		return map[string]any{"id": r.ID, "type": "recurring", "updated": true}, nil
	}
	return nil, toolErrorf("type must be one_off or recurring")
}

func deleteUpcoming(c *call, args json.RawMessage) (any, error) {
	var in struct {
		ID   int64  `json:"id"`
		Type string `json:"type"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	ctx, st := c.r.Context(), c.h.upcoming.Store()
	var err error
	switch in.Type {
	case "one_off":
		err = st.DeleteOneOff(ctx, c.userID, in.ID)
	case "recurring":
		err = st.Delete(ctx, c.userID, in.ID)
	default:
		return nil, toolErrorf("type must be one_off or recurring")
	}
	if err != nil {
		return nil, upcomingErr(err)
	}
	return map[string]any{"deleted": in.ID, "type": in.Type}, nil
}

func findRecurring(c *call, args json.RawMessage) (any, error) {
	var in struct {
		TimeZone string `json:"time_zone"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	zone, err := zoneArg(in.TimeZone)
	if err != nil {
		return nil, err
	}
	o, err := c.h.upcoming.OverviewFor(c.r.Context(), c.userID, zone)
	if err != nil {
		return nil, err
	}
	paid, err := c.money(o.Month.Paid)
	if err != nil {
		return nil, err
	}
	toCome, _ := c.money(o.Month.Upcoming)
	found := []map[string]any{}
	for _, s := range o.Suggestions {
		amount, _ := c.money(s.Amount)
		found = append(found, map[string]any{"key": s.Key, "name": s.Name, "recurring_kind": s.Kind, "matches": s.Matches, "amount": amount, "repeats_months": s.Months,
			"due_date": s.StartDate.String(), "category_id": s.CategoryID, "account_id": s.AccountID, "times_paid": len(s.Payments)})
	}
	return map[string]any{"currency": c.currency, "found": found, "kept": len(o.Recurring), "this_month": map[string]string{"paid": paid, "to_come": toCome}}, nil
}

func dismissRecurring(c *call, args json.RawMessage) (any, error) {
	var in struct{ Key string }
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if in.Key = strings.TrimSpace(in.Key); in.Key == "" || len(in.Key) > 1000 {
		return nil, toolErrorf("give a key from find_recurring_payments")
	}
	if err := c.h.upcoming.Store().Dismiss(c.r.Context(), c.userID, in.Key); err != nil {
		return nil, err
	}
	return map[string]any{"dismissed": in.Key}, nil
}
