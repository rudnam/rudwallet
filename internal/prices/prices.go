// Package prices looks up what funds cost, for internal/wallet's investment
// accounts: from Mitsubishi UFJ Asset Management's public fund information
// API (https://www.am.mufg.jp/tool/webapi/), which covers its own funds,
// eMAXIS Slim among them. Only fund codes are ever sent.
package prices

import (
	"context"
	"database/sql"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"slices"
	"time"

	"golang.org/x/text/width"

	"github.com/rudnam/wallet-app/internal/db"
)

// Source is the API's address.
const Source = "https://developer.am.mufg.jp"

const (
	// maxDays is how many past days one Update asks for, with pause between
	// them: years of a fund's prices are filled in over some hours.
	maxDays = 60
	pause   = 500 * time.Millisecond
	// settled is how many days after a day without a price it's taken to be
	// a holiday, not a price that isn't out yet.
	settled = 3
	// tradeDays is how many days from a buy its price can be out.
	tradeDays = 14
)

// Prices come out in the evening, Japan time.
var jst = time.FixedZone("JST", 9*60*60)

const evening = 17

type Updater struct {
	db     *sql.DB
	url    string
	client *http.Client
	pause  time.Duration
	now    func() time.Time
	listed time.Time // when the list of all funds was last read
}

// NewUpdater returns an Updater reading from url, Source or a test's.
func NewUpdater(conn *sql.DB, url string) *Updater {
	return &Updater{db: conn, url: url, client: &http.Client{Timeout: 60 * time.Second}, pause: pause, now: time.Now}
}

// Update brings the prices up to date. Call it about every hour: it reads
// the list of every fund with its latest price once a day, and again until
// the day's prices are in, then a part of the past days still missing.
func (u *Updater) Update(ctx context.Context) error {
	if err := u.latest(ctx); err != nil {
		return fmt.Errorf("fund prices: %w", err)
	}
	if err := u.history(ctx); err != nil {
		return fmt.Errorf("past fund prices: %w", err)
	}
	return nil
}

type answer struct {
	Datasets []struct {
		Code string `json:"association_fund_cd"`
		Name string `json:"fund_name"`
		Day  string `json:"base_date"`
		// Price is null, or a dash, on a day without one.
		Price json.RawMessage `json:"nav"`
	} `json:"datasets"`
}

func (u *Updater) get(ctx context.Context, path string) (answer, error) {
	var a answer
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, u.url+path, nil)
	if err != nil {
		return a, err
	}
	resp, err := u.client.Do(req)
	if err != nil {
		return a, err
	}
	defer resp.Body.Close()
	// A day without a price is a 404 in the answer, and may be one of HTTP's.
	if resp.StatusCode != http.StatusOK && resp.StatusCode != http.StatusNotFound {
		return a, fmt.Errorf("answered %s", resp.Status)
	}
	if err := json.NewDecoder(io.LimitReader(resp.Body, 8<<20)).Decode(&a); err != nil {
		return a, fmt.Errorf("answer not understood: %w", err)
	}
	return a, nil
}

// price reads a price; 0 is none.
func price(raw json.RawMessage) int64 {
	var n float64
	if json.Unmarshal(raw, &n) != nil || n < 1 || n > 1e9 {
		return 0
	}
	return int64(n)
}

// latest reads every fund's name and latest price.
func (u *Updater) latest(ctx context.Context) error {
	now := u.now().In(jst)
	var newest sql.NullString
	if err := u.db.QueryRowContext(ctx, `SELECT max(day) FROM market_funds`).Scan(&newest); err != nil {
		return err
	}
	due := now.Weekday() != time.Saturday && now.Weekday() != time.Sunday && now.Hour() >= evening && newest.String < db.Day(now)
	if newest.Valid && !due && now.Sub(u.listed) < 24*time.Hour {
		return nil
	}
	a, err := u.get(ctx, "/fund_information_all_latest/")
	if err != nil {
		return err
	}
	tx, err := u.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	n := 0
	for _, f := range a.Datasets {
		p := price(f.Price)
		day, err := time.Parse("20060102", f.Day)
		if f.Code == "" || f.Name == "" || p == 0 || err != nil {
			continue
		}
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO market_funds (code, name, price, day) VALUES ($1, $2, $3, $4)
			 ON CONFLICT (code) DO UPDATE SET name = EXCLUDED.name, price = EXCLUDED.price, day = EXCLUDED.day`,
			f.Code, width.Fold.String(f.Name), p, db.Day(day)); err != nil {
			return err
		}
		n++
	}
	if n == 0 {
		return fmt.Errorf("the list has no funds")
	}
	if _, err := tx.ExecContext(ctx,
		`INSERT INTO market_prices (code, day, price)
		 SELECT m.code, m.day, m.price FROM market_funds m WHERE m.code IN (SELECT f.code FROM funds f)
		 ON CONFLICT (code, day) DO UPDATE SET price = EXCLUDED.price`); err != nil {
		return err
	}
	if err := tx.Commit(); err != nil {
		return err
	}
	u.listed = now
	return nil
}

type fundDay struct{ code, day string }

// missing lists the past days held funds have no price for yet, since they
// were first bought: those that say what a buy got first, then the newest.
func (u *Updater) missing(ctx context.Context) ([]fundDay, error) {
	bought := map[string][]time.Time{}
	rows, err := u.db.QueryContext(ctx,
		`SELECT f.code, f.created_at, 0 FROM funds f WHERE f.code <> ''
		 UNION ALL
		 SELECT f.code, t.occurred_at, 1 FROM transactions t JOIN funds f ON f.id = t.fund_id WHERE f.code <> ''`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	first := map[string]time.Time{}
	for rows.Next() {
		var code string
		var at time.Time
		var buy bool
		if err := rows.Scan(&code, &at, &buy); err != nil {
			return nil, err
		}
		at = at.In(jst)
		if f, ok := first[code]; !ok || at.Before(f) {
			first[code] = at
		}
		if buy {
			bought[code] = append(bought[code], at)
		}
	}
	if err := rows.Err(); err != nil {
		return nil, err
	}
	rows.Close()

	known := map[fundDay]bool{}
	have, err := u.db.QueryContext(ctx, `SELECT code, day FROM market_prices`)
	if err != nil {
		return nil, err
	}
	defer have.Close()
	for have.Next() {
		var k fundDay
		if err := have.Scan(&k.code, &k.day); err != nil {
			return nil, err
		}
		known[k] = true
	}
	if err := have.Err(); err != nil {
		return nil, err
	}

	today := u.now().In(jst)
	var need, rest []fundDay
	for code, from := range first {
		// A mistyped year shouldn't ask for a century.
		if oldest := today.AddDate(-10, 0, 0); from.Before(oldest) {
			from = oldest
		}
		start := time.Date(from.Year(), from.Month(), from.Day(), 0, 0, 0, 0, jst)
		for day := start; day.Before(today.AddDate(0, 0, -1)); day = day.AddDate(0, 0, 1) {
			k := fundDay{code, db.Day(day)}
			if day.Weekday() == time.Saturday || day.Weekday() == time.Sunday || known[k] {
				continue
			}
			end := day.AddDate(0, 0, 1)
			if slices.ContainsFunc(bought[code], func(t time.Time) bool { return t.Before(end) && t.AddDate(0, 0, tradeDays).After(day) }) {
				need = append(need, k)
			} else {
				rest = append(rest, k)
			}
		}
	}
	newest := func(a, b fundDay) int {
		if a.day != b.day {
			if a.day > b.day {
				return -1
			}
			return 1
		}
		return 0
	}
	slices.SortFunc(need, newest)
	slices.SortFunc(rest, newest)
	return append(need, rest...), nil
}

func (u *Updater) history(ctx context.Context) error {
	days, err := u.missing(ctx)
	if err != nil {
		return err
	}
	holiday := db.Day(u.now().In(jst).AddDate(0, 0, -settled))
	for i, k := range days[:min(len(days), maxDays)] {
		if i > 0 {
			select {
			case <-time.After(u.pause):
			case <-ctx.Done():
				return ctx.Err()
			}
		}
		day, err := time.Parse(time.DateOnly, k.day)
		if err != nil {
			return err
		}
		a, err := u.get(ctx, "/fund_information_date/association_fund_cd/"+k.code+"/base_date/"+day.Format("20060102"))
		if err != nil {
			return err
		}
		var p *int64
		if len(a.Datasets) > 0 {
			if n := price(a.Datasets[0].Price); n > 0 {
				p = &n
			}
		}
		if p == nil && k.day > holiday {
			continue // it may still come out
		}
		if _, err := u.db.ExecContext(ctx,
			`INSERT INTO market_prices (code, day, price) VALUES ($1, $2, $3)
			 ON CONFLICT (code, day) DO UPDATE SET price = EXCLUDED.price`, k.code, k.day, p); err != nil {
			return err
		}
	}
	return nil
}
