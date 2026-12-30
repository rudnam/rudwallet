package moments

import (
	"net/http"
	"slices"
	"time"

	"github.com/rudnam/wallet-app/internal/goals"
	"github.com/rudnam/wallet-app/internal/httpx"
	"github.com/rudnam/wallet-app/internal/wallet"
)

// maxStartAccounts is more than the first screens ask about.
const maxStartAccounts = 20

type startInput struct {
	Currency string         `json:"currency"`
	Accounts []startAccount `json:"accounts"`
	Goal     *startGoal     `json:"goal"`
}

type startAccount struct {
	Name    string `json:"name"`
	Kind    string `json:"kind"`
	Color   string `json:"color"`
	Balance int64  `json:"balance"`
}

type startGoal struct {
	Name    string `json:"name"`
	Icon    string `json:"icon"`
	Amount  int64  `json:"amount"`
	Monthly int64  `json:"monthly"`
	Saved   int64  `json:"saved"`
	Spends  bool   `json:"spends"`
}

// postStart sets a new wallet up from what the user said before they had
// one: their currency, what they have and what they save for. Shops the app
// knows are then filed without asking. A wallet already in use is left as
// it is: they may have signed in to an account they had.
func (s *Service) postStart(w http.ResponseWriter, r *http.Request) error {
	var in startInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	if len(in.Accounts) > maxStartAccounts {
		return httpx.Errorf(http.StatusBadRequest, "that's too many accounts")
	}
	ctx, uid := r.Context(), userID(r)
	// Its first request may be this one: the categories come in their language.
	if err := s.wallet.SetUp(ctx, uid, httpx.Language(r), in.Currency); err != nil {
		return err
	}
	used, err := s.wallet.InUse(ctx, uid)
	if err != nil {
		return err
	}
	plan, err := s.goals.Plan(ctx, uid, time.Now(), time.UTC)
	if err != nil {
		return err
	}
	if used || len(plan.Goals) > 0 {
		w.WriteHeader(http.StatusNoContent)
		return nil
	}
	// All of it is checked before any of it is kept.
	var goal goals.Goal
	if in.Goal != nil {
		goal = goals.Goal{Name: in.Goal.Name, Icon: in.Goal.Icon, Amount: in.Goal.Amount, Follows: goals.SetAside,
			Monthly: in.Goal.Monthly, Spends: in.Goal.Spends}
		if goal, err = s.goals.Check(ctx, uid, goal); err != nil {
			return forUser(err)
		}
		if in.Goal.Saved < 0 || in.Goal.Saved > in.Goal.Amount {
			return httpx.Errorf(http.StatusBadRequest, "what's saved can be up to the goal's amount")
		}
	}
	accounts := make([]wallet.Account, 0, len(in.Accounts))
	for _, a := range in.Accounts {
		checked, err := wallet.CheckAccount(wallet.Account{Name: a.Name, Kind: a.Kind, Color: a.Color, InitialBalance: a.Balance})
		if err != nil {
			return err
		}
		accounts = append(accounts, checked)
	}
	st, err := s.wallet.Settings(ctx, uid)
	if err != nil {
		return err
	}
	st.Currency, st.AutoConfirm = in.Currency, true
	if !wallet.IsCurrency(st.Currency) {
		return httpx.Errorf(http.StatusBadRequest, "currency must be a 3-letter code such as JPY")
	}
	if err := s.wallet.UpdateSettings(ctx, uid, st); err != nil {
		return forUser(err)
	}
	have, err := s.wallet.Accounts(ctx, uid)
	if err != nil {
		return err
	}
	for _, a := range accounts {
		// The Cash account every wallet starts with, or one kept by a try
		// that was cut off.
		i := slices.IndexFunc(have, func(h wallet.Account) bool { return h.Kind == a.Kind && (a.Kind == "cash" || h.Name == a.Name) })
		if i >= 0 {
			a.ID = have[i].ID
			_, err = s.wallet.UpdateAccount(ctx, uid, a)
		} else {
			_, err = s.wallet.CreateAccount(ctx, uid, a)
		}
		if err != nil {
			return forUser(err)
		}
	}
	if in.Goal != nil {
		created, err := s.goals.Create(ctx, uid, goal)
		if err != nil {
			return forUser(err)
		}
		if in.Goal.Saved > 0 {
			if _, err := s.goals.AddTo(ctx, uid, created.ID, in.Goal.Saved, time.Now()); err != nil {
				return forUser(err)
			}
		}
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}
