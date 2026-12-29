package db

import (
	"context"
	"database/sql"
	"path/filepath"
	"strings"
	"testing"
)

// Deleting a record looks for the ones that point at it: by index, not by
// reading every record, which takes seconds for a thousand.
func TestDeletingManyRecordsIsQuick(t *testing.T) {
	t.Parallel()
	ctx := context.Background()
	conn, err := Open(ctx, filepath.Join(t.TempDir(), "app.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	if err := Migrate(ctx, conn); err != nil {
		t.Fatal(err)
	}

	rows, err := conn.QueryContext(ctx, `EXPLAIN QUERY PLAN UPDATE transactions SET duplicate_of_id = NULL WHERE duplicate_of_id = 1`)
	if err != nil {
		t.Fatal(err)
	}
	defer rows.Close()
	var plans []string
	for rows.Next() {
		var id, parent, notused int
		var detail string
		if err := rows.Scan(&id, &parent, &notused, &detail); err != nil {
			t.Fatal(err)
		}
		plans = append(plans, detail)
	}
	if err := rows.Err(); err != nil {
		t.Fatal(err)
	}
	plan := strings.Join(plans, "\n")
	if !strings.Contains(plan, "transactions_duplicate_of_idx") || strings.Contains(plan, "SCAN ") {
		t.Fatalf("expected index lookup on transactions_duplicate_of_idx, got:\n%s", plan)
	}

	for _, q := range []string{
		`INSERT INTO users (id, email, password_hash) VALUES (1, 'a', '')`,
		`INSERT INTO wallet_accounts (id, user_id, name, kind) VALUES (1, 1, 'Cash', 'cash')`,
		`INSERT INTO transactions (id, user_id, kind, amount, account_id, occurred_at) VALUES (1, 1, 'expense', 100, 1, '2026-01-01 00:00:00+00:00')`,
		`INSERT INTO transactions (id, user_id, kind, amount, account_id, occurred_at, duplicate_of_id) VALUES (2, 1, 'expense', 100, 1, '2026-01-01 00:00:00+00:00', 1)`,
	} {
		if _, err := conn.ExecContext(ctx, q); err != nil {
			t.Fatal(err)
		}
	}
	if _, err := conn.ExecContext(ctx, `DELETE FROM transactions WHERE id = 1`); err != nil {
		t.Fatal(err)
	}
	var dup sql.NullInt64
	if err := conn.QueryRowContext(ctx, `SELECT duplicate_of_id FROM transactions WHERE id = 2`).Scan(&dup); err != nil {
		t.Fatal(err)
	}
	if dup.Valid {
		t.Fatalf("duplicate_of_id = %d after target delete, want NULL", dup.Int64)
	}
}
