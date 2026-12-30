package mcp

import (
	"encoding/json"
	"errors"
	"fmt"
	"maps"
	"net/http"
	"slices"
	"sort"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/wallet"
)

// call is one tool call by a signed-in user.
type call struct {
	r        *http.Request
	h        *Handler
	userID   int64
	currency string
}

func (c *call) money(amount int64) (string, error) {
	if c.currency == "" {
		st, err := c.h.wallet.Settings(c.r.Context(), c.userID)
		if err != nil {
			return "", err
		}
		c.currency = st.Currency
	}
	return wallet.FormatMinor(amount, c.currency), nil
}

// toolError is a problem the model should see and can fix, e.g. a bad
// argument; other errors are logged and reported as internal.
type toolError struct{ msg string }

func (e *toolError) Error() string { return e.msg }

func toolErrorf(format string, args ...any) error { return &toolError{fmt.Sprintf(format, args...)} }

// walletErr turns the wallet store's expected errors into tool errors.
func walletErr(err error, what string) error {
	var inv *wallet.InvalidError
	switch {
	case errors.Is(err, db.ErrNotFound):
		return toolErrorf("no such %s", what)
	case errors.Is(err, wallet.ErrDuplicateName):
		return toolErrorf("there is already a %s with that name", what)
	case errors.As(err, &inv):
		return toolErrorf("%s", inv.Msg)
	}
	return err
}

var errBadID = errors.New("bad id")

func parseID(s string) (int64, error) {
	id, err := strconv.ParseInt(s, 10, 64)
	if err != nil || id <= 0 {
		return 0, errBadID
	}
	return id, nil
}

type tool struct {
	Name        string         `json:"name"`
	Title       string         `json:"title"`
	Description string         `json:"description"`
	InputSchema map[string]any `json:"inputSchema"`
	Annotations map[string]any `json:"annotations"`
	run         func(c *call, args json.RawMessage) (any, error)
}

// decode reads a tool's arguments into dst.
func decode(args json.RawMessage, dst any) error {
	if err := json.Unmarshal(args, dst); err != nil {
		return toolErrorf("bad arguments: %v", err)
	}
	return nil
}

func object(props map[string]any, required ...string) map[string]any {
	s := map[string]any{"type": "object", "properties": props, "additionalProperties": false}
	if len(required) > 0 {
		s["required"] = required
	}
	return s
}

var (
	readOnly = map[string]any{"readOnlyHint": true, "openWorldHint": false}
	changes  = map[string]any{"readOnlyHint": false, "destructiveHint": false, "idempotentHint": true, "openWorldHint": false}
	dateArg  = func(desc string) map[string]any {
		return map[string]any{"type": "string", "description": desc + " A date (2026-10-01, midnight UTC) or an RFC 3339 time with an offset (2026-10-01T00:00:00+09:00)."}
	}
	// periodArg is dateArg for a tool with a time_zone.
	periodArg = func(desc string) map[string]any {
		return map[string]any{"type": "string", "description": desc + " A date (2026-10-01, midnight in time_zone) or an RFC 3339 time with an offset (2026-10-01T00:00:00+09:00)."}
	}
	timeZoneArg  = map[string]any{"type": "string", "description": "IANA zone dates are in, e.g. Asia/Manila: give the user's. Default: UTC."}
	kindArg      = map[string]any{"type": "string", "enum": []string{"expense", "income"}}
	recordIDsArg = map[string]any{"type": "array", "items": map[string]any{"type": "integer"},
		"minItems": 1, "maxItems": maxRecordIDs, "description": fmt.Sprintf("1 to %d record IDs.", maxRecordIDs)}
)

// maxRecordIDs is the most records one call changes: a page of list_records.
const maxRecordIDs = 500

// recordIDs checks a tool's record IDs, dropping repeats.
func recordIDs(ids []int64) ([]int64, error) {
	slices.Sort(ids)
	ids = slices.Compact(ids)
	if len(ids) == 0 || len(ids) > maxRecordIDs {
		return nil, toolErrorf("give 1 to %d record_ids", maxRecordIDs)
	}
	return ids, nil
}

// zoneArg is the time_zone a tool counts days in, and reads plain dates in.
func zoneArg(name string) (*time.Location, error) {
	z, err := time.LoadLocation(name) // "" is UTC
	if err != nil || name == "Local" {
		return nil, toolErrorf("time_zone must be an IANA zone such as Asia/Manila")
	}
	return z, nil
}

// parseTime reads a time argument: an RFC 3339 time, or a date, which is
// that day's midnight in zone.
func parseTime(s, name string, zone *time.Location) (time.Time, error) {
	if s == "" {
		return time.Time{}, nil
	}
	if t, err := time.Parse(time.RFC3339, s); err == nil {
		return t, nil
	}
	if t, err := time.ParseInLocation(time.DateOnly, s, zone); err == nil {
		return t, nil
	}
	return time.Time{}, toolErrorf("%s must be a date like 2026-10-01 or an RFC 3339 time", name)
}

// toolList is every tool: these, then those for shops and payments to check
// (shops.go), how it's going (progress.go), investments (investments.go),
// goals (goals.go), upcoming payments (upcoming.go) and mail (email.go).
var toolList = slices.Concat(baseTools, shopTools, progressTools, investmentTools, goalTools, upcomingTools, emailTools)

var baseTools = []*tool{
	{
		Name:  "get_overview",
		Title: "Overview",
		Description: "Where the user stands, in one call: the currency, accounts with balances (an investment account's is what it's worth), the funds in them and categories, all with IDs; " +
			"net worth and what it changed by in 30 days; this month so far against what's usual; budgets; what's left until payday; goals and the savings plan; " +
			"payments due in the next two weeks; and what's waiting for the user (payments to check, possible duplicates, uncategorized records, subscriptions found).",
		InputSchema: object(map[string]any{"time_zone": timeZoneArg}),
		Annotations: readOnly,
		run:         overview,
	},
	{
		Name:        "list_records",
		Title:       "List records",
		Description: "Records (expenses, income, transfers), newest first, optionally filtered.",
		InputSchema: object(map[string]any{
			"from":          periodArg("Only records at or after this time."),
			"to":            periodArg("Only records before this time."),
			"time_zone":     timeZoneArg,
			"account_id":    map[string]any{"type": "integer"},
			"category_id":   map[string]any{"type": "integer"},
			"subcategories": map[string]any{"type": "boolean", "description": "With category_id: its subcategories' records too."},
			"uncategorized": map[string]any{"type": "boolean", "description": "Only records without a category."},
			"status":        map[string]any{"type": "string", "enum": []string{"confirmed", "review"}, "description": "review: payments waiting for the user to check them; they don't count in balances or spending yet."},
			"tag":           map[string]any{"type": "string", "description": "Only records with this tag."},
			"query":         map[string]any{"type": "string", "description": "Text to find in the payee or note."},
			"limit":         map[string]any{"type": "integer", "description": "At most this many (default 100, max 500)."},
		}),
		Annotations: readOnly,
		run:         listRecords,
	},
	{
		Name:  "create_record",
		Title: "Add a record",
		Description: "Record a new expense, income or transfer (account and category IDs from get_overview; " +
			"an expense needs an expense category, income an income category, and a transfer two accounts and no category). " +
			"It counts in balances and spending at once. Check list_records first so it isn't added twice, " +
			"and pass a client_id when retrying so a repeat call returns the same record instead of adding another.",
		InputSchema: object(map[string]any{
			"kind":          map[string]any{"type": "string", "enum": []string{"expense", "income", "transfer"}},
			"amount":        map[string]any{"type": "string", "description": "Above zero, a decimal amount in the user's currency, e.g. \"1200\"."},
			"account_id":    map[string]any{"type": "integer", "description": "For a transfer, the account it comes from."},
			"to_account_id": map[string]any{"type": "integer", "description": "Transfers only: the account it goes to."},
			"category_id":   map[string]any{"type": "integer", "description": "Optional (not for transfers)."},
			"occurred_at":   dateArg("When it happened. Default: now."),
			"payee":         map[string]any{"type": "string", "description": "Shop or person, at most 500 characters."},
			"note":          map[string]any{"type": "string", "description": "At most 500 characters."},
			"tags":          map[string]any{"type": "array", "items": map[string]any{"type": "string"}},
			"fund_id":       map[string]any{"type": "integer", "description": "Transfers into or out of an investment account: the fund it bought or sold (from get_overview, or add_fund). Without one it's cash in the account."},
			"units":         map[string]any{"type": "integer", "description": "With fund_id: how many units (口), if the broker's report says. Otherwise worked out from the fund's price."},
			"client_id":     map[string]any{"type": "string", "description": "Optional, at most 64 characters: names this record, so sending it again doesn't add it twice."},
		}, "kind", "amount", "account_id"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": false, "idempotentHint": false, "openWorldHint": false},
		run:         createRecord,
	},
	{
		Name:  "update_record",
		Title: "Edit a record",
		Description: "Correct one record (ID from list_records): its kind, amount, accounts, category, date, payee, note, tags, fund or units. " +
			"Give only what changes; category_id, to_account_id, fund_id or units null removes it, and tags replaces all of the record's tags.",
		InputSchema: object(map[string]any{
			"record_id":     map[string]any{"type": "integer"},
			"kind":          map[string]any{"type": "string", "enum": []string{"expense", "income", "transfer"}},
			"amount":        map[string]any{"type": "string", "description": "Above zero, a decimal amount in the user's currency."},
			"account_id":    map[string]any{"type": "integer"},
			"to_account_id": map[string]any{"type": []string{"integer", "null"}, "description": "Transfers only."},
			"category_id":   map[string]any{"type": []string{"integer", "null"}},
			"occurred_at":   dateArg("When it happened."),
			"payee":         map[string]any{"type": "string"},
			"note":          map[string]any{"type": "string"},
			"tags":          map[string]any{"type": "array", "items": map[string]any{"type": "string"}},
			"fund_id":       map[string]any{"type": []string{"integer", "null"}, "description": "What a transfer into or out of an investment account bought or sold."},
			"units":         map[string]any{"type": []string{"integer", "null"}, "description": "How many units (口) it was, from the broker's report. null: worked out from the fund's price."},
		}, "record_id"),
		Annotations: changes,
		run:         updateRecord,
	},
	{
		Name:  "income_and_spending",
		Title: "Income and spending",
		Description: "Confirmed income and expenses in a period (transfers count as neither): the totals, what's left (income minus spending), " +
			"and the totals per day. For spending per category, use spending_by_category.",
		InputSchema: object(map[string]any{
			"from":       periodArg("Start of the period."),
			"to":         periodArg("End of the period (not included)."),
			"time_zone":  timeZoneArg,
			"account_id": map[string]any{"type": "integer", "description": "Only this account. Default: all."},
		}, "from", "to"),
		Annotations: readOnly,
		run:         incomeAndSpending,
	},
	{
		Name:        "list_tags",
		Title:       "Tags",
		Description: "The tags on the user's records, the most used first, with how many records have each. Reuse these rather than adding near-duplicates.",
		InputSchema: object(map[string]any{}),
		Annotations: readOnly,
		run:         listTags,
	},
	{
		Name:        "create_account",
		Title:       "Create an account",
		Description: "Add an account (a wallet, bank account, card, investment account...). Check get_overview first so it isn't added twice, and ask the user before adding one.",
		InputSchema: object(map[string]any{
			"name":    map[string]any{"type": "string", "description": "1 to 60 characters."},
			"kind":    map[string]any{"type": "string", "enum": []string{"cash", "bank", "credit_card", "e_money", "savings", "investment", "other"}},
			"balance": map[string]any{"type": "string", "description": "What it holds now, a decimal amount in the user's currency (negative for a card's debt). Default: 0. Not for an investment account: add its funds with add_fund."},
		}, "name", "kind"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": false, "idempotentHint": false, "openWorldHint": false},
		run:         createAccount,
	},
	{
		Name:  "update_category",
		Title: "Update a category",
		Description: "Rename a category, give it another icon or colour, or move it (parent_id: put it under that main category of the same kind; null: make it a main category). " +
			"Its records stay with it. Give only what changes.",
		InputSchema: object(map[string]any{
			"category_id": map[string]any{"type": "integer"},
			"name":        map[string]any{"type": "string", "description": "1 to 60 characters."},
			"parent_id":   map[string]any{"type": []string{"integer", "null"}},
			"icon":        iconArg,
			"color":       colorArg,
		}, "category_id"),
		Annotations: changes,
		run:         updateCategory,
	},
	{
		Name:  "list_uncategorized_payees",
		Title: "Uncategorised records by payee",
		Description: "Confirmed records without a category, grouped by payee (or by note when there is no payee), most frequent first. " +
			"File them with categorize_payees.",
		InputSchema: object(map[string]any{
			"offset": map[string]any{"type": "integer", "description": "Skip this many payees."},
			"limit":  map[string]any{"type": "integer", "description": "At most this many payees (default 100, max 500)."},
		}),
		Annotations: readOnly,
		run:         uncategorized,
	},
	{
		Name:  "categorize_payees",
		Title: "Categorise payees",
		Description: "Give every uncategorised record of each payee a category, and remember it for the payee's future records. " +
			"Use the exact payee and kind from list_uncategorized_payees, and a category of the same kind.",
		InputSchema: object(map[string]any{
			"items": map[string]any{
				"type": "array",
				"items": object(map[string]any{
					"payee":       map[string]any{"type": "string"},
					"kind":        kindArg,
					"category_id": map[string]any{"type": "integer"},
				}, "payee", "kind", "category_id"),
			},
		}, "items"),
		Annotations: changes,
		run:         categorize,
	},
	{
		Name:        "set_record_category",
		Title:       "Set a record's category",
		Description: "Change one record's category. category_id null removes it. Transfers have no category.",
		InputSchema: object(map[string]any{
			"record_id":   map[string]any{"type": "integer"},
			"category_id": map[string]any{"type": []string{"integer", "null"}},
		}, "record_id", "category_id"),
		Annotations: changes,
		run:         setCategory,
	},
	{
		Name:  "reconcile_account",
		Title: "Reconcile an account's balance",
		Description: "Set an account's balance to what the user really has (e.g. the cash counted in their wallet), " +
			"by recording the difference as one expense (less than the app thought) or income (more), " +
			"in the given category or else the user's Other / Other income category. Nothing is recorded if the balance already matches.",
		InputSchema: object(map[string]any{
			"account_id":  map[string]any{"type": "integer"},
			"balance":     map[string]any{"type": "string", "description": "What the account holds, as a decimal amount in the user's currency, e.g. \"4200\"."},
			"category_id": map[string]any{"type": "integer", "description": "Optional category for the difference."},
		}, "account_id", "balance"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": false, "idempotentHint": false, "openWorldHint": false},
		run:         reconcileAccount,
	},
	{
		Name:  "set_record_account",
		Title: "Set a record's account",
		Description: "Move one record to another of the user's accounts (IDs from get_overview). " +
			"For a transfer, account_id is the account it comes from; to_account_id, if given, is the one it goes to, and must differ. " +
			"A payment read from a notification also teaches the app that its card belongs to the new account, so later payments by that card go there.",
		InputSchema: object(map[string]any{
			"record_id":     map[string]any{"type": "integer"},
			"account_id":    map[string]any{"type": "integer"},
			"to_account_id": map[string]any{"type": "integer", "description": "Transfers only."},
		}, "record_id", "account_id"),
		Annotations: changes,
		run:         setAccount,
	},
	{
		Name:  "create_category",
		Title: "Create a category",
		Description: "Add a category. Check get_overview first: reuse a fitting category rather than adding a near-duplicate. " +
			"With parent_id it is a subcategory of that main category (same kind; categories are one level deep).",
		InputSchema: object(map[string]any{
			"name":      map[string]any{"type": "string", "description": "1 to 60 characters."},
			"kind":      kindArg,
			"parent_id": map[string]any{"type": "integer", "description": "Optional: the main category to put it under."},
			"icon":      iconArg,
			"color":     colorArg,
		}, "name", "kind"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": false, "idempotentHint": false, "openWorldHint": false},
		run:         createCategory,
	},
	{
		Name:  "delete_category",
		Title: "Delete a category",
		Description: "Delete a category. Its records become uncategorised, its subcategories become main categories, and its budgets and remembered payees are deleted with it. " +
			"It can't be undone: ask the user first.",
		InputSchema: object(map[string]any{
			"category_id": map[string]any{"type": "integer"},
		}, "category_id"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": true, "idempotentHint": true, "openWorldHint": false},
		run:         deleteCategory,
	},
	{
		Name:  "edit_records",
		Title: "Edit many records",
		Description: "Make one change to many records at once (IDs from list_records): " +
			"categorize (to category_id, or none if null; only records of the category's kind change, never transfers), " +
			"move (to account_id; for a transfer, the account it comes from), " +
			"confirm (records awaiting review that have a category and are not flagged as duplicates), " +
			"tag or untag (add or take off tag). Says how many changed and how many were skipped.",
		InputSchema: object(map[string]any{
			"record_ids":  recordIDsArg,
			"action":      map[string]any{"type": "string", "enum": []string{"categorize", "move", "confirm", "tag", "untag"}},
			"category_id": map[string]any{"type": []string{"integer", "null"}, "description": "For categorize."},
			"account_id":  map[string]any{"type": "integer", "description": "For move."},
			"tag":         map[string]any{"type": "string", "description": "For tag and untag."},
		}, "record_ids", "action"),
		Annotations: changes,
		run:         editRecords,
	},
	{
		Name:  "delete_records",
		Title: "Delete records",
		Description: "Delete one or more records (IDs from list_records); they no longer count in balances or spending. " +
			"restore_records can undo it for a day. Ask the user first.",
		InputSchema: object(map[string]any{"record_ids": recordIDsArg}, "record_ids"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": true, "idempotentHint": true, "openWorldHint": false},
		run:         deleteRecords,
	},
	{
		Name:        "restore_records",
		Title:       "Restore deleted records",
		Description: "Put back records deleted in the last day, with the same IDs.",
		InputSchema: object(map[string]any{"record_ids": recordIDsArg}, "record_ids"),
		Annotations: changes,
		run:         restoreRecords,
	},
	{
		Name:  "update_account",
		Title: "Update an account",
		Description: "Rename an account, archive it (hidden from the app's lists, its records and balance are kept) or unarchive it, " +
			"or set its balance. Setting balance changes the account's starting balance without recording anything, " +
			"so its past balances move too; to record the difference as an expense or income instead, use reconcile_account. " +
			"Give only what changes.",
		InputSchema: object(map[string]any{
			"account_id": map[string]any{"type": "integer"},
			"name":       map[string]any{"type": "string", "description": "1 to 60 characters."},
			"archived":   map[string]any{"type": "boolean"},
			"balance":    map[string]any{"type": "string", "description": "What the account should hold now, as a decimal amount in the user's currency, e.g. \"4200\"."},
		}, "account_id"),
		Annotations: changes,
		run:         updateAccount,
	},
	{
		Name:  "delete_account",
		Title: "Delete an account",
		Description: "Delete an account that has no records or funds (IDs from get_overview). It can't be undone: ask the user first. " +
			"One with records can't be deleted: archive it with update_account.",
		InputSchema: object(map[string]any{"account_id": map[string]any{"type": "integer"}}, "account_id"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": true, "idempotentHint": true, "openWorldHint": false},
		run:         deleteAccount,
	},
	{
		Name:  "spending_by_category",
		Title: "Spending by category",
		Description: "Confirmed expenses in a period, summed by category, largest first. " +
			"A subcategory's row names its main category; a main category's own row leaves its subcategories out.",
		InputSchema: object(map[string]any{
			"from":      periodArg("Start of the period."),
			"to":        periodArg("End of the period (not included)."),
			"time_zone": timeZoneArg,
		}, "from", "to"),
		Annotations: readOnly,
		run:         spending,
	},
	{
		Name:  "list_budgets",
		Title: "Budgets",
		Description: "The user's monthly budgets with what's spent in a month (confirmed expenses; a category's budget counts its subcategories, " +
			"and one without a category counts all spending), and the months before it.",
		InputSchema: object(map[string]any{
			"month":     map[string]any{"type": "string", "description": "YYYY-MM. Default: this month."},
			"time_zone": map[string]any{"type": "string", "description": "IANA zone months are counted in, e.g. Asia/Manila. Default: UTC."},
			"months":    map[string]any{"type": "integer", "description": "How many months of history, this one included (1 to 12, default 1)."},
		}),
		Annotations: readOnly,
		run:         budgets,
	},
	{
		Name:  "create_budget",
		Title: "Create a budget",
		Description: "Add a monthly budget: a limit on one expense category's spending (its subcategories included), " +
			"or without category_id on all spending. Check list_budgets first, and ask the user before adding one.",
		InputSchema: object(map[string]any{
			"name":        map[string]any{"type": "string", "description": "1 to 60 characters."},
			"amount":      map[string]any{"type": "string", "description": "The monthly limit, a decimal amount in the user's currency, e.g. \"60000\"."},
			"category_id": map[string]any{"type": "integer", "description": "Optional: the expense category it limits. Left out: all spending."},
		}, "name", "amount"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": false, "idempotentHint": false, "openWorldHint": false},
		run:         createBudget,
	},
	{
		Name:  "update_budget",
		Title: "Update a budget",
		Description: "Change a budget's name, monthly limit or category (IDs from list_budgets). " +
			"Give only what changes; category_id null makes it a budget on all spending.",
		InputSchema: object(map[string]any{
			"budget_id":   map[string]any{"type": "integer"},
			"name":        map[string]any{"type": "string", "description": "1 to 60 characters."},
			"amount":      map[string]any{"type": "string", "description": "The monthly limit, a decimal amount in the user's currency."},
			"category_id": map[string]any{"type": []string{"integer", "null"}, "description": "The expense category it limits, or null for all spending."},
		}, "budget_id"),
		Annotations: changes,
		run:         updateBudget,
	},
	{
		Name:        "delete_budget",
		Title:       "Delete a budget",
		Description: "Delete a budget (IDs from list_budgets). Records aren't touched. It can't be undone: ask the user first.",
		InputSchema: object(map[string]any{"budget_id": map[string]any{"type": "integer"}}, "budget_id"),
		Annotations: map[string]any{"readOnlyHint": false, "destructiveHint": true, "idempotentHint": true, "openWorldHint": false},
		run:         deleteBudget,
	},
}

// readOnly reports whether a tool only reads (its readOnlyHint).
func (t *tool) readOnly() bool {
	ro, _ := t.Annotations["readOnlyHint"].(bool)
	return ro
}

// readTools is what a read-only connection sees.
var readTools = func() []*tool {
	var out []*tool
	for _, t := range toolList {
		if t.readOnly() {
			out = append(out, t)
		}
	}
	return out
}()

var tools = func() map[string]*tool {
	m := map[string]*tool{}
	for _, t := range toolList {
		m[t.Name] = t
	}
	return m
}()

// ---------- The tools ----------

type outAccount struct {
	ID       int64  `json:"id"`
	Name     string `json:"name"`
	Kind     string `json:"kind"`
	Balance  string `json:"balance"`
	Archived bool   `json:"archived"`
}

type outCategory struct {
	ID   int64  `json:"id"`
	Name string `json:"name"`
	Kind string `json:"kind"`
	// ParentID: the main category a subcategory is under.
	ParentID *int64 `json:"parent_id,omitempty"`
}

func overview(c *call, args json.RawMessage) (any, error) {
	zone, err := zoneOnly(args)
	if err != nil {
		return nil, err
	}
	ctx := c.r.Context()
	o, err := c.h.wallet.Overview(ctx, c.userID)
	if err != nil {
		return nil, err
	}
	c.currency = o.Settings.Currency
	groups, err := c.h.wallet.UncategorizedGroups(ctx, c.userID)
	if err != nil {
		return nil, err
	}
	uncategorized := 0
	for _, g := range groups {
		uncategorized += g.Count
	}
	accounts := []outAccount{}
	for _, a := range o.Accounts {
		bal, _ := c.money(a.Balance)
		accounts = append(accounts, outAccount{a.ID, a.Name, a.Kind, bal, a.Archived})
	}
	funds := []outFund{}
	for _, f := range o.Funds {
		funds = append(funds, c.fund(f))
	}
	cats := []outCategory{}
	for _, cat := range o.Categories {
		cats = append(cats, outCategory{cat.ID, cat.Name, cat.Kind, cat.ParentID})
	}
	duplicates, err := c.h.wallet.SetAsideCount(ctx, c.userID)
	if err != nil {
		return nil, err
	}
	out, err := c.standing(zone)
	if err != nil {
		return nil, err
	}
	maps.Copy(out, map[string]any{
		"currency": o.Settings.Currency, "accounts": accounts, "funds": funds, "categories": cats,
		"records_to_review": o.ReviewCount, "duplicates_set_aside": duplicates, "uncategorized_records": uncategorized,
	})
	return out, nil
}

type outRecord struct {
	ID         int64  `json:"id"`
	OccurredAt string `json:"occurred_at"`
	Kind       string `json:"kind"`
	Amount     string `json:"amount"`
	Account    string `json:"account"`
	ToAccount  string `json:"to_account,omitempty"`
	CategoryID *int64 `json:"category_id"`
	Category   string `json:"category,omitempty"`
	Payee      string `json:"payee"`
	Note       string `json:"note"`
	Status     string `json:"status"`
	// Source is how the record was made: manual, import or notification.
	Source string   `json:"source"`
	Tags   []string `json:"tags,omitempty"`
	FundID *int64   `json:"fund_id,omitempty"`
	Units  *int64   `json:"units,omitempty"`
}

func listRecords(c *call, args json.RawMessage) (any, error) {
	var in struct {
		From, To      string
		TimeZone      string `json:"time_zone"`
		AccountID     int64  `json:"account_id"`
		CategoryID    int64  `json:"category_id"`
		Subcategories bool
		Uncategorized bool
		Status        string
		Tag           string
		Query         string
		Limit         int
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	zone, err := zoneArg(in.TimeZone)
	if err != nil {
		return nil, err
	}
	f := wallet.Filter{AccountID: in.AccountID, CategoryID: in.CategoryID, WithSubcategories: in.Subcategories, Uncategorized: in.Uncategorized,
		Status: in.Status, Tag: in.Tag, Query: in.Query}
	if f.Status != "" && f.Status != "confirmed" && f.Status != "review" {
		return nil, toolErrorf("status must be confirmed or review")
	}
	if f.From, err = parseTime(in.From, "from", zone); err != nil {
		return nil, err
	}
	if f.To, err = parseTime(in.To, "to", zone); err != nil {
		return nil, err
	}
	ctx := c.r.Context()
	list, err := c.h.wallet.List(ctx, c.userID, f)
	if err != nil {
		return nil, err
	}
	limit := in.Limit
	if limit <= 0 {
		limit = 100
	}
	limit = min(limit, 500)
	truncated := len(list) > limit
	list = list[:min(limit, len(list))]

	name, err := c.names()
	if err != nil {
		return nil, err
	}
	out := []outRecord{}
	for _, t := range list {
		out = append(out, name.record(c, t))
	}
	return map[string]any{"currency": c.currency, "records": out, "truncated": truncated}, nil
}

// names are what the user's accounts and categories are called.
type names struct{ accounts, categories map[int64]string }

// names reads them, and the currency.
func (c *call) names() (names, error) {
	o, err := c.h.wallet.Overview(c.r.Context(), c.userID)
	if err != nil {
		return names{}, err
	}
	c.currency = o.Settings.Currency
	n := names{map[int64]string{}, map[int64]string{}}
	for _, a := range o.Accounts {
		n.accounts[a.ID] = a.Name
	}
	for _, cat := range o.Categories {
		n.categories[cat.ID] = cat.Name
	}
	return n, nil
}

// record is a record as the tools answer it.
func (n names) record(c *call, t wallet.Transaction) outRecord {
	amount, _ := c.money(t.Amount)
	rec := outRecord{ID: t.ID, OccurredAt: t.OccurredAt.Format(time.RFC3339), Kind: t.Kind, Amount: amount,
		Account: n.accounts[t.AccountID], CategoryID: t.CategoryID, Payee: t.Payee, Note: t.Note, Status: t.Status, Source: t.Source, Tags: t.Tags, FundID: t.FundID, Units: t.Units}
	if t.ToAccountID != nil {
		rec.ToAccount = n.accounts[*t.ToAccountID]
	}
	if t.CategoryID != nil {
		rec.Category = n.categories[*t.CategoryID]
	}
	return rec
}

func uncategorized(c *call, args json.RawMessage) (any, error) {
	var in struct{ Offset, Limit int }
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	groups, err := c.h.wallet.UncategorizedGroups(c.r.Context(), c.userID)
	if err != nil {
		return nil, err
	}
	limit := in.Limit
	if limit <= 0 {
		limit = 100
	}
	limit = min(limit, 500)
	groups = groups[min(max(in.Offset, 0), len(groups)):]
	remaining := max(len(groups)-limit, 0)
	groups = groups[:min(limit, len(groups))]
	type payee struct {
		Payee   string `json:"payee"`
		Kind    string `json:"kind"`
		Records int    `json:"records"`
		Total   string `json:"total"`
		Note    string `json:"note,omitempty"`
	}
	out := []payee{}
	for _, g := range groups {
		total, err := c.money(g.Total)
		if err != nil {
			return nil, err
		}
		out = append(out, payee{g.Payee, g.Kind, g.Count, total, g.Note})
	}
	return map[string]any{"currency": c.currency, "payees": out, "remaining": remaining}, nil
}

func categorize(c *call, args json.RawMessage) (any, error) {
	var in struct {
		Items []wallet.PayeeCategory `json:"items"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	n, err := c.h.wallet.Categorize(c.r.Context(), c.userID, in.Items)
	if err != nil {
		return nil, walletErr(err, "category")
	}
	return map[string]int{"updated_records": n}, nil
}

func setCategory(c *call, args json.RawMessage) (any, error) {
	var in struct {
		RecordID   int64  `json:"record_id"`
		CategoryID *int64 `json:"category_id"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	t, err := c.h.wallet.SetCategory(c.r.Context(), c.userID, in.RecordID, in.CategoryID)
	if err != nil {
		return nil, walletErr(err, "record")
	}
	return map[string]any{"id": t.ID, "category_id": t.CategoryID}, nil
}

func setAccount(c *call, args json.RawMessage) (any, error) {
	var in struct {
		RecordID    int64  `json:"record_id"`
		AccountID   int64  `json:"account_id"`
		ToAccountID *int64 `json:"to_account_id"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	t, err := c.h.wallet.SetAccount(c.r.Context(), c.userID, in.RecordID, in.AccountID, in.ToAccountID)
	if err != nil {
		return nil, walletErr(err, "record")
	}
	return map[string]any{"id": t.ID, "account_id": t.AccountID, "to_account_id": t.ToAccountID}, nil
}

func createRecord(c *call, args json.RawMessage) (any, error) {
	var in struct {
		Kind        string   `json:"kind"`
		Amount      string   `json:"amount"`
		AccountID   int64    `json:"account_id"`
		ToAccountID *int64   `json:"to_account_id"`
		CategoryID  *int64   `json:"category_id"`
		OccurredAt  string   `json:"occurred_at"`
		Payee       string   `json:"payee"`
		Note        string   `json:"note"`
		Tags        []string `json:"tags"`
		ClientID    string   `json:"client_id"`
		FundID      *int64   `json:"fund_id"`
		Units       *int64   `json:"units"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if _, err := c.money(0); err != nil { // loads the currency
		return nil, err
	}
	amount, ok := wallet.ParseMinor(in.Amount, c.currency)
	if !ok {
		return nil, toolErrorf("amount must be a decimal amount in %s, e.g. 1200", c.currency)
	}
	at, err := parseTime(in.OccurredAt, "occurred_at", time.UTC)
	if err != nil {
		return nil, err
	}
	if at.IsZero() {
		at = time.Now()
	}
	t, err := wallet.CheckNew(wallet.Transaction{
		Kind: in.Kind, Amount: amount, AccountID: in.AccountID, ToAccountID: in.ToAccountID,
		CategoryID: in.CategoryID, OccurredAt: at, Payee: in.Payee, Note: in.Note,
		Tags: in.Tags, ClientID: in.ClientID, Status: "confirmed", FundID: in.FundID, Units: in.Units,
	})
	if err != nil {
		return nil, walletErr(err, "record")
	}
	t, err = c.h.wallet.Create(c.r.Context(), c.userID, t)
	if err != nil {
		return nil, walletErr(err, "record")
	}
	return c.record(t), nil
}

// optID reads an argument that may be an ID, null (clear it) or left out
// (keep it): set is false when it was left out.
func optID(raw json.RawMessage, name string) (id *int64, set bool, err error) {
	if len(raw) == 0 {
		return nil, false, nil
	}
	if string(raw) == "null" {
		return nil, true, nil
	}
	var n int64
	if json.Unmarshal(raw, &n) != nil || n <= 0 {
		return nil, false, toolErrorf("%s must be an ID or null", name)
	}
	return &n, true, nil
}

func updateRecord(c *call, args json.RawMessage) (any, error) {
	var in struct {
		RecordID    int64           `json:"record_id"`
		Kind        *string         `json:"kind"`
		Amount      *string         `json:"amount"`
		AccountID   *int64          `json:"account_id"`
		ToAccountID json.RawMessage `json:"to_account_id"`
		CategoryID  json.RawMessage `json:"category_id"`
		OccurredAt  *string         `json:"occurred_at"`
		Payee       *string         `json:"payee"`
		Note        *string         `json:"note"`
		Tags        []string        `json:"tags"`
		FundID      json.RawMessage `json:"fund_id"`
		Units       json.RawMessage `json:"units"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	ctx := c.r.Context()
	t, err := c.h.wallet.Get(ctx, c.userID, in.RecordID)
	if err != nil {
		return nil, walletErr(err, "record")
	}
	if in.Kind != nil {
		t.Kind = *in.Kind
	}
	if in.Amount != nil {
		if _, err := c.money(0); err != nil { // loads the currency
			return nil, err
		}
		var ok bool
		if t.Amount, ok = wallet.ParseMinor(*in.Amount, c.currency); !ok {
			return nil, toolErrorf("amount must be a decimal amount in %s, e.g. 1200", c.currency)
		}
	}
	if in.AccountID != nil {
		t.AccountID = *in.AccountID
	}
	if id, set, err := optID(in.ToAccountID, "to_account_id"); err != nil {
		return nil, err
	} else if set {
		t.ToAccountID = id
	}
	if id, set, err := optID(in.CategoryID, "category_id"); err != nil {
		return nil, err
	} else if set {
		t.CategoryID = id
	}
	if in.OccurredAt != nil {
		if t.OccurredAt, err = parseTime(*in.OccurredAt, "occurred_at", time.UTC); err != nil {
			return nil, err
		}
	}
	if in.Payee != nil {
		t.Payee = *in.Payee
	}
	if in.Note != nil {
		t.Note = *in.Note
	}
	t.Tags = in.Tags // nil keeps the record's tags
	fund, setFund, err := optID(in.FundID, "fund_id")
	if err != nil {
		return nil, err
	}
	units, setUnits, err := optID(in.Units, "units")
	if err != nil {
		return nil, err
	}
	switch {
	case setFund:
		t.FundID, t.Units = fund, units
	case setUnits:
		t.Units = units
	default:
		t.KeepFund = true
	}
	id := t.ID
	if t, err = wallet.CheckNew(t); err != nil {
		return nil, walletErr(err, "record")
	}
	t.ID = id
	if t, err = c.h.wallet.Update(ctx, c.userID, t, true); err != nil {
		return nil, walletErr(err, "record")
	}
	return c.record(t), nil
}

// record is a record as create_record and update_record answer it.
func (c *call) record(t wallet.Transaction) map[string]any {
	amount, _ := c.money(t.Amount)
	tags := t.Tags
	if tags == nil {
		tags = []string{}
	}
	return map[string]any{
		"id": t.ID, "kind": t.Kind, "amount": amount, "account_id": t.AccountID, "to_account_id": t.ToAccountID,
		"category_id": t.CategoryID, "occurred_at": t.OccurredAt.Format(time.RFC3339),
		"payee": t.Payee, "note": t.Note, "status": t.Status, "tags": tags, "fund_id": t.FundID, "units": t.Units,
	}
}

func incomeAndSpending(c *call, args json.RawMessage) (any, error) {
	var in struct {
		From, To  string
		TimeZone  string `json:"time_zone"`
		AccountID int64  `json:"account_id"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	zone, err := zoneArg(in.TimeZone)
	if err != nil {
		return nil, err
	}
	from, err := parseTime(in.From, "from", zone)
	if err != nil {
		return nil, err
	}
	to, err := parseTime(in.To, "to", zone)
	if err != nil {
		return nil, err
	}
	if from.IsZero() || to.IsZero() || !to.After(from) {
		return nil, toolErrorf("give a from and a later to")
	}
	if to.Sub(from) > 20*366*24*time.Hour {
		return nil, toolErrorf("the period can be at most 20 years")
	}
	st, err := c.h.wallet.Stats(c.r.Context(), c.userID, from, to, zone.String(), in.AccountID)
	if err != nil {
		return nil, walletErr(err, "account")
	}
	spent, err := c.money(st.Spent)
	if err != nil {
		return nil, err
	}
	income, _ := c.money(st.Income)
	left, _ := c.money(st.Income - st.Spent)
	type day struct {
		Day    string `json:"day"`
		Spent  string `json:"spent"`
		Income string `json:"income"`
	}
	days := []day{}
	for _, d := range st.Days {
		s, _ := c.money(d.Spent)
		i, _ := c.money(d.Income)
		days = append(days, day{d.Day, s, i})
	}
	return map[string]any{"currency": c.currency, "spent": spent, "income": income, "left": left, "days": days}, nil
}

func listTags(c *call, _ json.RawMessage) (any, error) {
	tags, err := c.h.wallet.Tags(c.r.Context(), c.userID)
	if err != nil {
		return nil, err
	}
	return map[string]any{"tags": tags}, nil
}

func createAccount(c *call, args json.RawMessage) (any, error) {
	var in struct {
		Name, Kind string
		Balance    string
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	name := strings.TrimSpace(in.Name)
	if name == "" || utf8.RuneCountInString(name) > 60 {
		return nil, toolErrorf("an account name must be 1 to 60 characters")
	}
	if !slices.Contains([]string{"cash", "bank", "credit_card", "e_money", "savings", "investment", "other"}, in.Kind) {
		return nil, toolErrorf("kind must be cash, bank, credit_card, e_money, savings, investment or other")
	}
	if _, err := c.money(0); err != nil { // loads the currency
		return nil, err
	}
	var balance int64
	if in.Balance != "" {
		var ok bool
		if balance, ok = wallet.ParseMinor(in.Balance, c.currency); !ok {
			return nil, toolErrorf("balance must be a decimal amount in %s, e.g. 4200", c.currency)
		}
	}
	ctx := c.r.Context()
	a, err := c.h.wallet.CreateAccount(ctx, c.userID, wallet.Account{Name: name, Kind: in.Kind, Color: "#2f5d50"})
	if err != nil {
		return nil, walletErr(err, "account")
	}
	if balance != 0 {
		// A new account has no records, so its balance is its starting balance.
		if a, err = c.h.wallet.SetBalance(ctx, c.userID, a.ID, balance); err != nil {
			return nil, walletErr(err, "account")
		}
	}
	bal, _ := c.money(a.Balance)
	return outAccount{a.ID, a.Name, a.Kind, bal, a.Archived}, nil
}

func updateCategory(c *call, args json.RawMessage) (any, error) {
	var in struct {
		CategoryID int64           `json:"category_id"`
		Name       *string         `json:"name"`
		ParentID   json.RawMessage `json:"parent_id"`
		look
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	parent, move, err := optID(in.ParentID, "parent_id")
	if err != nil {
		return nil, err
	}
	if in.Name == nil && !move && in.look == (look{}) {
		return nil, toolErrorf("give a name, parent_id, icon or color to change")
	}
	ctx := c.r.Context()
	cats, err := c.h.wallet.Categories(ctx, c.userID)
	if err != nil {
		return nil, err
	}
	i := slices.IndexFunc(cats, func(cat wallet.Category) bool { return cat.ID == in.CategoryID })
	if i < 0 {
		return nil, toolErrorf("no such category")
	}
	cat := cats[i]
	if in.Name != nil {
		cat.Name = strings.TrimSpace(*in.Name)
		if cat.Name == "" || utf8.RuneCountInString(cat.Name) > 60 {
			return nil, toolErrorf("a category name must be 1 to 60 characters")
		}
	}
	if move {
		cat.ParentID = parent
	}
	if err := in.look.on(&cat.Icon, &cat.Color); err != nil {
		return nil, err
	}
	if cat, err = c.h.wallet.UpdateCategory(ctx, c.userID, cat, move); err != nil {
		return nil, walletErr(err, "category")
	}
	return outCategory{cat.ID, cat.Name, cat.Kind, cat.ParentID}, nil
}

func reconcileAccount(c *call, args json.RawMessage) (any, error) {
	var in struct {
		AccountID  int64  `json:"account_id"`
		Balance    string `json:"balance"`
		CategoryID *int64 `json:"category_id"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if _, err := c.money(0); err != nil { // loads the currency
		return nil, err
	}
	balance, ok := wallet.ParseMinor(in.Balance, c.currency)
	if !ok {
		return nil, toolErrorf("balance must be a decimal amount in %s, e.g. 4200", c.currency)
	}
	t, err := c.h.wallet.Reconcile(c.r.Context(), c.userID, in.AccountID, balance, in.CategoryID, time.Now())
	if err != nil {
		return nil, walletErr(err, "account")
	}
	if t == nil {
		return map[string]any{"recorded": false, "message": "The balance already matches; nothing was recorded."}, nil
	}
	amount, _ := c.money(t.Amount)
	return map[string]any{"recorded": true, "id": t.ID, "kind": t.Kind, "amount": amount, "category_id": t.CategoryID}, nil
}

func createCategory(c *call, args json.RawMessage) (any, error) {
	var in struct {
		Name, Kind string
		ParentID   *int64 `json:"parent_id"`
		look
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	name := strings.TrimSpace(in.Name)
	if name == "" || utf8.RuneCountInString(name) > 60 {
		return nil, toolErrorf("a category name must be 1 to 60 characters")
	}
	if in.Kind != "expense" && in.Kind != "income" {
		return nil, toolErrorf("kind must be expense or income")
	}
	cat := wallet.Category{Name: name, Kind: in.Kind, Color: "#66706b", ParentID: in.ParentID}
	if err := in.look.on(&cat.Icon, &cat.Color); err != nil {
		return nil, err
	}
	cat, err := c.h.wallet.CreateCategory(c.r.Context(), c.userID, cat)
	if err != nil {
		return nil, walletErr(err, "category")
	}
	return outCategory{cat.ID, cat.Name, cat.Kind, cat.ParentID}, nil
}

func deleteCategory(c *call, args json.RawMessage) (any, error) {
	var in struct {
		CategoryID int64 `json:"category_id"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if err := c.h.wallet.DeleteCategory(c.r.Context(), c.userID, in.CategoryID); err != nil {
		return nil, walletErr(err, "category")
	}
	return map[string]any{"deleted_category_id": in.CategoryID}, nil
}

func editRecords(c *call, args json.RawMessage) (any, error) {
	var in struct {
		RecordIDs  []int64 `json:"record_ids"`
		Action     string  `json:"action"`
		CategoryID *int64  `json:"category_id"`
		AccountID  int64   `json:"account_id"`
		Tag        string  `json:"tag"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	ids, err := recordIDs(in.RecordIDs)
	if err != nil {
		return nil, err
	}
	ctx, w := c.r.Context(), c.h.wallet
	var n int
	switch in.Action {
	case "categorize":
		n, err = w.BulkCategorize(ctx, c.userID, ids, in.CategoryID)
	case "move":
		n, err = w.BulkMove(ctx, c.userID, ids, in.AccountID)
	case "confirm":
		n, err = w.BulkConfirm(ctx, c.userID, ids)
	case "tag", "untag":
		tag, terr := wallet.CleanTag(in.Tag)
		if terr != nil {
			return nil, walletErr(terr, "tag")
		}
		if in.Action == "tag" {
			n, err = w.BulkTag(ctx, c.userID, ids, tag)
		} else {
			n, err = w.BulkUntag(ctx, c.userID, ids, tag)
		}
	default:
		return nil, toolErrorf("action must be categorize, move, confirm, tag or untag")
	}
	if err != nil {
		return nil, walletErr(err, "record")
	}
	return map[string]int{"changed": n, "skipped": len(ids) - n}, nil
}

func deleteRecords(c *call, args json.RawMessage) (any, error) {
	var in struct {
		RecordIDs []int64 `json:"record_ids"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	ids, err := recordIDs(in.RecordIDs)
	if err != nil {
		return nil, err
	}
	n, err := c.h.wallet.BulkDelete(c.r.Context(), c.userID, ids)
	if err != nil {
		return nil, err
	}
	return map[string]int{"deleted": n, "not_found": len(ids) - n}, nil
}

func restoreRecords(c *call, args json.RawMessage) (any, error) {
	var in struct {
		RecordIDs []int64 `json:"record_ids"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	ids, err := recordIDs(in.RecordIDs)
	if err != nil {
		return nil, err
	}
	n, err := c.h.wallet.Restore(c.r.Context(), c.userID, ids)
	if err != nil {
		return nil, err
	}
	return map[string]int{"restored": n, "not_restored": len(ids) - n}, nil
}

func deleteAccount(c *call, args json.RawMessage) (any, error) {
	var in struct {
		AccountID int64 `json:"account_id"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	// The app deletes an account's records with it, after showing what goes;
	// here nothing that can't be brought back does.
	ctx := c.r.Context()
	records, err := c.h.wallet.List(ctx, c.userID, wallet.Filter{AccountID: in.AccountID})
	if err != nil {
		return nil, err
	}
	funds, err := c.h.wallet.Funds(ctx, c.userID)
	if err != nil {
		return nil, err
	}
	if len(records) > 0 || slices.ContainsFunc(funds, func(f wallet.Fund) bool { return f.AccountID == in.AccountID }) {
		return nil, toolErrorf("that account has records or funds: archive it instead, or the user can delete it with everything in it in the app")
	}
	if err := c.h.wallet.DeleteAccount(c.r.Context(), c.userID, in.AccountID); err != nil {
		return nil, walletErr(err, "account")
	}
	return map[string]any{"deleted_account_id": in.AccountID}, nil
}

func updateAccount(c *call, args json.RawMessage) (any, error) {
	var in struct {
		AccountID int64   `json:"account_id"`
		Name      *string `json:"name"`
		Archived  *bool   `json:"archived"`
		Balance   *string `json:"balance"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if in.Name == nil && in.Archived == nil && in.Balance == nil {
		return nil, toolErrorf("give a name, archived or balance to change")
	}
	var balance int64
	if in.Balance != nil {
		if _, err := c.money(0); err != nil { // loads the currency
			return nil, err
		}
		var ok bool
		if balance, ok = wallet.ParseMinor(*in.Balance, c.currency); !ok {
			return nil, toolErrorf("balance must be a decimal amount in %s, e.g. 4200", c.currency)
		}
	}
	ctx := c.r.Context()
	accounts, err := c.h.wallet.Accounts(ctx, c.userID)
	if err != nil {
		return nil, err
	}
	i := slices.IndexFunc(accounts, func(a wallet.Account) bool { return a.ID == in.AccountID })
	if i < 0 {
		return nil, toolErrorf("no such account")
	}
	a := accounts[i]
	if in.Name != nil || in.Archived != nil {
		if in.Name != nil {
			a.Name = strings.TrimSpace(*in.Name)
			if a.Name == "" || utf8.RuneCountInString(a.Name) > 60 {
				return nil, toolErrorf("an account name must be 1 to 60 characters")
			}
		}
		if in.Archived != nil {
			a.Archived = *in.Archived
		}
		if a, err = c.h.wallet.UpdateAccount(ctx, c.userID, a); err != nil {
			return nil, walletErr(err, "account")
		}
	}
	if in.Balance != nil {
		if a, err = c.h.wallet.SetBalance(ctx, c.userID, a.ID, balance); err != nil {
			return nil, walletErr(err, "account")
		}
	}
	bal, err := c.money(a.Balance)
	if err != nil {
		return nil, err
	}
	return outAccount{a.ID, a.Name, a.Kind, bal, a.Archived}, nil
}

func spending(c *call, args json.RawMessage) (any, error) {
	var in struct {
		From, To string
		TimeZone string `json:"time_zone"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	zone, err := zoneArg(in.TimeZone)
	if err != nil {
		return nil, err
	}
	from, err := parseTime(in.From, "from", zone)
	if err != nil {
		return nil, err
	}
	to, err := parseTime(in.To, "to", zone)
	if err != nil {
		return nil, err
	}
	if from.IsZero() || to.IsZero() || !to.After(from) {
		return nil, toolErrorf("give a from and a later to")
	}
	ctx := c.r.Context()
	sums, err := c.h.wallet.Spending(ctx, c.userID, from, to)
	if err != nil {
		return nil, err
	}
	cats, err := c.h.wallet.Categories(ctx, c.userID)
	if err != nil {
		return nil, err
	}
	names := map[int64]string{0: "(no category)"}
	parents := map[int64]int64{}
	for _, cat := range cats {
		names[cat.ID] = cat.Name
		if cat.ParentID != nil {
			parents[cat.ID] = *cat.ParentID
		}
	}
	type row struct {
		CategoryID int64  `json:"category_id"`
		Category   string `json:"category"`
		Parent     string `json:"main_category,omitempty"`
		Amount     string `json:"amount"`
		minor      int64
	}
	rows := []row{}
	var total int64
	for id, sum := range sums {
		total += sum
		r := row{CategoryID: id, Category: names[id], minor: sum}
		if p, ok := parents[id]; ok {
			r.Parent = names[p]
		}
		rows = append(rows, r)
	}
	sort.Slice(rows, func(i, j int) bool { return rows[i].minor > rows[j].minor })
	for i := range rows {
		if rows[i].Amount, err = c.money(rows[i].minor); err != nil {
			return nil, err
		}
	}
	totalText, err := c.money(total)
	if err != nil {
		return nil, err
	}
	return map[string]any{"currency": c.currency, "total": totalText, "categories": rows}, nil
}

// budgets is list_budgets: each budget's limit and spending per month,
// counted the way the app's Budgets page counts them.
func budgets(c *call, args json.RawMessage) (any, error) {
	var in struct {
		Month    string `json:"month"`
		TimeZone string `json:"time_zone"`
		Months   int    `json:"months"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	zone := time.UTC
	if in.TimeZone != "" {
		z, err := time.LoadLocation(in.TimeZone)
		if err != nil {
			return nil, toolErrorf("time_zone must be an IANA zone such as Asia/Manila")
		}
		zone = z
	}
	now := time.Now().In(zone)
	month := time.Date(now.Year(), now.Month(), 1, 0, 0, 0, 0, zone)
	if in.Month != "" {
		m, err := time.ParseInLocation("2006-01", in.Month, zone)
		if err != nil {
			return nil, toolErrorf("month must look like 2026-11")
		}
		month = m
	}
	if in.Months == 0 {
		in.Months = 1
	}
	if in.Months < 1 || in.Months > 12 {
		return nil, toolErrorf("months must be 1 to 12")
	}
	ctx := c.r.Context()
	list, err := c.h.wallet.Budgets(ctx, c.userID)
	if err != nil {
		return nil, err
	}
	cats, err := c.h.wallet.Categories(ctx, c.userID)
	if err != nil {
		return nil, err
	}
	names := map[int64]string{}
	parent := map[int64]int64{}
	for _, cat := range cats {
		names[cat.ID] = cat.Name
		if cat.ParentID != nil {
			parent[cat.ID] = *cat.ParentID
		}
	}
	// counts says whether spending in category cat (0: none) falls under b.
	counts := func(b wallet.Budget, cat int64) bool {
		return b.CategoryID == nil || cat != 0 && (cat == *b.CategoryID || parent[cat] == *b.CategoryID)
	}

	type outMonth struct {
		Month string `json:"month"`
		Spent string `json:"spent"`
	}
	type outBudget struct {
		ID         int64      `json:"id"`
		Name       string     `json:"name"`
		CategoryID *int64     `json:"category_id"`
		Category   string     `json:"category,omitempty"`
		Limit      string     `json:"limit"`
		Spent      string     `json:"spent"`
		History    []outMonth `json:"history"`
	}
	out := make([]outBudget, len(list))
	for i, b := range list {
		limit, err := c.money(b.Amount)
		if err != nil {
			return nil, err
		}
		out[i] = outBudget{ID: b.ID, Name: b.Name, CategoryID: b.CategoryID, Limit: limit, History: []outMonth{}}
		if b.CategoryID != nil {
			out[i].Category = names[*b.CategoryID]
		}
	}
	// Oldest month first; the last is the one asked for.
	for k := in.Months - 1; k >= 0; k-- {
		from := month.AddDate(0, -k, 0)
		sums, err := c.h.wallet.Spending(ctx, c.userID, from, from.AddDate(0, 1, 0))
		if err != nil {
			return nil, err
		}
		for i, b := range list {
			var spent int64
			for cat, sum := range sums {
				if counts(b, cat) {
					spent += sum
				}
			}
			s, err := c.money(spent)
			if err != nil {
				return nil, err
			}
			out[i].History = append(out[i].History, outMonth{Month: from.Format("2006-01"), Spent: s})
			if k == 0 {
				out[i].Spent = s
			}
		}
	}
	if _, err := c.money(0); err != nil { // loads the currency for an empty list too
		return nil, err
	}
	return map[string]any{"currency": c.currency, "month": month.Format("2006-01"), "budgets": out}, nil
}

// budgetLimit is a budget's monthly limit from a decimal amount.
func (c *call) budgetLimit(s string) (int64, error) {
	if _, err := c.money(0); err != nil { // loads the currency
		return 0, err
	}
	n, ok := wallet.ParseMinor(s, c.currency)
	if !ok || n <= 0 {
		return 0, toolErrorf("amount must be a decimal amount above zero in %s, e.g. 60000", c.currency)
	}
	return n, nil
}

// budgetName checks a budget's name.
func budgetName(s string) (string, error) {
	s = strings.TrimSpace(s)
	if s == "" || utf8.RuneCountInString(s) > 60 {
		return "", toolErrorf("a budget name must be 1 to 60 characters")
	}
	return s, nil
}

// outBudget is a budget as the tools show it.
type outBudget struct {
	ID         int64  `json:"id"`
	Name       string `json:"name"`
	CategoryID *int64 `json:"category_id"`
	Limit      string `json:"limit"`
}

func (c *call) outBudget(b wallet.Budget) (any, error) {
	limit, err := c.money(b.Amount)
	if err != nil {
		return nil, err
	}
	return outBudget{b.ID, b.Name, b.CategoryID, limit}, nil
}

func createBudget(c *call, args json.RawMessage) (any, error) {
	var in struct {
		Name       string `json:"name"`
		Amount     string `json:"amount"`
		CategoryID *int64 `json:"category_id"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	name, err := budgetName(in.Name)
	if err != nil {
		return nil, err
	}
	limit, err := c.budgetLimit(in.Amount)
	if err != nil {
		return nil, err
	}
	b, err := c.h.wallet.CreateBudget(c.r.Context(), c.userID, wallet.Budget{Name: name, CategoryID: in.CategoryID, Amount: limit})
	if err != nil {
		return nil, walletErr(err, "budget")
	}
	return c.outBudget(b)
}

func updateBudget(c *call, args json.RawMessage) (any, error) {
	var in struct {
		BudgetID   int64           `json:"budget_id"`
		Name       *string         `json:"name"`
		Amount     *string         `json:"amount"`
		CategoryID json.RawMessage `json:"category_id"` // absent: unchanged; null: all spending
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if in.Name == nil && in.Amount == nil && in.CategoryID == nil {
		return nil, toolErrorf("give a name, amount or category_id to change")
	}
	ctx := c.r.Context()
	list, err := c.h.wallet.Budgets(ctx, c.userID)
	if err != nil {
		return nil, err
	}
	i := slices.IndexFunc(list, func(b wallet.Budget) bool { return b.ID == in.BudgetID })
	if i < 0 {
		return nil, toolErrorf("no such budget")
	}
	b := list[i]
	if in.Name != nil {
		if b.Name, err = budgetName(*in.Name); err != nil {
			return nil, err
		}
	}
	if in.Amount != nil {
		if b.Amount, err = c.budgetLimit(*in.Amount); err != nil {
			return nil, err
		}
	}
	if in.CategoryID != nil {
		var cat *int64
		if err := json.Unmarshal(in.CategoryID, &cat); err != nil {
			return nil, toolErrorf("category_id must be a category ID or null")
		}
		b.CategoryID = cat
	}
	if b, err = c.h.wallet.UpdateBudget(ctx, c.userID, b); err != nil {
		return nil, walletErr(err, "budget")
	}
	return c.outBudget(b)
}

func deleteBudget(c *call, args json.RawMessage) (any, error) {
	var in struct {
		BudgetID int64 `json:"budget_id"`
	}
	if err := decode(args, &in); err != nil {
		return nil, err
	}
	if err := c.h.wallet.DeleteBudget(c.r.Context(), c.userID, in.BudgetID); err != nil {
		return nil, walletErr(err, "budget")
	}
	return map[string]any{"deleted_budget_id": in.BudgetID}, nil
}
