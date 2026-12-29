package server_test

import (
	"context"
	"testing"
	"testing/fstest"
	"time"

	"github.com/rudnam/wallet-app/internal/config"
	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/server"
	"github.com/rudnam/wallet-app/internal/testdb"
)

// What is kept for a while goes by itself, with nobody using the app; what
// is still within its time stays.
func TestCleanUp(t *testing.T) {
	t.Parallel()
	conn := testdb.Open(t)
	exec := func(q string, args ...any) {
		t.Helper()
		if _, err := conn.Exec(q, args...); err != nil {
			t.Fatal(err)
		}
	}
	now := db.Now()
	old, recent := now.Add(-4*24*time.Hour), now.Add(-time.Hour)
	exec(`INSERT INTO users (id, email, password_hash) VALUES (1, 'a@example.com', '')`)
	exec(`INSERT INTO wallet_accounts (id, user_id, name, kind) VALUES (1, 1, 'Cash', 'cash')`)
	exec(`INSERT INTO users (email, password_hash, demo_expires_at) VALUES ('old', '', $1), ('new', '', $2)`, old, now.Add(time.Hour))
	exec(`INSERT INTO payment_notifications (user_id, dedup_key, package, body, posted_at, status, created_at)
		VALUES (1, 'old', 'com.bank', 'hello', $1, 'ignored', $1), (1, 'new', 'com.bank', 'hello', $2, 'ignored', $2)`, old, recent)
	exec(`INSERT INTO deleted_transactions (id, user_id, kind, amount, account_id, occurred_at, payee, note, status, source, source_label, created_at, deleted_at, set_aside)
		VALUES (1, 1, 'expense', 1, 1, $1, '', '', '', '', '', $1, $1, false),
		       (2, 1, 'expense', 1, 1, $1, '', '', '', '', '', $1, $2, false),
		       (3, 1, 'expense', 1, 1, $1, '', '', '', '', '', $1, $1, true)`, old, recent)

	app := server.New(config.Config{}, conn, fstest.MapFS{}, "test")
	ctx, stop := context.WithCancel(context.Background())
	done := make(chan struct{})
	go func() { app.RunHourly(ctx); close(done) }()
	defer func() { stop(); <-done }()

	for what, q := range map[string]string{
		"only the demo still going": `SELECT group_concat(email) = 'new' FROM users WHERE demo_expires_at IS NOT NULL`,
		"only the recent text":      `SELECT group_concat(dedup_key) = 'new' FROM payment_notifications WHERE body <> ''`,
		"only the trash still kept": `SELECT group_concat(id) = '2,3' FROM (SELECT id FROM deleted_transactions ORDER BY id)`,
	} {
		ok := false
		for deadline := time.Now().Add(5 * time.Second); !ok && time.Now().Before(deadline); time.Sleep(5 * time.Millisecond) {
			if err := conn.QueryRow(q).Scan(&ok); err != nil {
				t.Fatalf("%s: %v", what, err)
			}
		}
		if !ok {
			t.Errorf("after cleaning up: want %s", what)
		}
	}
}

// Opening the wallet doesn't wait for a long write, such as an import.
func TestReadsDontWaitForWrites(t *testing.T) {
	t.Parallel()
	ts, conn := newTestServerDB(t)
	c := newClient(t, ts)
	c.signup("a@example.com")
	overview(t, c)
	tx, err := conn.Begin() // takes the write lock (internal/db)
	if err != nil {
		t.Fatal(err)
	}
	defer tx.Rollback()
	start := time.Now()
	if code := c.do("GET", "/api/wallet", nil, nil); code != 200 || time.Since(start) > 2*time.Second {
		t.Errorf("wallet during a write: %d after %v", code, time.Since(start))
	}
}
