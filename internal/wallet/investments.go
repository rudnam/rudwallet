package wallet

import (
	"context"
	"database/sql"
	"errors"
	"math"
	"net/http"
	"slices"
	"strings"
	"time"
	"unicode/utf8"

	"golang.org/x/text/width"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/httpx"
)

// An investment account's balance is what it's worth today: its cash, and
// each of its funds at its value. Buying a fund is a transfer into the
// account that names it, and selling one a transfer out, so neither is ever
// spending or income. What was put in is those transfers added up, and the
// gain is the difference, which so counts fees, taxes and dividends without
// anyone recording them.
//
// A fund with a code is priced (internal/prices looks its price up): it is
// worth its units at the latest price. How many units a buy got is worked
// out from the price of the day it was made at (pricedOn), until the user
// or their broker's report gives the number; a buy whose price isn't out
// yet is worth what it cost. A fund without a code is worth what the user
// last said, and what went into it since.
//
// Nothing of this is stored: it is worked out from the records each time,
// so editing one, or a price arriving, is all it takes.

const kindInvestment = "investment"

const (
	// unitsPerPrice: a Japanese fund's price (基準価額) is for 10,000 units.
	unitsPerPrice = 10_000
	maxUnits      = 1_000_000_000_000
	maxFundName   = 100
	maxFunds      = 200
	// maxPoints is about how many points an account's chart has.
	maxPoints = 120
)

// storedKind is how an account's kind is kept: see 030_investments.sql.
func storedKind(kind string) (column string, invests bool) {
	if kind == kindInvestment {
		return "other", true
	}
	return kind, false
}

// Fund is something an investment account holds.
type Fund struct {
	ID        int64  `json:"id"`
	AccountID int64  `json:"account_id"`
	Name      string `json:"name"`
	// Code is what its price is looked up by; "" for one whose value the
	// user gives.
	Code string `json:"code"`
	// Value is what it's worth now, and PutIn what was paid for it, less
	// what it was sold for.
	Value int64 `json:"value"`
	PutIn int64 `json:"put_in"`
	// Units is how many are held; null without a code. Buys whose price
	// isn't out yet aren't in it.
	Units *int64 `json:"units"`
	// OpeningUnits and OpeningCost are what was held before the records
	// begin, or below zero, how much less is held than the records say.
	OpeningUnits int64 `json:"opening_units"`
	OpeningCost  int64 `json:"opening_cost"`
}

// Investments is what an investment account is worth, and was.
type Investments struct {
	Value int64 `json:"value"`
	PutIn int64 `json:"put_in"`
	Gain  int64 `json:"gain"`
	// Cash is what isn't in a fund.
	Cash  int64  `json:"cash"`
	Funds []Fund `json:"funds"`
	// History is the value over time, oldest first; its last point is now.
	History []ValuePoint `json:"history"`
}

type ValuePoint struct {
	Day   string `json:"day"`
	Value int64  `json:"value"`
	PutIn int64  `json:"put_in"`
}

// ---------- Working out ----------

// movement is a confirmed record's effect on one investment account: amount
// is what came in, or, below zero, went out.
type movement struct {
	at       time.Time
	amount   int64
	units    *int64
	transfer bool
}

type fundValue struct {
	at    time.Time
	value int64
}

// priceDays are a fund's prices by day. A day not in it isn't known yet, and
// one with 0 has no price: a holiday.
type priceDays map[string]int64

type holding struct {
	Fund
	moves  []movement
	values []fundValue
	prices priceDays
	days   []string // the days with a price, sorted
}

type portfolio struct {
	initial int64
	cash    []movement // what no fund got
	funds   []*holding
}

// pricedOn is the price an order made at a time is filled at, if it's out
// by the day until. Orders after 15:30 in Japan count as the next business
// day's, and a fund of foreign shares, which most are, is priced the
// business day after that. For one of Japanese shares it's a day off, until
// the broker's report gives the units.
func (p priceDays) pricedOn(at time.Time, until string) (int64, bool) {
	at = at.In(jst)
	day := time.Date(at.Year(), at.Month(), at.Day(), 0, 0, 0, 0, jst)
	if at.Hour()*60+at.Minute() >= 15*60+30 {
		day = day.AddDate(0, 0, 1)
	}
	business := 0
	for ; ; day = day.AddDate(0, 0, 1) {
		if day.Weekday() == time.Saturday || day.Weekday() == time.Sunday {
			continue
		}
		key := db.Day(day)
		price, known := p[key]
		if key > until || !known {
			return 0, false
		}
		if price == 0 {
			continue
		}
		if business++; business == 2 {
			return price, true
		}
	}
}

// worth is a holding's value and units counting only what happened before
// the time, at the last price up to the day.
func (h *holding) worth(before time.Time, day string) (value, units, putIn int64) {
	putIn = h.OpeningCost
	for _, m := range h.moves {
		if m.at.Before(before) {
			putIn += m.amount
		}
	}
	if h.Code == "" {
		i := len(h.values) - 1
		for i >= 0 && !h.values[i].at.Before(before) {
			i--
		}
		if i < 0 {
			return max(putIn, 0), 0, putIn
		}
		value = h.values[i].value
		for _, m := range h.moves {
			if m.at.After(h.values[i].at) && m.at.Before(before) {
				value += m.amount
			}
		}
		return max(value, 0), 0, putIn
	}

	n, found := slices.BinarySearch(h.days, day)
	if !found {
		n--
	}
	if n < 0 { // no price yet
		return max(putIn, 0), 0, putIn
	}
	units = h.OpeningUnits
	var waiting int64 // orders without a price yet, at cost
	for _, m := range h.moves {
		if !m.at.Before(before) {
			continue
		}
		price, filled := h.prices.pricedOn(m.at, day)
		switch {
		// Units from the broker's report count from the day it was filled,
		// and today even if that day's price isn't in yet.
		case m.units != nil && (filled || day >= h.days[len(h.days)-1]):
			if m.amount < 0 {
				units -= *m.units
			} else {
				units += *m.units
			}
		case filled:
			units += m.amount * unitsPerPrice / price
		default:
			waiting += m.amount
		}
	}
	units = max(units, 0)
	price := h.prices[h.days[n]]
	return max(int64(math.Round(float64(units)*float64(price)/unitsPerPrice))+waiting, 0), units, putIn
}

func (p *portfolio) worth(before time.Time, day string) (value, putIn, cash int64) {
	cash, putIn = p.initial, p.initial
	for _, m := range p.cash {
		if m.at.Before(before) {
			cash += m.amount
			if m.transfer {
				putIn += m.amount
			}
		}
	}
	value = cash
	for _, f := range p.funds {
		v, _, in := f.worth(before, day)
		value += v
		putIn += in
	}
	return value, putIn, cash
}

// ever is after every record, a planned one too: a balance counts them all,
// as other accounts' do.
var ever = time.Date(9999, 1, 1, 0, 0, 0, 0, time.UTC)

const lastDay = "9999-12-31"

// portfolios reads what the user's investment accounts hold, by account ID.
func (s *Store) portfolios(ctx context.Context, userID int64) (map[int64]*portfolio, error) {
	out := map[int64]*portfolio{}
	each := func(query string, args []any, scan func(*sql.Rows) error) error {
		rows, err := s.db.QueryContext(ctx, query, args...)
		if err != nil {
			return err
		}
		defer rows.Close()
		for rows.Next() {
			if err := scan(rows); err != nil {
				return err
			}
		}
		return rows.Err()
	}
	if err := each(`SELECT id, initial_balance FROM wallet_accounts WHERE user_id = $1 AND invests`, []any{userID}, func(r *sql.Rows) error {
		var id int64
		p := &portfolio{}
		err := r.Scan(&id, &p.initial)
		out[id] = p
		return err
	}); err != nil || len(out) == 0 {
		return out, err
	}
	funds := map[int64]*holding{}
	codes := map[string][]*holding{}
	if err := each(`SELECT id, account_id, name, code, opening_units, opening_cost FROM funds WHERE user_id = $1 ORDER BY id`, []any{userID}, func(r *sql.Rows) error {
		h := &holding{prices: priceDays{}}
		if err := r.Scan(&h.ID, &h.AccountID, &h.Name, &h.Code, &h.OpeningUnits, &h.OpeningCost); err != nil {
			return err
		}
		p := out[h.AccountID]
		if p == nil {
			return nil
		}
		funds[h.ID] = h
		p.funds = append(p.funds, h)
		if h.Code != "" {
			codes[h.Code] = append(codes[h.Code], h)
		}
		return nil
	}); err != nil {
		return nil, err
	}
	if err := each(`SELECT v.fund_id, v.at, v.value FROM fund_values v JOIN funds f ON f.id = v.fund_id WHERE f.user_id = $1 ORDER BY v.at`, []any{userID}, func(r *sql.Rows) error {
		var id int64
		var v fundValue
		if err := r.Scan(&id, &v.at, &v.value); err != nil {
			return err
		}
		if h := funds[id]; h != nil {
			h.values = append(h.values, v)
		}
		return nil
	}); err != nil {
		return nil, err
	}
	held := make([]string, 0, len(codes))
	for c := range codes {
		held = append(held, c)
	}
	if err := each(`SELECT code, day, COALESCE(price, 0) FROM market_prices WHERE code IN (SELECT value FROM json_each($1)) ORDER BY day`, []any{db.JSONList(held)}, func(r *sql.Rows) error {
		var code, day string
		var price int64
		if err := r.Scan(&code, &day, &price); err != nil {
			return err
		}
		for _, h := range codes[code] {
			h.prices[day] = price
			if price > 0 {
				h.days = append(h.days, day)
			}
		}
		return nil
	}); err != nil {
		return nil, err
	}
	err := each(`SELECT t.kind, t.amount, t.account_id, t.to_account_id, t.occurred_at, t.fund_id, t.units
		FROM transactions t
		WHERE t.user_id = $1 AND t.status = 'confirmed'
		  AND (t.account_id IN (SELECT id FROM wallet_accounts WHERE user_id = $1 AND invests)
		    OR t.to_account_id IN (SELECT id FROM wallet_accounts WHERE user_id = $1 AND invests))
		ORDER BY t.occurred_at, t.id`, []any{userID}, func(r *sql.Rows) error {
		var kind string
		var amount, from int64
		var to, fund, units sql.NullInt64
		var at time.Time
		if err := r.Scan(&kind, &amount, &from, &to, &at, &fund, &units); err != nil {
			return err
		}
		add := func(account, amount int64) {
			p := out[account]
			if p == nil {
				return
			}
			m := movement{at: at, amount: amount, units: ptr(units), transfer: kind == "transfer"}
			// A record moved to another account since leaves its fund behind.
			if h := funds[fund.Int64]; h != nil && h.AccountID == account && m.transfer {
				h.moves = append(h.moves, m)
			} else {
				p.cash = append(p.cash, m)
			}
		}
		switch kind {
		case "income":
			add(from, amount)
		case "expense":
			add(from, -amount)
		default:
			add(from, -amount)
			add(to.Int64, amount)
		}
		return nil
	})
	return out, err
}

// valued gives the investment accounts among list their worth as balance.
func (s *Store) valued(ctx context.Context, userID int64, list []Account) error {
	if !slices.ContainsFunc(list, func(a Account) bool { return a.Kind == kindInvestment }) {
		return nil
	}
	all, err := s.portfolios(ctx, userID)
	if err != nil {
		return err
	}
	for i := range list {
		if p := all[list[i].ID]; p != nil {
			list[i].Balance, _, _ = p.worth(ever, lastDay)
		}
	}
	return nil
}

func (h *holding) fund() Fund {
	f := h.Fund
	var units int64
	f.Value, units, f.PutIn = h.worth(ever, lastDay)
	if f.Code != "" {
		f.Units = &units
	}
	return f
}

// Funds lists what the user's investment accounts hold.
func (s *Store) Funds(ctx context.Context, userID int64) ([]Fund, error) {
	all, err := s.portfolios(ctx, userID)
	if err != nil {
		return nil, err
	}
	out := []Fund{}
	for _, p := range all {
		for _, h := range p.funds {
			out = append(out, h.fund())
		}
	}
	slices.SortFunc(out, func(a, b Fund) int { return int(a.ID - b.ID) })
	return out, nil
}

// Investments is what one of the user's investment accounts is worth, with
// its value on days in zone. Another kind of account has none.
func (s *Store) Investments(ctx context.Context, userID, accountID int64, now time.Time, zone *time.Location) (Investments, error) {
	all, err := s.portfolios(ctx, userID)
	if err != nil {
		return Investments{}, err
	}
	p := all[accountID]
	if p == nil {
		return Investments{}, db.ErrNotFound
	}
	in := Investments{Funds: []Fund{}, History: []ValuePoint{}}
	in.Value, in.PutIn, in.Cash = p.worth(ever, lastDay)
	in.Gain = in.Value - in.PutIn
	first := now
	earliest := func(list []movement) {
		if len(list) > 0 && list[0].at.Before(first) {
			first = list[0].at
		}
	}
	earliest(p.cash)
	for _, h := range p.funds {
		in.Funds = append(in.Funds, h.fund())
		earliest(h.moves)
		if len(h.values) > 0 && h.values[0].at.Before(first) {
			first = h.values[0].at
		}
	}
	slices.SortStableFunc(in.Funds, func(a, b Fund) int { return int(min(max(b.Value-a.Value, -1), 1)) })

	midnight := func(t time.Time) time.Time {
		t = t.In(zone)
		return time.Date(t.Year(), t.Month(), t.Day(), 0, 0, 0, 0, zone)
	}
	today := midnight(now)
	start := midnight(first)
	days := int(today.Sub(start).Hours()/24 + 0.5)
	step := days/maxPoints + 1
	// Back from today, so the last points are the newest days.
	for n := days - days%step; n > 0; n -= step {
		day := today.AddDate(0, 0, -n)
		value, putIn, _ := p.worth(day.AddDate(0, 0, 1), db.Day(day))
		in.History = append(in.History, ValuePoint{db.Day(day), value, putIn})
	}
	in.History = append(in.History, ValuePoint{db.Day(today), in.Value, in.PutIn})
	return in, nil
}

// ---------- Changing ----------

func (s *Store) fund(ctx context.Context, userID, id int64) (Fund, error) {
	list, err := s.Funds(ctx, userID)
	if err != nil {
		return Fund{}, err
	}
	for _, f := range list {
		if f.ID == id {
			return f, nil
		}
	}
	return Fund{}, db.ErrNotFound
}

// checkFund checks the fund's name, code and what it opened with.
func (s *Store) checkFund(ctx context.Context, userID int64, f *Fund) error {
	f.Name = strings.TrimSpace(f.Name)
	if f.Name == "" || utf8.RuneCountInString(f.Name) > maxFundName {
		return invalid("a fund name must be 1 to %d characters", maxFundName)
	}
	if max(f.OpeningCost, -f.OpeningCost) > maxAmount || max(f.OpeningUnits, -f.OpeningUnits) > maxUnits {
		return invalid("that amount is too large")
	}
	if f.Code == "" {
		f.OpeningUnits = 0
		return nil
	}
	st, err := s.Settings(ctx, userID)
	if err != nil {
		return err
	}
	var known bool
	if err := s.db.QueryRowContext(ctx, `SELECT EXISTS (SELECT 1 FROM market_funds WHERE code = $1)`, f.Code).Scan(&known); err != nil {
		return err
	}
	if !known || st.Currency != "JPY" {
		return invalid("no prices for that fund: leave its code out, and say what it's worth")
	}
	return nil
}

// CreateFund adds a fund to one of the user's investment accounts. value,
// if given, is what one without a code is worth now.
func (s *Store) CreateFund(ctx context.Context, userID int64, f Fund, value *int64) (Fund, error) {
	a, err := s.account(ctx, userID, f.AccountID)
	if err != nil {
		return f, err
	}
	if a.Kind != kindInvestment {
		return f, invalid("only an investment account has funds")
	}
	if err := s.checkFund(ctx, userID, &f); err != nil {
		return f, err
	}
	if value != nil {
		if err := checkValue(f, *value); err != nil {
			return f, err
		}
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return f, err
	}
	defer tx.Rollback()
	var n int
	if err := tx.QueryRowContext(ctx, `SELECT count(*) FROM funds WHERE user_id = $1`, userID).Scan(&n); err != nil {
		return f, err
	}
	if n >= maxFunds {
		return f, invalid("you can keep up to %d funds", maxFunds)
	}
	err = tx.QueryRowContext(ctx,
		`INSERT INTO funds (user_id, account_id, name, code, opening_units, opening_cost) VALUES ($1, $2, $3, $4, $5, $6) RETURNING id`,
		userID, f.AccountID, f.Name, f.Code, f.OpeningUnits, f.OpeningCost).Scan(&f.ID)
	if db.IsUniqueViolation(err) {
		return f, ErrDuplicateName
	}
	if err != nil {
		return f, err
	}
	if err := knowPrice(ctx, tx, f.Code); err != nil {
		return f, err
	}
	if value != nil {
		if _, err := tx.ExecContext(ctx, `INSERT INTO fund_values (fund_id, at, value) VALUES ($1, $2, $3)`, f.ID, db.Now(), *value); err != nil {
			return f, err
		}
	}
	if err := tx.Commit(); err != nil {
		return f, err
	}
	return s.fund(ctx, userID, f.ID)
}

// knowPrice starts a newly held fund's prices with its latest, which is in
// the list of all of them, so it needn't wait for internal/prices.
func knowPrice(ctx context.Context, tx *sql.Tx, code string) error {
	if code == "" {
		return nil
	}
	_, err := tx.ExecContext(ctx,
		`INSERT INTO market_prices (code, day, price) SELECT code, day, price FROM market_funds WHERE code = $1
		 ON CONFLICT (code, day) DO UPDATE SET price = EXCLUDED.price`, code)
	return err
}

// UpdateFund changes a fund's name, code and what it opened with; it stays
// in its account.
func (s *Store) UpdateFund(ctx context.Context, userID int64, f Fund) (Fund, error) {
	if _, err := s.fund(ctx, userID, f.ID); err != nil {
		return f, err
	}
	if err := s.checkFund(ctx, userID, &f); err != nil {
		return f, err
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return f, err
	}
	defer tx.Rollback()
	res, err := tx.ExecContext(ctx,
		`UPDATE funds SET name = $3, code = $4, opening_units = $5, opening_cost = $6 WHERE user_id = $1 AND id = $2`,
		userID, f.ID, f.Name, f.Code, f.OpeningUnits, f.OpeningCost)
	if db.IsUniqueViolation(err) {
		return f, ErrDuplicateName
	}
	if err := rowsChanged(res, err); err != nil {
		return f, err
	}
	if err := knowPrice(ctx, tx, f.Code); err != nil {
		return f, err
	}
	if err := tx.Commit(); err != nil {
		return f, err
	}
	return s.fund(ctx, userID, f.ID)
}

func checkValue(f Fund, value int64) error {
	if f.Code != "" {
		return invalid("that fund's price is looked up")
	}
	if value < 0 || value > maxAmount {
		return invalid("that amount is too large")
	}
	return nil
}

// SetFundValue says what a fund without a code is worth at a time: now, or
// one past, such as a statement's.
func (s *Store) SetFundValue(ctx context.Context, userID, id, value int64, at time.Time) (Fund, error) {
	f, err := s.fund(ctx, userID, id)
	if err != nil {
		return f, err
	}
	if err := checkValue(f, value); err != nil {
		return f, err
	}
	if at.After(time.Now()) {
		return f, invalid("that time hasn't come yet")
	}
	if _, err := s.db.ExecContext(ctx,
		`INSERT INTO fund_values (fund_id, at, value) VALUES ($1, $2, $3)
		 ON CONFLICT (fund_id, at) DO UPDATE SET value = EXCLUDED.value`, id, at.UTC(), value); err != nil {
		return f, err
	}
	return s.fund(ctx, userID, id)
}

// DeleteFund removes a fund nothing was bought into: a record would have
// nothing to say what it bought.
func (s *Store) DeleteFund(ctx context.Context, userID, id int64) error {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	var used bool
	if err := tx.QueryRowContext(ctx, `SELECT EXISTS (SELECT 1 FROM transactions WHERE user_id = $1 AND fund_id = $2)`, userID, id).Scan(&used); err != nil {
		return err
	}
	if used {
		return invalid("this fund has records: delete those first")
	}
	if err := rowsChanged(tx.ExecContext(ctx, `DELETE FROM funds WHERE user_id = $1 AND id = $2`, userID, id)); err != nil {
		return err
	}
	return tx.Commit()
}

// fitFund checks the fund and units a record names: the fund must be in the
// investment account the record moves money into or out of. With
// t.KeepFund, one that no longer fits is dropped instead.
func (s *Store) fitFund(ctx context.Context, userID int64, t *Transaction) error {
	if t.FundID == nil {
		t.Units = nil
		return nil
	}
	var account int64
	var code string
	err := s.db.QueryRowContext(ctx, `SELECT account_id, code FROM funds WHERE user_id = $1 AND id = $2`, userID, *t.FundID).Scan(&account, &code)
	if err != nil && !errors.Is(err, sql.ErrNoRows) {
		return err
	}
	if err != nil || t.Kind != "transfer" || (account != t.AccountID && (t.ToAccountID == nil || account != *t.ToAccountID)) {
		if t.KeepFund {
			t.FundID, t.Units = nil, nil
			return nil
		}
		return invalid("no such fund in that account")
	}
	if t.Units != nil && (*t.Units <= 0 || *t.Units > maxUnits) {
		return invalid("enter how many units, above zero")
	}
	if code == "" {
		t.Units = nil
	}
	return nil
}

// MarketFund is a fund whose price can be looked up.
type MarketFund struct {
	Code string `json:"code"`
	Name string `json:"name"`
}

// SearchFunds finds funds whose price can be looked up by words of their
// name, ignoring case and width; none for a wallet that isn't in yen.
func (s *Store) SearchFunds(ctx context.Context, userID int64, query string) ([]MarketFund, error) {
	st, err := s.Settings(ctx, userID)
	if err != nil {
		return nil, err
	}
	words := strings.Fields(strings.ToLower(width.Fold.String(query)))
	out := []MarketFund{}
	if st.Currency != "JPY" || len(words) == 0 {
		return out, nil
	}
	rows, err := s.db.QueryContext(ctx, `SELECT code, name FROM market_funds ORDER BY length(name), name`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	for rows.Next() && len(out) < 20 {
		var f MarketFund
		if err := rows.Scan(&f.Code, &f.Name); err != nil {
			return nil, err
		}
		name := strings.ToLower(width.Fold.String(f.Name))
		if !slices.ContainsFunc(words, func(w string) bool { return !strings.Contains(name, w) }) {
			out = append(out, f)
		}
	}
	return out, rows.Err()
}

// ---------- HTTP ----------

func (h *Handler) investments(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "account")
	if err != nil {
		return err
	}
	zone, err := time.LoadLocation(r.URL.Query().Get("tz")) // "" is UTC
	if err != nil || r.URL.Query().Get("tz") == "Local" {
		return httpx.Errorf(http.StatusBadRequest, "unknown time zone")
	}
	in, err := h.store.Investments(r.Context(), userID(r), id, time.Now(), zone)
	if err != nil {
		return storeErr(err, "investment account")
	}
	httpx.WriteJSON(w, http.StatusOK, in)
	return nil
}

func (h *Handler) searchFunds(w http.ResponseWriter, r *http.Request) error {
	list, err := h.store.SearchFunds(r.Context(), userID(r), r.URL.Query().Get("q"))
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, list)
	return nil
}

type fundInput struct {
	Name         string `json:"name"`
	Code         string `json:"code"`
	OpeningUnits int64  `json:"opening_units"`
	OpeningCost  int64  `json:"opening_cost"`
	// Value is what a new fund without a code is worth now, if not its cost.
	Value *int64 `json:"value"`
}

func (in fundInput) fund() Fund {
	return Fund{Name: in.Name, Code: strings.TrimSpace(in.Code), OpeningUnits: in.OpeningUnits, OpeningCost: in.OpeningCost}
}

func (h *Handler) createFund(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "account")
	if err != nil {
		return err
	}
	var in fundInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	f := in.fund()
	f.AccountID = id
	if f, err = h.store.CreateFund(r.Context(), userID(r), f, in.Value); err != nil {
		if errors.Is(err, db.ErrNotFound) {
			return storeErr(err, "account")
		}
		return storeErr(err, "fund")
	}
	httpx.WriteJSON(w, http.StatusCreated, f)
	return nil
}

func (h *Handler) updateFund(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "fund")
	if err != nil {
		return err
	}
	var in fundInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	f := in.fund()
	f.ID = id
	if f, err = h.store.UpdateFund(r.Context(), userID(r), f); err != nil {
		return storeErr(err, "fund")
	}
	httpx.WriteJSON(w, http.StatusOK, f)
	return nil
}

func (h *Handler) setFundValue(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "fund")
	if err != nil {
		return err
	}
	var in struct {
		Value *int64     `json:"value"`
		At    *time.Time `json:"at"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	if in.Value == nil {
		return httpx.Errorf(http.StatusBadRequest, "enter what it's worth")
	}
	at := time.Now()
	if in.At != nil {
		at = *in.At
	}
	f, err := h.store.SetFundValue(r.Context(), userID(r), id, *in.Value, at)
	if err != nil {
		return storeErr(err, "fund")
	}
	httpx.WriteJSON(w, http.StatusOK, f)
	return nil
}

func (h *Handler) deleteFund(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "fund")
	if err != nil {
		return err
	}
	if err := storeErr(h.store.DeleteFund(r.Context(), userID(r), id), "fund"); err != nil {
		return err
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}
