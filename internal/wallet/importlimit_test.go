package wallet

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"testing/synctest"
	"time"

	"github.com/rudnam/wallet-app/internal/httpx"
)

// Files are imported one at a time: a second waits for the first, and is
// told to try again if that takes too long.
func TestImportsTakeTurns(t *testing.T) {
	t.Parallel()
	synctest.Test(t, func(t *testing.T) {
		h := NewHandler(nil)
		running, most := 0, 0
		takes := func(d time.Duration) http.Handler {
			return h.oneAtATime(func(http.ResponseWriter, *http.Request) error {
				running++
				most = max(most, running)
				time.Sleep(d)
				running--
				return nil
			})
		}
		send := func(d time.Duration) *httptest.ResponseRecorder {
			rec := httptest.NewRecorder()
			go takes(d).ServeHTTP(rec, httptest.NewRequest("POST", "/api/import/bank", nil))
			synctest.Wait()
			return rec
		}

		first, second := send(importWait/2), send(importWait*3)
		time.Sleep(importWait) // the first has ended, and the second runs
		third := send(0)
		time.Sleep(importWait * 3)
		synctest.Wait()
		if first.Code != 200 || second.Code != 200 || most != 1 {
			t.Errorf("first %d, second %d, %d at once; want both done, one at a time", first.Code, second.Code, most)
		}
		if third.Code != http.StatusServiceUnavailable {
			t.Errorf("third: %d, want 503 after waiting", third.Code)
		}
		if last := send(0); last.Code != 200 {
			t.Errorf("once all are done: %d", last.Code)
		}
	})
}

func TestImportSizeLimit(t *testing.T) {
	t.Parallel()
	for size, want := range map[int]bool{maxImport: true, maxImport + 1: false} {
		r := httptest.NewRequest("POST", "/api/import/bank", strings.NewReader(strings.Repeat("x", size)))
		r.Header.Set("Content-Type", "text/csv")
		_, err := readCSV(httptest.NewRecorder(), r)
		if e, _ := err.(*httpx.Error); (err == nil) != want || !want && e.Status != http.StatusRequestEntityTooLarge {
			t.Errorf("%d bytes: %v", size, err)
		}
	}
	if err := checkImportSize([]byte(strings.Repeat("a\n", maxImportLines))); err != nil {
		t.Errorf("as many lines as fit: %v", err)
	}
	if err := checkImportSize([]byte(strings.Repeat("a\n", maxImportLines+1))); err == nil {
		t.Error("too many lines: accepted")
	}
}
