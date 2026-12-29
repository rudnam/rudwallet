package db

import (
	"context"
	"database/sql"
	"path/filepath"
	"strconv"
	"strings"
	"testing"
	"time"
)

// Two branches can each add the next migration number and merge without a
// git conflict. Migrate would then run only the first file of that number,
// and silently skip the other on every database that already ran it. CI
// runs on a pull request merged with main, so this catches the clash there.
func TestMigrationNumbersAreUnique(t *testing.T) {
	t.Parallel()
	entries, err := migrationFiles.ReadDir("migrations")
	if err != nil {
		t.Fatal(err)
	}
	seen := map[int]string{}
	for _, e := range entries {
		version, err := strconv.Atoi(strings.SplitN(e.Name(), "_", 2)[0])
		if err != nil {
			t.Errorf("%s: a migration's name must start with its number, e.g. 009_name.sql", e.Name())
			continue
		}
		if other, ok := seen[version]; ok {
			t.Errorf("%s and %s share number %d: renumber the new one above the highest", other, e.Name(), version)
		}
		seen[version] = e.Name()
	}
}

func TestLowerFoldsEveryLetter(t *testing.T) {
	t.Parallel()
	conn, err := Open(context.Background(), filepath.Join(t.TempDir(), "app.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	var got string
	var null sql.NullString
	if err := conn.QueryRow(`SELECT lower('CAFÉ Ωmega'), lower(NULL)`).Scan(&got, &null); err != nil {
		t.Fatal(err)
	}
	if got != "café ωmega" || null.Valid {
		t.Errorf("lower = %q, %v; want \"café ωmega\", NULL", got, null)
	}
}

func TestTimesAreStoredAsUTC(t *testing.T) {
	t.Parallel()
	conn, err := Open(context.Background(), filepath.Join(t.TempDir(), "app.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer conn.Close()
	jst := time.Date(2026, 12, 19, 9, 30, 0, 0, time.FixedZone("JST", 9*3600))
	var text string
	var back time.Time
	if _, err := conn.Exec(`CREATE TABLE times (at DATETIME)`); err != nil {
		t.Fatal(err)
	}
	if _, err := conn.Exec(`INSERT INTO times VALUES ($1)`, jst); err != nil {
		t.Fatal(err)
	}
	if err := conn.QueryRow(`SELECT CAST(at AS TEXT), at FROM times`).Scan(&text, &back); err != nil {
		t.Fatal(err)
	}
	if text != "2026-12-19 00:30:00+00:00" || !back.Equal(jst) {
		t.Errorf("stored %q, read back %v; want 2026-12-19 00:30:00+00:00, %v", text, back, jst)
	}
}
