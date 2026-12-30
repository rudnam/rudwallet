// Package moments is when the app steps in: on payday, to share the pay out
// between the bills and the user's goals (payday.go); once a month is over,
// to look back on it and put what's left towards a goal (month.go); and at
// the very start, with what they're saving for and what they have
// (start.go). What it says is worked out from the records and goals when
// asked; only what was answered is kept.
package moments

import (
	"context"
	"database/sql"
	"errors"
	"net/http"
	"time"

	"github.com/rudnam/wallet-app/internal/account"
	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/goals"
	"github.com/rudnam/wallet-app/internal/httpx"
	"github.com/rudnam/wallet-app/internal/recurring"
	"github.com/rudnam/wallet-app/internal/wallet"
)

type Service struct {
	db        *sql.DB
	wallet    *wallet.Store
	goals     *goals.Store
	recurring *recurring.Handler
}

func New(conn *sql.DB, w *wallet.Store, g *goals.Store, r *recurring.Handler) *Service {
	return &Service{db: conn, wallet: w, goals: g, recurring: r}
}

func (s *Service) Register(mux *http.ServeMux, requireUser func(http.Handler) http.Handler) {
	route := func(pattern string, fn httpx.HandlerFunc) { mux.Handle(pattern, requireUser(fn)) }
	route("GET /api/payday", s.getPayday)
	route("POST /api/payday", s.postPayday)
	route("GET /api/month-end", s.getMonthEnd)
	route("POST /api/month-end", s.postMonthEnd)
	route("POST /api/start", s.postStart)
}

func userID(r *http.Request) int64 { return account.UserFrom(r).ID }

// answered is what the user was asked about last: the pay they shared out,
// and the month they looked back on.
func (s *Service) answered(ctx context.Context, userID int64) (shared *int64, closed *string, err error) {
	if _, err := s.wallet.Settings(ctx, userID); err != nil { // makes the row for a new user
		return nil, nil, err
	}
	err = s.db.QueryRowContext(ctx, `SELECT payday_shared, month_closed FROM user_settings WHERE user_id = $1`, userID).Scan(&shared, &closed)
	return shared, closed, err
}

// forUser turns the stores' errors into answers for the user.
func forUser(err error) error {
	var g *goals.InvalidError
	var w *wallet.InvalidError
	switch {
	case errors.Is(err, db.ErrNotFound):
		return httpx.Errorf(http.StatusNotFound, "no such goal")
	case errors.As(err, &g):
		return httpx.Errorf(http.StatusBadRequest, "%s", g.Msg)
	case errors.As(err, &w):
		return httpx.Errorf(http.StatusBadRequest, "%s", w.Msg)
	}
	return err
}

// midnight is when a day (its time zone aside) begins in zone.
func midnight(day time.Time, zone *time.Location) time.Time {
	return time.Date(day.Year(), day.Month(), day.Day(), 0, 0, 0, 0, zone)
}
