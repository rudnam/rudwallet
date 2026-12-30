package goals

import (
	"errors"
	"net/http"
	"strconv"
	"time"

	"github.com/rudnam/wallet-app/internal/account"
	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/httpx"
)

type Handler struct{ store *Store }

func NewHandler(st *Store) *Handler { return &Handler{store: st} }

func (h *Handler) Register(mux *http.ServeMux, requireUser func(http.Handler) http.Handler) {
	route := func(pattern string, fn httpx.HandlerFunc) { mux.Handle(pattern, requireUser(fn)) }
	route("GET /api/plan", h.plan)
	route("PUT /api/plan", h.setSettings)
	route("POST /api/goals", h.create)
	route("PUT /api/goals/{id}", h.update)
	route("DELETE /api/goals/{id}", h.delete)
	route("POST /api/goals/{id}/deposits", h.addTo)
	route("DELETE /api/goals/{id}/deposits/{deposit}", h.deleteDeposit)
}

func userID(r *http.Request) int64 { return account.UserFrom(r).ID }

func pathID(r *http.Request, key, what string) (int64, error) {
	id, err := strconv.ParseInt(r.PathValue(key), 10, 64)
	if err != nil || id <= 0 {
		return 0, httpx.Errorf(http.StatusNotFound, "no such %s", what)
	}
	return id, nil
}

// storeErr turns the store's errors into answers for the user.
func storeErr(err error, what string) error {
	var inv *InvalidError
	switch {
	case errors.Is(err, db.ErrNotFound):
		return httpx.Errorf(http.StatusNotFound, "no such %s", what)
	case errors.As(err, &inv):
		return httpx.Errorf(http.StatusBadRequest, "%s", inv.Msg)
	}
	return err
}

func (h *Handler) plan(w http.ResponseWriter, r *http.Request) error {
	zone, err := httpx.Zone(r)
	if err != nil {
		return err
	}
	p, err := h.store.Plan(r.Context(), userID(r), time.Now(), zone)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, p)
	return nil
}

func (h *Handler) setSettings(w http.ResponseWriter, r *http.Request) error {
	var in Settings
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	if err := h.store.SetSettings(r.Context(), userID(r), in); err != nil {
		return storeErr(err, "plan")
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}

type goalInput struct {
	Name      string `json:"name"`
	Icon      string `json:"icon"`
	Amount    int64  `json:"amount"`
	Follows   string `json:"follows"`
	AccountID *int64 `json:"account_id"`
	Monthly   int64  `json:"monthly"`
	AddDay    *int   `json:"add_day"`
	Spends    bool   `json:"spends"`
	Done      bool   `json:"done"`
}

func (in goalInput) goal() Goal {
	return Goal{Name: in.Name, Icon: in.Icon, Amount: in.Amount, Follows: in.Follows, AccountID: in.AccountID,
		Monthly: in.Monthly, AddDay: in.AddDay, Spends: in.Spends}
}

func (h *Handler) create(w http.ResponseWriter, r *http.Request) error {
	var in goalInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	g, err := h.store.Create(r.Context(), userID(r), in.goal())
	if err != nil {
		return storeErr(err, "goal")
	}
	httpx.WriteJSON(w, http.StatusCreated, g)
	return nil
}

func (h *Handler) update(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "id", "goal")
	if err != nil {
		return err
	}
	var in goalInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	g := in.goal()
	g.ID = id
	if g, err = h.store.Update(r.Context(), userID(r), g, in.Done); err != nil {
		return storeErr(err, "goal")
	}
	httpx.WriteJSON(w, http.StatusOK, g)
	return nil
}

func (h *Handler) delete(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "id", "goal")
	if err != nil {
		return err
	}
	if err := h.store.Delete(r.Context(), userID(r), id); err != nil {
		return storeErr(err, "goal")
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}

func (h *Handler) addTo(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "id", "goal")
	if err != nil {
		return err
	}
	var in struct {
		Amount int64      `json:"amount"`
		At     *time.Time `json:"at"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	at := time.Now()
	if in.At != nil {
		at = *in.At
	}
	g, err := h.store.AddTo(r.Context(), userID(r), id, in.Amount, at)
	if err != nil {
		return storeErr(err, "goal")
	}
	httpx.WriteJSON(w, http.StatusCreated, g)
	return nil
}

func (h *Handler) deleteDeposit(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "id", "goal")
	if err != nil {
		return err
	}
	deposit, err := pathID(r, "deposit", "entry")
	if err != nil {
		return err
	}
	if err := h.store.DeleteDeposit(r.Context(), userID(r), id, deposit); err != nil {
		return storeErr(err, "entry")
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}
