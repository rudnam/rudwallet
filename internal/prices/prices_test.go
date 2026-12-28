package prices

import (
	"context"
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/rudnam/wallet-app/internal/testdb"
)

func TestUpdate(t *testing.T) {
	conn := testdb.Open(t)
	lists, asked := 0, []string{}
	today := "20261104"
	api := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path == "/fund_information_all_latest/" {
			lists++
			fmt.Fprintf(w, `{"datasets":[{"association_fund_cd":"A1","fund_name":"ｅＭＡＸＩＳ　Ｓｌｉｍ","nav":44419,"base_date":%q},
				{"association_fund_cd":"B2","fund_name":"No price","nav":"-","base_date":%q}]}`, today, today)
			return
		}
		day := r.URL.Path[strings.LastIndex(r.URL.Path, "/")+1:]
		asked = append(asked, day)
		if day == "20261103" { // a holiday
			w.WriteHeader(404)
			fmt.Fprint(w, `{"datasets":null}`)
			return
		}
		fmt.Fprintf(w, `{"datasets":[{"association_fund_cd":"A1","fund_name":"x","nav":40000,"base_date":%q}]}`, day)
	}))
	defer api.Close()
	u := NewUpdater(conn, api.URL)
	u.pause = 0
	at := func(s string) {
		now, err := time.ParseInLocation("2006-01-02 15:04", s, jst)
		if err != nil {
			t.Fatal(err)
		}
		u.now = func() time.Time { return now }
	}
	update := func() {
		t.Helper()
		if err := u.Update(context.Background()); err != nil {
			t.Fatal(err)
		}
	}

	at("2026-11-04 12:00") // Wednesday
	update()
	var name string
	if err := conn.QueryRow(`SELECT name FROM market_funds`).Scan(&name); err != nil || name != "eMAXIS Slim" {
		t.Fatalf("names: %q %v", name, err)
	}
	update()
	if lists != 1 || len(asked) != 0 {
		t.Errorf("read the list %d times, and %v, with nobody holding any", lists, asked)
	}

	// Someone bought it on Thursday, October 29.
	for _, q := range []string{
		`INSERT INTO users (id, email, password_hash) VALUES (1, 'a@example.com', '')`,
		`INSERT INTO wallet_accounts (id, user_id, name, kind, invests) VALUES (1, 1, 'Bank', 'bank', false), (2, 1, 'Broker', 'other', true)`,
		`INSERT INTO funds (id, user_id, account_id, name, code, created_at) VALUES (1, 1, 2, 'Slim', 'A1', '2026-11-04 03:00:00+00:00')`,
		`INSERT INTO transactions (user_id, kind, amount, account_id, to_account_id, fund_id, occurred_at) VALUES (1, 'transfer', 100, 1, 2, 1, '2026-10-29 03:00:00+00:00')`,
	} {
		if _, err := conn.Exec(q); err != nil {
			t.Fatal(err)
		}
	}
	at("2026-11-05 18:00")
	today = "20261105"
	update()
	if got := strings.Join(asked, " "); got != "20261103 20261102 20261030 20261029" && got != "20261104 20261103 20261102 20261030 20261029" {
		t.Errorf("asked for %s", got)
	}
	var days, priced int
	conn.QueryRow(`SELECT count(*), count(price) FROM market_prices`).Scan(&days, &priced)
	if lists != 2 || priced < 4 {
		t.Errorf("%d lists, %d of %d days priced", lists, priced, days)
	}
	// The holiday isn't asked for once it's surely one.
	at("2026-11-09 12:00")
	update()
	asked = nil
	update()
	for _, d := range asked {
		if d == "20261103" {
			t.Errorf("asked again: %v", asked)
		}
	}
}
