package wallet

import (
	"context"
	"net/http"
	"slices"

	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/httpx"
)

// Deleted records are kept this long, so a delete can be undone.
const trashKeep = "-1 day"

// Possible duplicates set aside (SetAside) are kept this long, so one that
// was a payment of its own can still be brought back.
const setAsideKeep = "-60 days"

// kept is the condition on deleted_transactions d for a row still kept,
// by the database's clock (UTC, in the form times are stored in).
const kept = `d.deleted_at >= strftime('%Y-%m-%d %H:%M:%f+00:00', 'now',
	CASE WHEN d.set_aside THEN '` + setAsideKeep + `' ELSE '` + trashKeep + `' END)`

// trash deletes the user's records among ids, keeping each one, and what
// pointed at it, in deleted_transactions for Restore. It returns how many
// were deleted. setAside marks them as possible duplicates set aside, not
// deleted by the user.
func (s *Store) trash(ctx context.Context, userID int64, ids []int64, setAside bool) (int, error) {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return 0, err
	}
	defer tx.Rollback()
	if _, err := tx.ExecContext(ctx,
		`DELETE FROM deleted_transactions AS d WHERE d.user_id = $1 AND NOT (`+kept+`)`,
		userID); err != nil {
		return 0, err
	}
	// The record is copied, with its tags and what points at it, before the
	// delete clears those links.
	n, err := affected(tx.ExecContext(ctx,
		`INSERT INTO deleted_transactions (id, user_id, kind, amount, account_id, to_account_id, category_id,
			occurred_at, payee, note, status, source, source_label, duplicate_of_id, import_key, created_at, tags,
			notification_ids, duplicate_ids, set_aside, import_batch_id, deleted_at, fund_id, units)
		SELECT g.id, $1, g.kind, g.amount, g.account_id, g.to_account_id, g.category_id,
			g.occurred_at, g.payee, g.note, g.status, g.source, g.source_label, g.duplicate_of_id, g.import_key, g.created_at,
			(SELECT json_group_array(tag) FROM (SELECT tag FROM transaction_tags WHERE transaction_id = g.id ORDER BY position)),
			(SELECT json_group_array(p.id) FROM payment_notifications p WHERE p.user_id = $1 AND p.transaction_id = g.id),
			(SELECT json_group_array(d.id) FROM transactions d WHERE d.user_id = $1 AND d.duplicate_of_id = g.id),
			$3, g.import_batch_id, $4, g.fund_id, g.units
		FROM transactions g WHERE g.user_id = $1 AND g.id IN (SELECT value FROM json_each($2))`,
		userID, db.JSONList(ids), setAside, db.Now()))
	if err != nil {
		return 0, err
	}
	if _, err := tx.ExecContext(ctx,
		`DELETE FROM transactions WHERE user_id = $1 AND id IN (SELECT value FROM json_each($2))`,
		userID, db.JSONList(ids)); err != nil {
		return 0, err
	}
	return n, tx.Commit()
}

// Restore puts back the user's deleted records among ids, with their ids,
// and links them again to the notifications and duplicates that
// pointed at them. It returns how many came back: a record deleted too long
// ago, or with its account, is gone, and one imported again since stays out.
// A possible duplicate set aside comes back to review, no longer flagged:
// the user said it is a payment of its own.
func (s *Store) Restore(ctx context.Context, userID int64, ids []int64) (int, error) {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return 0, err
	}
	defer tx.Rollback()
	rows, err := tx.QueryContext(ctx,
		`INSERT INTO transactions (id, user_id, kind, amount, account_id, to_account_id, category_id,
			occurred_at, payee, note, status, source, source_label, duplicate_of_id, import_key, created_at, import_batch_id, fund_id, units)
		SELECT d.id, d.user_id, d.kind, d.amount, d.account_id, d.to_account_id, d.category_id,
			d.occurred_at, d.payee, d.note, d.status, d.source, d.source_label,
			CASE WHEN NOT d.set_aside THEN (SELECT t.id FROM transactions t WHERE t.user_id = $1 AND t.id = d.duplicate_of_id) END,
			d.import_key, d.created_at,
			(SELECT b.id FROM import_batches b WHERE b.user_id = $1 AND b.id = d.import_batch_id),
			(SELECT f.id FROM funds f WHERE f.user_id = $1 AND f.id = d.fund_id), d.units
		FROM deleted_transactions d
		WHERE d.user_id = $1 AND d.id IN (SELECT value FROM json_each($2)) AND `+kept+`
		ON CONFLICT DO NOTHING
		RETURNING id`,
		userID, db.JSONList(ids))
	if err != nil {
		return 0, err
	}
	var restored []int64
	for rows.Next() {
		var id int64
		if err := rows.Scan(&id); err != nil {
			rows.Close()
			return 0, err
		}
		restored = append(restored, id)
	}
	if err := rows.Err(); err != nil {
		rows.Close()
		return 0, err
	}
	if err := rows.Close(); err != nil {
		return 0, err
	}
	// Link again only what nothing else has taken since.
	for _, q := range []string{
		`INSERT INTO transaction_tags (transaction_id, position, tag)
		 SELECT d.id, j.key, j.value FROM deleted_transactions d, json_each(d.tags) j
		 WHERE d.user_id = $1 AND d.id IN (SELECT value FROM json_each($2))`,
		`UPDATE payment_notifications AS p SET transaction_id = d.id,
			status = CASE WHEN d.set_aside THEN 'payment' ELSE p.status END,
			detail = CASE WHEN d.set_aside THEN '` + broughtBack + `' ELSE p.detail END
		 FROM deleted_transactions d
		 WHERE d.user_id = $1 AND d.id IN (SELECT value FROM json_each($2)) AND p.user_id = $1 AND p.id IN (SELECT value FROM json_each(d.notification_ids)) AND p.transaction_id IS NULL`,
		// An import undone has its records back: it's no longer undone, and
		// the starting balance it set (match_balance) is set again.
		`UPDATE wallet_accounts AS a SET initial_balance = a.initial_balance + b.adjusted_amount FROM import_batches AS b
		 WHERE a.user_id = $1 AND b.user_id = $1 AND b.adjusted_account_id = a.id AND b.undone_at IS NOT NULL
		   AND b.id IN (SELECT d.import_batch_id FROM deleted_transactions d
			WHERE d.user_id = $1 AND d.id IN (SELECT value FROM json_each($2)))`,
		`UPDATE import_batches AS b SET undone_at = NULL FROM deleted_transactions AS d
		 WHERE d.user_id = $1 AND d.id IN (SELECT value FROM json_each($2)) AND b.user_id = $1 AND b.id = d.import_batch_id`,
		// A record still to review was flagged as a duplicate of this one.
		`UPDATE transactions AS t SET duplicate_of_id = d.id FROM deleted_transactions AS d
		 WHERE d.user_id = $1 AND d.id IN (SELECT value FROM json_each($2)) AND t.user_id = $1
		   AND t.id IN (SELECT value FROM json_each(d.duplicate_ids))
		   AND t.status = 'review' AND t.duplicate_of_id IS NULL`,
	} {
		if _, err := tx.ExecContext(ctx, q, userID, db.JSONList(restored)); err != nil {
			return 0, err
		}
	}
	if _, err := tx.ExecContext(ctx,
		`DELETE FROM deleted_transactions WHERE user_id = $1 AND id IN (SELECT value FROM json_each($2))`, userID, db.JSONList(ids)); err != nil {
		return 0, err
	}
	return len(restored), tx.Commit()
}

// EmptyTrash deletes for good every user's deleted records and duplicates
// set aside that aren't kept any more.
func (s *Store) EmptyTrash(ctx context.Context) error {
	_, err := s.db.ExecContext(ctx, `DELETE FROM deleted_transactions AS d WHERE NOT (`+kept+`)`)
	return err
}

type restoreInput struct {
	IDs []int64 `json:"ids"`
}

// RestoreResult says how many of the records came back.
type RestoreResult struct {
	Restored int `json:"restored"`
}

func (h *Handler) restoreTransactions(w http.ResponseWriter, r *http.Request) error {
	var in restoreInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	slices.Sort(in.IDs)
	in.IDs = slices.Compact(in.IDs)
	if len(in.IDs) == 0 || len(in.IDs) > maxBulk {
		return httpx.Errorf(http.StatusBadRequest, "choose 1 to %d records", maxBulk)
	}
	n, err := h.store.Restore(r.Context(), userID(r), in.IDs)
	if err != nil {
		return err
	}
	if n == 0 {
		return httpx.Errorf(http.StatusNotFound, "those records can no longer be restored")
	}
	httpx.WriteJSON(w, http.StatusOK, RestoreResult{Restored: n})
	return nil
}
