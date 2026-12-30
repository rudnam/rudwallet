// Package widget serves the Android app's home screen widgets
// (android/app/src/main/java/com/rudnam/wallet/widget): one summary of the
// month that they all draw from. The widgets sign in with the app's own
// session token (see internal/account/app.go).
package widget

import (
	"net/http"
	"time"

	"github.com/rudnam/wallet-app/internal/account"
	"github.com/rudnam/wallet-app/internal/goals"
	"github.com/rudnam/wallet-app/internal/httpx"
	"github.com/rudnam/wallet-app/internal/wallet"
)

type Handler struct {
	wallet *wallet.Store
	goals  *goals.Store
}

func NewHandler(ws *wallet.Store, gs *goals.Store) *Handler { return &Handler{wallet: ws, goals: gs} }

func (h *Handler) Register(mux *http.ServeMux, requireUser func(http.Handler) http.Handler) {
	mux.Handle("GET /api/widget", requireUser(httpx.HandlerFunc(h.summary)))
}

// Budget is a monthly budget and what has gone against it.
type Budget struct {
	Name   string `json:"name"`
	Amount int64  `json:"amount"`
	Spent  int64  `json:"spent"`
}

// Account is an active account shown in the Net worth widget.
type Account struct {
	Name    string `json:"name"`
	Kind    string `json:"kind"`
	Balance int64  `json:"balance"`
	Color   string `json:"color"`
}

// Goal is an active goal shown in the Goals widget.
type Goal struct {
	Name   string `json:"name"`
	Amount int64  `json:"amount"`
	Saved  int64  `json:"saved"`
}

// Summary is what the widgets show: "This month" all but Budgets, and
// "Budgets" those, plus active accounts and goals.
type Summary struct {
	Currency         string `json:"currency"`
	CurrencyExponent int    `json:"currency_exponent"`
	// Spent is confirmed expenses in the month.
	Spent int64 `json:"spent"`
	// Balance is the total of the accounts that aren't archived.
	Balance int64 `json:"balance"`
	// Budget is the first budget for all expenses, if there is one.
	Budget *Budget `json:"budget"`
	// Budgets are all of them, in the order the web app lists them.
	Budgets     []Budget  `json:"budgets"`
	Accounts    []Account `json:"accounts"`
	Goals       []Goal    `json:"goals"`
	ReviewCount int       `json:"review_count"`
}

// summary answers the widgets, which send the app's session token and the
// month as from and to, in the phone's time zone like the web app.
func (h *Handler) summary(w http.ResponseWriter, r *http.Request) error {
	userID := account.UserFrom(r).ID
	from, err1 := time.Parse(time.RFC3339, r.URL.Query().Get("from"))
	to, err2 := time.Parse(time.RFC3339, r.URL.Query().Get("to"))
	if err1 != nil || err2 != nil || !to.After(from) {
		return httpx.Errorf(http.StatusBadRequest, "from and to must be RFC 3339 times, from first")
	}

	ctx := r.Context()
	o, err := h.wallet.Overview(ctx, userID)
	if err != nil {
		return err
	}
	budgets, err := h.wallet.Budgets(ctx, userID)
	if err != nil {
		return err
	}
	spending, err := h.wallet.Spending(ctx, userID, from, to)
	if err != nil {
		return err
	}
	s := Summary{
		Currency:         o.Settings.Currency,
		CurrencyExponent: o.Settings.CurrencyExponent,
		Accounts:         []Account{},
		Goals:            []Goal{},
		ReviewCount:      o.ReviewCount,
	}
	for _, a := range o.Accounts {
		if !a.Archived {
			s.Balance += a.Balance
			s.Accounts = append(s.Accounts, Account{Name: a.Name, Kind: a.Kind, Balance: a.Balance, Color: a.Color})
		}
	}
	if h.goals != nil {
		if plan, err := h.goals.Plan(ctx, userID, time.Now(), from.Location()); err == nil {
			for _, g := range plan.Goals {
				if g.DoneAt == nil {
					s.Goals = append(s.Goals, Goal{Name: g.Name, Amount: g.Amount, Saved: g.Saved})
				}
			}
		}
	}
	for _, n := range spending {
		s.Spent += n
	}
	// A main category's budget counts its subcategories too.
	withSubs := map[int64]int64{}
	for _, c := range o.Categories {
		withSubs[c.ID] += spending[c.ID]
		if c.ParentID != nil {
			withSubs[*c.ParentID] += spending[c.ID]
		}
	}
	s.Budgets = []Budget{}
	for _, b := range budgets {
		spent := s.Spent
		if b.CategoryID != nil {
			spent = withSubs[*b.CategoryID]
		} else if s.Budget == nil {
			s.Budget = &Budget{Name: b.Name, Amount: b.Amount, Spent: spent}
		}
		s.Budgets = append(s.Budgets, Budget{Name: b.Name, Amount: b.Amount, Spent: spent})
	}
	httpx.WriteJSON(w, http.StatusOK, s)
	return nil
}
