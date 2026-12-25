package wallet

import (
	"context"
	"database/sql"
	"slices"
)

// What the imports that list payments by shop share (PayPay's history,
// Vpass's statements, any bank's file): a category suggested for each shop
// in the preview, the ones chosen used and remembered by the import, and
// each row's place in the result.

// shopRecord is a row as its shop's group sees it. label names the group:
// the shop, or, for PayPay, the note of a row without one.
type shopRecord struct {
	kind, label, payee, note string
	amount                   int64
}

// shopGroups groups the n records at gives by shop, leaving out those it
// answers false for, and suggests a category for each: the one chosen for
// the shop before, else a guess from its name. Shops not seen before come
// first: they are the ones to decide on.
func shopGroups(cats []Category, rules payeeRuleSet, n int, at func(int) (shopRecord, bool)) []ImportCategory {
	out := []ImportCategory{}
	index := map[string]int{}
	for i := range n {
		r, ok := at(i)
		if !ok || PayeeKey(r.label) == "" {
			continue
		}
		k := groupKey(r.kind, r.label)
		if _, ok := index[k]; !ok {
			g := ImportCategory{Name: r.label, Kind: r.kind}
			if id := rules.match(r.payee); id != nil && kindOf(cats, *id) == r.kind {
				g.CategoryID, g.Learned = id, true
			} else if d := guessCategory(r.kind, r.payee, r.note); d != "" {
				suggestNamed(cats, &g, d)
			}
			index[k] = len(out)
			out = append(out, g)
		}
		g := &out[index[k]]
		g.Count++
		g.Total += r.amount
	}
	sortGroups(out)
	slices.SortStableFunc(out, func(a, b ImportCategory) int {
		switch {
		case a.Learned == b.Learned:
			return 0
		case b.Learned:
			return -1
		}
		return 1
	})
	return out
}

// shopChooser gives an import's records their categories: the one chosen
// for the record's group, which is remembered for the shop's next payments,
// else the one remembered already.
type shopChooser struct {
	*importCategories
	store    *Store
	chosen   map[string]CategoryChoice
	resolved map[string]*int64
	learned  map[string]bool
}

func newShopChooser(ctx context.Context, tx *sql.Tx, s *Store, userID int64, choices []CategoryChoice) (*shopChooser, error) {
	ic, err := newImportCategories(ctx, tx, s, userID)
	if err != nil {
		return nil, err
	}
	c := &shopChooser{importCategories: ic, store: s,
		chosen: map[string]CategoryChoice{}, resolved: map[string]*int64{}, learned: map[string]bool{}}
	for _, ch := range choices {
		c.chosen[groupKey(ch.Kind, ch.Name)] = ch
	}
	return c, nil
}

// of is the category for a record of the kind, in the group label, from
// payee; nil for none.
func (c *shopChooser) of(kind, label, payee string) (*int64, error) {
	k := groupKey(kind, label)
	ch, ok := c.chosen[k]
	if !ok {
		if kind != "expense" {
			return nil, nil
		}
		return c.store.ruleCategory(c.ctx, c.userID, payee)
	}
	id, done := c.resolved[k]
	if !done {
		ch.Kind = kind
		var err error
		if id, err = c.choose(ch); err != nil {
			return nil, err
		}
		c.resolved[k] = id
	}
	// Rules have no kind, so only expenses teach one: income from a shop (a
	// refund, points) mustn't change its payments' category.
	if key := PayeeKey(payee); id != nil && kind == "expense" && key != "" && !c.learned[key] {
		c.learned[key] = true
		if _, err := c.tx.ExecContext(c.ctx,
			`INSERT INTO payee_rules (user_id, payee_key, category_id) VALUES ($1, $2, $3)
			 ON CONFLICT (user_id, payee_key) DO UPDATE SET category_id = EXCLUDED.category_id`,
			c.userID, key, *id); err != nil {
			return nil, err
		}
	}
	return id, nil
}

// settle finishes the file's row i in res: with status "" it's recorded as
// t under key, and else it's the record id that status says it is.
func (r *importRun) settle(res *ImportResult, i int, row ImportRow, t Transaction, key, status string, id int64) error {
	switch status {
	case "":
		if _, err := r.add(t, key); err != nil {
			return err
		}
		status = "new"
		res.Imported++
		res.added[i] = true
	case "imported":
		res.Duplicates++
		row.MatchedID = &id
	default:
		res.Matched++
		row.MatchedID = &id
	}
	row.Status = status
	res.Rows = append(res.Rows, row)
	return nil
}
