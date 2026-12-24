package wallet

import (
	"context"
	"database/sql"
	"net/http"
	"strings"
	"unicode/utf8"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/httpx"
)

const (
	// maxTag is the longest tag, in characters.
	maxTag = 30
	// maxTags is the most tags one record has.
	maxTags = 10
)

// Tag is a tag in use, and on how many records.
type Tag struct {
	Name  string `json:"name"`
	Count int    `json:"count"`
}

// cleanTag tidies a tag as typed: no "#" in front, single spaces. It
// returns "" for one that is empty.
func cleanTag(s string) string {
	return strings.Join(strings.Fields(strings.TrimLeft(strings.TrimSpace(s), "#＃")), " ")
}

// CleanTag tidies one tag as records store it, and checks it.
func CleanTag(s string) (string, error) {
	s = cleanTag(s)
	if s == "" {
		return "", invalid("enter a tag")
	}
	if utf8.RuneCountInString(s) > maxTag {
		return "", invalid("a tag must be at most %d characters", maxTag)
	}
	return s, nil
}

// cleanTags tidies a record's tags and checks them; the same tag twice,
// ignoring case, is kept once. Nil stays nil (keep the record's tags).
func cleanTags(in []string) ([]string, error) {
	if in == nil {
		return nil, nil
	}
	out := []string{}
	seen := map[string]bool{}
	for _, s := range in {
		s = cleanTag(s)
		if s == "" || seen[strings.ToLower(s)] {
			continue
		}
		if utf8.RuneCountInString(s) > maxTag {
			return nil, httpx.Errorf(http.StatusBadRequest, "a tag must be at most %d characters", maxTag)
		}
		seen[strings.ToLower(s)] = true
		out = append(out, s)
	}
	if len(out) > maxTags {
		return nil, httpx.Errorf(http.StatusBadRequest, "a record can have at most %d tags", maxTags)
	}
	return out, nil
}

// spellTags writes each tag the way the user's records already spell it, so
// "trip" typed today joins the "Trip" used before. Nil becomes empty.
func (s *Store) spellTags(ctx context.Context, userID int64, tags []string) ([]string, error) {
	out := []string{}
	if len(tags) == 0 {
		return out, nil
	}
	lower := make([]string, len(tags))
	for i, t := range tags {
		lower[i] = strings.ToLower(t)
	}
	in, args := db.In(2, lower)
	rows, err := s.db.QueryContext(ctx,
		`SELECT min(g.tag) FROM transaction_tags g JOIN transactions t ON t.id = g.transaction_id
		 WHERE t.user_id = $1 AND lower(g.tag) IN (`+in+`)
		 GROUP BY lower(g.tag)`, append([]any{userID}, args...)...)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	known := map[string]string{}
	for rows.Next() {
		var g string
		if err := rows.Scan(&g); err != nil {
			return nil, err
		}
		known[strings.ToLower(g)] = g
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	for _, t := range tags {
		if k, ok := known[strings.ToLower(t)]; ok {
			t = k
		}
		out = append(out, t)
	}
	return out, nil
}

// Tags lists the tags on the user's records, the most used first.
func (s *Store) Tags(ctx context.Context, userID int64) ([]Tag, error) {
	rows, err := s.db.QueryContext(ctx,
		`SELECT min(g.tag), count(*) FROM transaction_tags g JOIN transactions t ON t.id = g.transaction_id
		 WHERE t.user_id = $1
		 GROUP BY lower(g.tag) ORDER BY count(*) DESC, lower(g.tag)`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []Tag{}
	for rows.Next() {
		var t Tag
		if err := rows.Scan(&t.Name, &t.Count); err != nil {
			return nil, err
		}
		out = append(out, t)
	}
	return out, rows.Err()
}

// BulkTag adds a tag to the user's records among ids that don't have it
// yet, and have room for it.
func (s *Store) BulkTag(ctx context.Context, userID int64, ids []int64, tag string) (int, error) {
	spelled, err := s.spellTags(ctx, userID, []string{tag})
	if err != nil {
		return 0, err
	}
	in, args := db.In(4, ids)
	return affected(s.db.ExecContext(ctx,
		`INSERT INTO transaction_tags (transaction_id, position, tag)
		 SELECT t.id, coalesce((SELECT max(position) + 1 FROM transaction_tags g WHERE g.transaction_id = t.id), 0), $2
		 FROM transactions t
		 WHERE t.user_id = $1 AND t.id IN (`+in+`)
		   AND (SELECT count(*) FROM transaction_tags g WHERE g.transaction_id = t.id) < $3
		   AND NOT EXISTS (SELECT 1 FROM transaction_tags g WHERE g.transaction_id = t.id AND lower(g.tag) = lower($2))`,
		append([]any{userID, spelled[0], maxTags}, args...)...))
}

// BulkUntag takes a tag, ignoring case, off the user's records among ids.
func (s *Store) BulkUntag(ctx context.Context, userID int64, ids []int64, tag string) (int, error) {
	in, args := db.In(3, ids)
	return affected(s.db.ExecContext(ctx,
		`DELETE FROM transaction_tags WHERE lower(tag) = lower($2)
		   AND transaction_id IN (SELECT id FROM transactions WHERE user_id = $1 AND id IN (`+in+`))`,
		append([]any{userID, tag}, args...)...))
}

func (h *Handler) listTags(w http.ResponseWriter, r *http.Request) error {
	list, err := h.store.Tags(r.Context(), userID(r))
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, list)
	return nil
}

// execQuerier is a *sql.DB or a *sql.Tx.
type execQuerier interface {
	ExecContext(ctx context.Context, query string, args ...any) (sql.Result, error)
	QueryContext(ctx context.Context, query string, args ...any) (*sql.Rows, error)
}

// setTags makes tags, in this order, the record's tags.
func setTags(ctx context.Context, q execQuerier, id int64, tags []string) error {
	if _, err := q.ExecContext(ctx, `DELETE FROM transaction_tags WHERE transaction_id = $1`, id); err != nil {
		return err
	}
	for i, t := range tags {
		if _, err := q.ExecContext(ctx,
			`INSERT INTO transaction_tags (transaction_id, position, tag) VALUES ($1, $2, $3)`, id, i, t); err != nil {
			return err
		}
	}
	return nil
}

// withTags fills in the tags of records read from transactions: each
// record's own, in order, or none.
func withTags(ctx context.Context, q execQuerier, ts []Transaction) error {
	if len(ts) == 0 {
		return nil
	}
	ids := make([]int64, len(ts))
	for i := range ts {
		ids[i] = ts[i].ID
		ts[i].Tags = []string{}
	}
	in, args := db.In(1, ids)
	rows, err := q.QueryContext(ctx,
		`SELECT transaction_id, tag FROM transaction_tags WHERE transaction_id IN (`+in+`)
		 ORDER BY transaction_id, position`, args...)
	if err != nil {
		return err
	}
	defer rows.Close()
	tags := map[int64][]string{}
	for rows.Next() {
		var id int64
		var tag string
		if err := rows.Scan(&id, &tag); err != nil {
			return err
		}
		tags[id] = append(tags[id], tag)
	}
	if err := rows.Err(); err != nil {
		return err
	}
	for i := range ts {
		if t, ok := tags[ts[i].ID]; ok {
			ts[i].Tags = t
		}
	}
	return nil
}

// tagged is withTags for one record, as scanTx returns it:
// tagged(ctx, q)(scanTx(row)).
func tagged(ctx context.Context, q execQuerier) func(Transaction, error) (Transaction, error) {
	return func(t Transaction, err error) (Transaction, error) {
		if err != nil {
			return t, err
		}
		ts := []Transaction{t}
		err = withTags(ctx, q, ts)
		return ts[0], err
	}
}
