package wallet

import (
	"cmp"
	"context"
	"errors"
	"net/http"
	"slices"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/httpx"
)

// One shop's records, for the page a payment opens on: what's spent there
// month by month and the last few times. Shops are told apart as the rules
// do (PayeeKey).

const (
	shopMonths = 6
	shopLatest = 100
	// againDays is how far back what the user keeps adding by hand is looked for.
	againDays = 60
	maxAgain  = 3
)

type Shop struct {
	Payee string `json:"payee"`
	// Records counts every confirmed one there of the kind asked for.
	Records int `json:"records"`
	// Months are the last six, oldest first, this month last.
	Months []ShopMonth `json:"months"`
	// Latest are the last few, newest first.
	Latest []Transaction `json:"latest"`
	// Categories are where its records are filed, the most first; a null
	// category is those with none.
	Categories []CategoryTotal `json:"categories"`
}

type ShopMonth struct {
	Month  string `json:"month"` // YYYY-MM
	Amount int64  `json:"amount"`
	Count  int    `json:"count"`
}

// atShop are the payees among the user's records that are the shop's, as
// they're spelled.
func (s *Store) atShop(ctx context.Context, userID int64, payee string) ([]string, error) {
	key := PayeeKey(payee)
	if key == "" || utf8.RuneCountInString(key) > maxText {
		return nil, invalid("enter the shop's name")
	}
	rows, err := s.db.QueryContext(ctx, `SELECT DISTINCT payee FROM transactions WHERE user_id = $1 AND payee <> ''`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []string{}
	for rows.Next() {
		var p string
		if err := rows.Scan(&p); err != nil {
			return nil, err
		}
		if PayeeKey(p) == key {
			out = append(out, p)
		}
	}
	return out, rows.Err()
}

// Shop is what the user's records of the kind say about a shop.
func (s *Store) Shop(ctx context.Context, userID int64, payee, kind string, now time.Time, zone *time.Location) (Shop, error) {
	out := Shop{Payee: strings.TrimSpace(payee), Months: []ShopMonth{}, Latest: []Transaction{}, Categories: []CategoryTotal{}}
	names, err := s.atShop(ctx, userID, payee)
	if err != nil {
		return out, err
	}
	rows, err := s.db.QueryContext(ctx, `
		SELECT `+txColumns+` FROM transactions
		WHERE user_id = $1 AND kind = $2 AND status = 'confirmed' AND payee IN (SELECT value FROM json_each($3))
		ORDER BY occurred_at DESC, id DESC`, userID, kind, db.JSONList(names))
	if err != nil {
		return out, err
	}
	defer rows.Close()
	this := time.Date(now.In(zone).Year(), now.In(zone).Month(), 1, 0, 0, 0, 0, zone)
	for n := shopMonths - 1; n >= 0; n-- {
		out.Months = append(out.Months, ShopMonth{Month: MonthsFrom(this, -n).Format("2006-01")})
	}
	for rows.Next() {
		t, err := scanTx(rows)
		if err != nil {
			return out, err
		}
		out.Records++
		if len(out.Latest) < shopLatest {
			out.Latest = append(out.Latest, t)
		}
		month := t.OccurredAt.In(zone).Format("2006-01")
		if i := slices.IndexFunc(out.Months, func(m ShopMonth) bool { return m.Month == month }); i >= 0 {
			out.Months[i].Amount += t.Amount
			out.Months[i].Count++
		}
		i := slices.IndexFunc(out.Categories, func(c CategoryTotal) bool { return same(c.CategoryID, t.CategoryID) })
		if i < 0 {
			i = len(out.Categories)
			out.Categories = append(out.Categories, CategoryTotal{CategoryID: t.CategoryID, Kind: kind})
		}
		out.Categories[i].Amount += t.Amount
		out.Categories[i].Count++
	}
	if err := rows.Err(); err != nil {
		return out, err
	}
	rows.Close()
	slices.SortStableFunc(out.Categories, func(a, b CategoryTotal) int { return cmp.Compare(b.Count, a.Count) })
	return out, withTags(ctx, s.db, out.Latest)
}

func same(a, b *int64) bool { return a == b || a != nil && b != nil && *a == *b }

// FileShop puts every record from a shop under a category, and those to
// come. It says how many changed.
func (s *Store) FileShop(ctx context.Context, userID int64, payee string, categoryID int64) (int, error) {
	c, err := s.category(ctx, userID, categoryID)
	if errors.Is(err, db.ErrNotFound) {
		return 0, invalid("no such category")
	} else if err != nil {
		return 0, err
	}
	names, err := s.atShop(ctx, userID, payee)
	if err != nil {
		return 0, err
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return 0, err
	}
	defer tx.Rollback()
	n, err := affected(tx.ExecContext(ctx, `
		UPDATE transactions SET category_id = $2
		WHERE user_id = $1 AND kind = $3 AND payee IN (SELECT value FROM json_each($4)) AND category_id IS DISTINCT FROM $2`,
		userID, categoryID, c.Kind, db.JSONList(names)))
	if err != nil {
		return 0, err
	}
	if _, err := tx.ExecContext(ctx, `
		INSERT INTO payee_rules (user_id, payee_key, category_id) VALUES ($1, $2, $3)
		ON CONFLICT (user_id, payee_key) DO UPDATE SET category_id = EXCLUDED.category_id`,
		userID, PayeeKey(payee), categoryID); err != nil {
		return 0, err
	}
	return n, tx.Commit()
}

// Again is something the user keeps adding by hand, to add with one tap.
type Again struct {
	Kind       string `json:"kind"`
	Payee      string `json:"payee"`
	Amount     int64  `json:"amount"`
	AccountID  int64  `json:"account_id"`
	CategoryID int64  `json:"category_id"`
}

// Again finds what the user added by hand at least twice lately, the most
// often first: the same shop (or, without one, the same category and
// amount), at its last price.
func (s *Store) Again(ctx context.Context, userID int64, now time.Time) ([]Again, error) {
	rows, err := s.db.QueryContext(ctx, `
		SELECT t.kind, t.payee, t.amount, t.account_id, t.category_id FROM transactions t
		JOIN wallet_accounts a ON a.id = t.account_id AND NOT a.archived
		WHERE t.user_id = $1 AND t.source = 'manual' AND t.status = 'confirmed' AND t.kind <> 'transfer'
			AND t.category_id IS NOT NULL AND t.occurred_at >= $2
		ORDER BY t.occurred_at DESC, t.id DESC`, userID, now.AddDate(0, 0, -againDays))
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	type found struct {
		Again
		times int
	}
	byKey := map[string]int{}
	list := []found{}
	for rows.Next() {
		var a Again
		if err := rows.Scan(&a.Kind, &a.Payee, &a.Amount, &a.AccountID, &a.CategoryID); err != nil {
			return nil, err
		}
		key := a.Kind + "|" + PayeeKey(a.Payee)
		if a.Payee == "" {
			key += "|" + strconv.FormatInt(a.CategoryID, 10) + "|" + strconv.FormatInt(a.Amount, 10)
		}
		i, ok := byKey[key]
		if !ok {
			i = len(list)
			byKey[key] = i
			list = append(list, found{Again: a})
		}
		list[i].times++
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	slices.SortStableFunc(list, func(a, b found) int { return cmp.Compare(b.times, a.times) })
	out := []Again{}
	for _, f := range list {
		if f.times > 1 && len(out) < maxAgain {
			out = append(out, f.Again)
		}
	}
	return out, nil
}

// ---------- HTTP ----------

func (h *Handler) shop(w http.ResponseWriter, r *http.Request) error {
	zone, err := httpx.Zone(r)
	if err != nil {
		return err
	}
	kind := "expense"
	if r.URL.Query().Get("kind") == "income" {
		kind = "income"
	}
	sh, err := h.store.Shop(r.Context(), userID(r), r.URL.Query().Get("payee"), kind, time.Now(), zone)
	if err := storeErr(err, "shop"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, sh)
	return nil
}

func (h *Handler) fileShop(w http.ResponseWriter, r *http.Request) error {
	var in struct {
		Payee      string `json:"payee"`
		CategoryID int64  `json:"category_id"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	n, err := h.store.FileShop(r.Context(), userID(r), in.Payee, in.CategoryID)
	if err := storeErr(err, "shop"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, map[string]int{"changed": n})
	return nil
}

func (h *Handler) again(w http.ResponseWriter, r *http.Request) error {
	list, err := h.store.Again(r.Context(), userID(r), time.Now())
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, map[string][]Again{"again": list})
	return nil
}
