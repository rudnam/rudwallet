package db

import (
	"context"
	"path/filepath"
	"testing"
	"time"
)

// Deleting a record looks for the ones that point at it: by index, not by
// reading every record, which takes seconds for a thousand.
func TestDeletingManyRecordsIsQuick(t *testing.T) {
	ctx := context.Background()
	conn, err := Open(ctx, filepath.Join(t.TempDir(), "app.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	if err := Migrate(ctx, conn); err != nil {
		t.Fatal(err)
	}
	for _, q := range []string{
		`INSERT INTO users (id, email, password_hash) VALUES (1, 'a', '')`,
		`INSERT INTO wallet_accounts (id, user_id, name, kind) VALUES (1, 1, 'Cash', 'cash')`,
		`WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i+1 FROM n WHERE i < 20000)
		 INSERT INTO transactions (user_id, kind, amount, account_id, occurred_at) SELECT 1, 'expense', i, 1, '2026-01-01 00:00:00+00:00' FROM n`,
	} {
		if _, err := conn.Exec(q); err != nil {
			t.Fatal(err)
		}
	}
	start := time.Now()
	if _, err := conn.Exec(`DELETE FROM transactions WHERE id <= 5000`); err != nil {
		t.Fatal(err)
	}
	if took := time.Since(start); took > 3*time.Second {
		t.Errorf("deleting 5,000 of 20,000 records took %v", took)
	}
}
