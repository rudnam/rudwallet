// Package db opens the app's SQLite database, applies schema migrations, and
// holds the errors every store shares.
//
// SQLite runs inside the app process (pure Go, no cgo), in WAL mode, so reads
// never wait for writes. The file lives on the app's /data volume; Litestream
// on the host streams every change to S3 (rudnam/rudnam-infra).
package db

import (
	"context"
	"database/sql"
	"database/sql/driver"
	"embed"
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"time"

	"modernc.org/sqlite"
	sqlite3 "modernc.org/sqlite/lib"
)

// ErrNotFound is returned by stores when a row does not exist (or belongs to
// someone else, which callers must not be able to tell apart).
var ErrNotFound = errors.New("not found")

// IsUniqueViolation reports whether err is a UNIQUE or PRIMARY KEY constraint error.
func IsUniqueViolation(err error) bool {
	var e *sqlite.Error
	if !errors.As(err, &e) {
		return false
	}
	code := e.Code()
	return code == sqlite3.SQLITE_CONSTRAINT_UNIQUE || code == sqlite3.SQLITE_CONSTRAINT_PRIMARYKEY
}

// SQLite's own lower() changes only A–Z. PostgreSQL's changed every letter,
// and records' tags are matched, and searched, ignoring case in any script
// ("CAFÉ" is "café"), so lower() here is Go's.
func init() {
	sqlite.MustRegisterDeterministicScalarFunction("lower", 1, func(_ *sqlite.FunctionContext, args []driver.Value) (driver.Value, error) {
		if s, ok := args[0].(string); ok {
			return strings.ToLower(s), nil
		}
		return args[0], nil
	})
}

// Now is the current time in UTC. Timestamps are stored as UTC text, which
// sorts and compares correctly only if every one of them is UTC, so store
// times made from Now (or converted with .UTC()).
func Now() time.Time { return time.Now().UTC() }

//go:embed migrations/*.sql
var migrationFiles embed.FS

// Open opens (creating if needed) the database file at path.
//
// Every transaction starts with BEGIN IMMEDIATE, so a transaction that will
// write takes the write lock up front instead of failing halfway; other
// writers wait for it (busy_timeout) rather than erroring. With the few writes
// a minute these apps make, one pool for reads and writes is enough.
func Open(ctx context.Context, path string) (*sql.DB, error) {
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		return nil, fmt.Errorf("create database folder: %w", err)
	}
	dsn := "file:" + path +
		"?_pragma=journal_mode(WAL)" +
		"&_pragma=synchronous(NORMAL)" +
		"&_pragma=busy_timeout(5000)" +
		"&_pragma=foreign_keys(1)" +
		"&_txlock=immediate" +
		// Times as '2006-01-02 15:04:05.999999999+00:00' (UTC from db.Now()),
		// the form SQLite's own date functions and rudnam-pg2sqlite write,
		// so stored times compare correctly as text.
		"&_time_format=sqlite" +
		// Every time is written as UTC, whatever its zone, so stored times compare
		// as text: a record's time arrives in the phone's zone.
		"&_timezone=UTC"
	conn, err := sql.Open("sqlite", dsn)
	if err != nil {
		return nil, fmt.Errorf("open database: %w", err)
	}
	conn.SetMaxOpenConns(4)
	conn.SetConnMaxIdleTime(5 * time.Minute)
	if err := conn.PingContext(ctx); err != nil {
		conn.Close()
		return nil, fmt.Errorf("open %s: %w", path, err)
	}
	return conn, nil
}

// Migrate applies every embedded migration that has not run yet, in file-name
// order, each in its own transaction.
//
// Migrations only go forward. While old and new versions of the app run side
// by side (a deploy), the old one must still work on the new schema: add
// columns and tables first, and remove them in a later release.
func Migrate(ctx context.Context, conn *sql.DB) error {
	if _, err := conn.ExecContext(ctx, `CREATE TABLE IF NOT EXISTS schema_migrations (
		version    INTEGER PRIMARY KEY,
		applied_at DATETIME NOT NULL)`); err != nil {
		return fmt.Errorf("create schema_migrations: %w", err)
	}

	names, err := fs.Glob(migrationFiles, "migrations/*.sql")
	if err != nil {
		return err
	}
	sort.Strings(names)

	for _, name := range names {
		base := strings.TrimPrefix(name, "migrations/")
		version, err := strconv.Atoi(strings.SplitN(base, "_", 2)[0])
		if err != nil {
			return fmt.Errorf("migration %s: file name must start with a number", base)
		}
		body, err := migrationFiles.ReadFile(name)
		if err != nil {
			return err
		}
		if err := apply(ctx, conn, version, base, string(body)); err != nil {
			return err
		}
	}
	return nil
}

// apply runs one migration unless it has run already. The check and the
// migration share a write transaction, so two processes starting at once
// (old and new during a deploy) can't both run it.
func apply(ctx context.Context, conn *sql.DB, version int, name, body string) error {
	tx, err := conn.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	var applied bool
	if err := tx.QueryRowContext(ctx,
		`SELECT EXISTS (SELECT 1 FROM schema_migrations WHERE version = ?)`, version).Scan(&applied); err != nil {
		return err
	}
	if applied {
		return nil
	}
	if _, err := tx.ExecContext(ctx, body); err != nil {
		return fmt.Errorf("migration %s: %w", name, err)
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO schema_migrations (version, applied_at) VALUES (?, ?)`, version, Now()); err != nil {
		return err
	}
	return tx.Commit()
}

// In is a list of values for `x IN (...)`: placeholders numbered from
// first ($first, $first+1, ...) and the arguments to append for them.
// SQLite has no array parameters; an empty list gives NULL, which matches
// nothing.
func In[T any](first int, vals []T) (string, []any) {
	if len(vals) == 0 {
		return "NULL", nil
	}
	ph := make([]string, len(vals))
	args := make([]any, len(vals))
	for i, v := range vals {
		ph[i] = "$" + strconv.Itoa(first+i)
		args[i] = v
	}
	return strings.Join(ph, ", "), args
}

// Day is how a calendar date is stored: 'YYYY-MM-DD' text, which compares
// correctly with the dates in the database (a time.Time would not).
func Day(t time.Time) string { return t.Format("2006-01-02") }

// TimeSQL is t as an SQL literal, stored the way the driver stores times:
// for a time in a piece of SQL shared by several queries, whose parameter
// numbers differ. Never use it for anything but times.
func TimeSQL(t time.Time) string {
	return "'" + t.UTC().Format("2006-01-02 15:04:05.999999999-07:00") + "'"
}

// NullTime scans a time that may be NULL, also from a computed column (such
// as max(created_at)), which SQLite returns as text rather than a time.
type NullTime struct {
	Time  time.Time
	Valid bool
}

func (n *NullTime) Scan(v any) error {
	switch v := v.(type) {
	case nil:
		*n = NullTime{}
		return nil
	case time.Time:
		*n = NullTime{Time: v, Valid: true}
		return nil
	case string:
		return n.parse(v)
	case []byte:
		return n.parse(string(v))
	}
	return fmt.Errorf("db.NullTime: cannot scan %T", v)
}

func (n *NullTime) parse(s string) error {
	t, err := time.Parse("2006-01-02 15:04:05.999999999-07:00", s)
	if err != nil {
		return fmt.Errorf("db.NullTime: %w", err)
	}
	*n = NullTime{Time: t.UTC(), Valid: true}
	return nil
}

// Ptr is the time, or nil when it's NULL.
func (n NullTime) Ptr() *time.Time {
	if !n.Valid {
		return nil
	}
	return &n.Time
}

// JSONList passes a list to a query as one parameter, a JSON array, which
// the query reads with json_each: `id IN (SELECT value FROM json_each($2))`.
// An empty or nil list is [], which matches nothing (and NOT IN, everything).
// It is also how a list column (a JSON array in TEXT) is written.
func JSONList[T any](vals []T) string {
	if len(vals) == 0 {
		return "[]"
	}
	b, err := json.Marshal(vals)
	if err != nil {
		panic(err) // lists of numbers and strings always marshal
	}
	return string(b)
}

// ScanJSON reads a list column (a JSON array in TEXT) into *p; NULL is an
// empty list.
func ScanJSON[T any](p *[]T) sql.Scanner { return jsonScanner[T]{p} }

type jsonScanner[T any] struct{ p *[]T }

func (j jsonScanner[T]) Scan(v any) error {
	*j.p = []T{}
	switch v := v.(type) {
	case nil:
		return nil
	case string:
		return json.Unmarshal([]byte(v), j.p)
	case []byte:
		return json.Unmarshal(v, j.p)
	}
	return fmt.Errorf("db.ScanJSON: can't read %T", v)
}
