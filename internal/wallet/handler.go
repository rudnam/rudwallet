package wallet

import (
	"bytes"
	"encoding/json"
	"errors"
	"io"
	"mime"
	"net/http"
	"regexp"
	"slices"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"github.com/rudnam/wallet-app/internal/account"
	"github.com/rudnam/wallet-app/internal/db"
	"github.com/rudnam/wallet-app/internal/httpx"
)

const (
	maxName = 60
	maxText = 500
	// A UUID is 36.
	maxClientID = 64
	// maxAmount keeps sums far from overflowing (a trillion yen).
	maxAmount = 1_000_000_000_000
	// maxImport is the largest CSV accepted, some 20,000 records. Reading one
	// takes many times its size in memory, which the server has little of
	// (deploy/aws.yml), so files are also read one at a time.
	maxImport = 2 << 20
	// maxImportLines bounds the records in it: many short ones take the most memory.
	maxImportLines = 40_000
	// importWait is how long an import waits for the one before it.
	importWait = 10 * time.Second
)

type Handler struct {
	store *Store
	// importing holds a place for the one file being imported or previewed.
	importing chan struct{}
}

func NewHandler(st *Store) *Handler { return &Handler{store: st, importing: make(chan struct{}, 1)} }

// oneAtATime runs a file's import, or its preview, once no other is
// running, from before the file is read into memory until it's answered.
func (h *Handler) oneAtATime(fn httpx.HandlerFunc) httpx.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) error {
		wait := time.NewTimer(importWait)
		defer wait.Stop()
		select {
		case h.importing <- struct{}{}:
			defer func() { <-h.importing }()
			return fn(w, r)
		case <-wait.C:
			return httpx.Errorf(http.StatusServiceUnavailable, "another file is being imported; try again in a moment")
		case <-r.Context().Done():
			return r.Context().Err()
		}
	}
}

func (h *Handler) Register(mux *http.ServeMux, requireUser func(http.Handler) http.Handler) {
	route := func(pattern string, fn httpx.HandlerFunc) { mux.Handle(pattern, requireUser(fn)) }
	route("GET /api/wallet", h.overview)
	route("PUT /api/settings", h.updateSettings)

	route("POST /api/accounts", h.createAccount)
	route("PUT /api/accounts/order", h.setAccountOrder)
	route("PUT /api/accounts/{id}", h.updateAccount)
	route("DELETE /api/accounts/{id}", h.deleteAccount)
	route("POST /api/accounts/{id}/reconcile", h.reconcileAccount)
	route("GET /api/accounts/{id}/investments", h.investments)
	route("POST /api/accounts/{id}/funds", h.createFund)
	route("GET /api/funds/search", h.searchFunds)
	route("PUT /api/funds/{id}", h.updateFund)
	route("PUT /api/funds/{id}/value", h.setFundValue)
	route("DELETE /api/funds/{id}", h.deleteFund)

	route("GET /api/categories/missing", h.missingCategories)
	route("GET /api/categories/regroup", h.regroupOffer)
	route("POST /api/categories/regroup", h.regroup)
	route("GET /api/categories/refresh", h.refreshOffer)
	route("POST /api/categories/refresh", h.refresh)
	route("GET /api/categories/extra", h.extraCategories)
	route("POST /api/categories", h.createCategory)
	route("PUT /api/categories/{id}", h.updateCategory)
	route("DELETE /api/categories/{id}", h.deleteCategory)

	route("GET /api/transactions", h.listTransactions)
	route("POST /api/transactions", h.createTransaction)
	route("POST /api/transactions/bulk", h.bulkTransactions)
	route("POST /api/transactions/restore", h.restoreTransactions)
	route("GET /api/transactions/duplicates", h.listSetAside)
	route("PUT /api/transactions/{id}", h.updateTransaction)
	route("DELETE /api/transactions/{id}", h.deleteTransaction)
	route("POST /api/transactions/{id}/file", h.fileTransaction)
	route("GET /api/transactions/again", h.again)
	route("GET /api/shops", h.shop)
	route("PUT /api/shops/category", h.fileShop)
	route("GET /api/tags", h.listTags)

	route("GET /api/rules", h.rules)
	route("PUT /api/rules/payees", h.setPayeeRule)
	route("DELETE /api/rules/payees", h.deletePayeeRule)
	route("PUT /api/rules/cards", h.setCardRule)
	route("DELETE /api/rules/cards", h.deleteCardRule)
	route("GET /api/stats", h.stats)
	route("GET /api/worth", h.worth)

	route("GET /api/budgets", h.listBudgets)
	route("POST /api/budgets", h.createBudget)
	route("PUT /api/budgets/{id}", h.updateBudget)
	route("DELETE /api/budgets/{id}", h.deleteBudget)

	route("POST /api/import/budgetbakers", h.oneAtATime(h.importBudgetBakers))
	route("POST /api/import/paypay", h.oneAtATime(h.importPayPay))
	route("POST /api/import/mufg", h.oneAtATime(h.importStatement(statementMUFG)))
	route("POST /api/import/paypaybank", h.oneAtATime(h.importStatement(statementPayPayBank)))
	route("POST /api/import/ic-card", h.importICCard)
	route("POST /api/import/vpass", h.oneAtATime(h.importVpass))
	route("POST /api/import/bank", h.oneAtATime(h.importBank))
	route("GET /api/imports", h.listImports)
	route("POST /api/imports/{id}/undo", h.undoImport)
}

func userID(r *http.Request) int64 { return account.UserFrom(r).ID }

func pathID(r *http.Request, what string) (int64, error) {
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil || id <= 0 {
		return 0, httpx.Errorf(http.StatusNotFound, "no such %s", what)
	}
	return id, nil
}

// storeErr turns the store's errors into answers for the user.
func storeErr(err error, what string) error {
	var inv *InvalidError
	switch {
	case err == nil:
		return nil
	case errors.Is(err, db.ErrNotFound):
		return httpx.Errorf(http.StatusNotFound, "no such %s", what)
	case errors.Is(err, ErrDuplicateName):
		return httpx.Errorf(http.StatusConflict, "you already have a %s with that name", what)
	case errors.Is(err, ErrCurrencyLocked):
		return httpx.Errorf(http.StatusConflict, "the currency can't change once you have records")
	case errors.As(err, &inv):
		return httpx.Errorf(http.StatusBadRequest, "%s", inv.Msg)
	}
	return err
}

func name(s, what string) (string, error) {
	s = strings.TrimSpace(s)
	if s == "" || utf8.RuneCountInString(s) > maxName {
		return "", httpx.Errorf(http.StatusBadRequest, "a %s name must be 1 to %d characters", what, maxName)
	}
	return s, nil
}

var colorRE = regexp.MustCompile(`^#[0-9a-fA-F]{6}$`)

func color(s, def string) (string, error) {
	if s == "" {
		return def, nil
	}
	if !colorRE.MatchString(s) {
		return "", httpx.Errorf(http.StatusBadRequest, "colour must look like #2f5d50")
	}
	return s, nil
}

// ---------- Overview and settings ----------

func (h *Handler) overview(w http.ResponseWriter, r *http.Request) error {
	// The app opens a new wallet here, so its categories are named in the app's
	// language, and its currency guessed from the phone's region until the user chooses.
	if err := h.store.SetUp(r.Context(), userID(r), httpx.Language(r), GuessCurrency(r)); err != nil {
		return err
	}
	o, err := h.store.Overview(r.Context(), userID(r))
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, o)
	return nil
}

var currencyRE = regexp.MustCompile(`^[A-Z]{3}$`)

func (h *Handler) updateSettings(w http.ResponseWriter, r *http.Request) error {
	var in struct {
		Currency         string `json:"currency"`
		AutoConfirm      bool   `json:"auto_confirm"`
		DefaultAccountID *int64 `json:"default_account_id"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	st := Settings{Currency: strings.ToUpper(strings.TrimSpace(in.Currency)), AutoConfirm: in.AutoConfirm, DefaultAccountID: in.DefaultAccountID}
	if !IsCurrency(st.Currency) {
		return httpx.Errorf(http.StatusBadRequest, "currency must be a 3-letter code such as JPY")
	}
	if err := storeErr(h.store.UpdateSettings(r.Context(), userID(r), st), "account"); err != nil {
		return err
	}
	st, err := h.store.Settings(r.Context(), userID(r))
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, st)
	return nil
}

// ---------- Accounts ----------

type accountInput struct {
	Name           string `json:"name"`
	Kind           string `json:"kind"`
	InitialBalance int64  `json:"initial_balance"`
	Color          string `json:"color"`
	Archived       bool   `json:"archived"`
}

func (in accountInput) account() (Account, error) {
	n, err := name(in.Name, "account")
	if err != nil {
		return Account{}, err
	}
	if !slices.Contains(accountKinds, in.Kind) {
		return Account{}, httpx.Errorf(http.StatusBadRequest, "account type must be one of %s", strings.Join(accountKinds, ", "))
	}
	if in.InitialBalance > maxAmount || in.InitialBalance < -maxAmount {
		return Account{}, httpx.Errorf(http.StatusBadRequest, "starting balance is too large")
	}
	c, err := color(in.Color, "#2f5d50")
	if err != nil {
		return Account{}, err
	}
	return Account{Name: n, Kind: in.Kind, InitialBalance: in.InitialBalance, Color: c, Archived: in.Archived}, nil
}

// CheckAccount tidies and checks an account from outside this package's API
// the way the API checks its own.
func CheckAccount(a Account) (Account, error) {
	return accountInput{Name: a.Name, Kind: a.Kind, InitialBalance: a.InitialBalance, Color: a.Color}.account()
}

// IsCurrency tells a currency's code, as the settings keep it.
func IsCurrency(code string) bool { return currencyRE.MatchString(code) }

func (h *Handler) createAccount(w http.ResponseWriter, r *http.Request) error {
	var in accountInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	a, err := in.account()
	if err != nil {
		return err
	}
	a, err = h.store.CreateAccount(r.Context(), userID(r), a)
	if err := storeErr(err, "account"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusCreated, a)
	return nil
}

func (h *Handler) updateAccount(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "account")
	if err != nil {
		return err
	}
	var in accountInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	a, err := in.account()
	if err != nil {
		return err
	}
	a.ID = id
	a, err = h.store.UpdateAccount(r.Context(), userID(r), a)
	if err := storeErr(err, "account"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, a)
	return nil
}

func (h *Handler) deleteAccount(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "account")
	if err != nil {
		return err
	}
	if err := storeErr(h.store.DeleteAccount(r.Context(), userID(r), id), "account"); err != nil {
		return err
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}

// setAccountOrder takes {"ids": [account id, …]}, the first first: Wallet's
// card stack, front to back.
func (h *Handler) setAccountOrder(w http.ResponseWriter, r *http.Request) error {
	var in struct {
		IDs []int64 `json:"ids"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	if len(in.IDs) == 0 || len(in.IDs) > 1000 {
		return httpx.Errorf(http.StatusBadRequest, "ids must list the accounts in their new order")
	}
	if err := storeErr(h.store.SetAccountOrder(r.Context(), userID(r), in.IDs), "account"); err != nil {
		return err
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}

// ---------- Categories ----------

type categoryInput struct {
	Name  string `json:"name"`
	Kind  string `json:"kind"`
	Icon  string `json:"icon"`
	Color string `json:"color"`
	// ParentID: a main category's id, or null; left out, a category being
	// changed stays where it is (apps that don't know subcategories).
	ParentID json.RawMessage `json:"parent_id"`
}

// parent reads parent_id; set is false when it was left out.
func (in categoryInput) parent() (id *int64, set bool, err error) {
	if len(in.ParentID) == 0 {
		return nil, false, nil
	}
	if string(in.ParentID) == "null" {
		return nil, true, nil
	}
	var n int64
	if json.Unmarshal(in.ParentID, &n) != nil || n <= 0 {
		return nil, false, httpx.Errorf(http.StatusBadRequest, "parent_id must be a category's id, or null")
	}
	return &n, true, nil
}

func (in categoryInput) category() (Category, error) {
	n, err := name(in.Name, "category")
	if err != nil {
		return Category{}, err
	}
	if in.Kind != "expense" && in.Kind != "income" {
		return Category{}, httpx.Errorf(http.StatusBadRequest, "category type must be expense or income")
	}
	icon := strings.TrimSpace(in.Icon)
	if utf8.RuneCountInString(icon) > 8 {
		return Category{}, httpx.Errorf(http.StatusBadRequest, "the icon must be one emoji")
	}
	c, err := color(in.Color, "#66706b")
	if err != nil {
		return Category{}, err
	}
	parent, _, err := in.parent()
	if err != nil {
		return Category{}, err
	}
	return Category{Name: n, Kind: in.Kind, Icon: icon, Color: c, ParentID: parent}, nil
}

// missingCategories lists the default categories the user doesn't have.
func (h *Handler) missingCategories(w http.ResponseWriter, r *http.Request) error {
	cats, err := h.store.MissingDefaults(r.Context(), userID(r))
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, cats)
	return nil
}

// regroupOffer lists the moves that put the user's categories where new
// wallets have them, with the main category each would go under (with_main=1:
// also those that become main categories, with parent_id null).
func (h *Handler) regroupOffer(w http.ResponseWriter, r *http.Request) error {
	cats, err := h.store.RegroupOffer(r.Context(), userID(r), r.URL.Query().Get("with_main") == "1")
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, cats)
	return nil
}

// regroup makes the offered moves of the categories in ids.
func (h *Handler) regroup(w http.ResponseWriter, r *http.Request) error {
	var in struct {
		IDs []int64 `json:"ids"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	cats, err := h.store.Regroup(r.Context(), userID(r), in.IDs)
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, cats)
	return nil
}

// refreshOffer lists the user's default categories whose name or icon isn't
// what a new wallet has, with the name and icon each would get.
func (h *Handler) refreshOffer(w http.ResponseWriter, r *http.Request) error {
	cats, err := h.store.RefreshOffer(r.Context(), userID(r))
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, cats)
	return nil
}

// refresh makes the offered changes of the categories in ids.
func (h *Handler) refresh(w http.ResponseWriter, r *http.Request) error {
	var in struct {
		IDs []int64 `json:"ids"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	cats, err := h.store.Refresh(r.Context(), userID(r), in.IDs)
	if err != nil {
		return storeErr(err, "category")
	}
	httpx.WriteJSON(w, http.StatusOK, cats)
	return nil
}

// extraCategories lists the user's categories that aren't current defaults.
func (h *Handler) extraCategories(w http.ResponseWriter, r *http.Request) error {
	cats, err := h.store.ExtraCategories(r.Context(), userID(r))
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, cats)
	return nil
}

func (h *Handler) createCategory(w http.ResponseWriter, r *http.Request) error {
	var in categoryInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	c, err := in.category()
	if err != nil {
		return err
	}
	c, err = h.store.CreateCategory(r.Context(), userID(r), c)
	if err := storeErr(err, "category"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusCreated, c)
	return nil
}

func (h *Handler) updateCategory(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "category")
	if err != nil {
		return err
	}
	var in categoryInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	c, err := in.category()
	if err != nil {
		return err
	}
	c.ID = id
	_, move, _ := in.parent()
	c, err = h.store.UpdateCategory(r.Context(), userID(r), c, move)
	if err := storeErr(err, "category"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, c)
	return nil
}

func (h *Handler) deleteCategory(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "category")
	if err != nil {
		return err
	}
	if err := storeErr(h.store.DeleteCategory(r.Context(), userID(r), id), "category"); err != nil {
		return err
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}

// ---------- Records ----------

func (h *Handler) listTransactions(w http.ResponseWriter, r *http.Request) error {
	q := r.URL.Query()
	var f Filter
	var err error
	parseTime := func(key string) time.Time {
		if v := q.Get(key); v != "" && err == nil {
			var t time.Time
			if t, err = time.Parse(time.RFC3339, v); err != nil {
				err = httpx.Errorf(http.StatusBadRequest, "%s must be an RFC 3339 time", key)
			}
			return t
		}
		return time.Time{}
	}
	parseID := func(key string) int64 {
		if v := q.Get(key); v != "" && err == nil {
			var n int64
			if n, err = strconv.ParseInt(v, 10, 64); err != nil {
				err = httpx.Errorf(http.StatusBadRequest, "%s must be a number", key)
			}
			return n
		}
		return 0
	}
	f.From, f.To = parseTime("from"), parseTime("to")
	f.AccountID = parseID("account_id")
	if q.Get("category_id") == "none" {
		f.Uncategorized = true
	} else {
		f.CategoryID = parseID("category_id")
		f.WithSubcategories = q.Get("with_subcategories") == "true"
	}
	if err != nil {
		return err
	}
	f.Query = q.Get("q")
	f.Tag = q.Get("tag")
	switch f.Status = q.Get("status"); f.Status {
	case "", "confirmed", "review":
	default:
		return httpx.Errorf(http.StatusBadRequest, "status must be confirmed or review")
	}
	list, err := h.store.List(r.Context(), userID(r), f)
	if err != nil {
		return err
	}
	if err := h.store.suggestCategories(r.Context(), userID(r), list); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, list)
	return nil
}

type transactionInput struct {
	Kind        string    `json:"kind"`
	Amount      int64     `json:"amount"`
	AccountID   int64     `json:"account_id"`
	ToAccountID *int64    `json:"to_account_id"`
	CategoryID  *int64    `json:"category_id"`
	OccurredAt  time.Time `json:"occurred_at"`
	Payee       string    `json:"payee"`
	Note        string    `json:"note"`
	Status      string    `json:"status"`
	// Remember, when false, confirms a record from a
	// notification without changing the category learned for its shop.
	Remember *bool `json:"remember"`
	// Tags left out keep the record's tags (older apps don't send them).
	Tags []string `json:"tags"`
	// FundID (null for none) left out keeps the record's fund and units.
	FundID json.RawMessage `json:"fund_id"`
	Units  *int64          `json:"units"`
	// ClientID names a new record, so sending it again (from a phone that
	// was offline) doesn't add it twice. Ignored by updates.
	ClientID string `json:"client_id"`
}

func (in transactionInput) transaction() (Transaction, error) {
	t := Transaction{
		Kind: in.Kind, Amount: in.Amount, AccountID: in.AccountID, ToAccountID: in.ToAccountID,
		CategoryID: in.CategoryID, OccurredAt: in.OccurredAt,
		Payee: strings.TrimSpace(in.Payee), Note: strings.TrimSpace(in.Note), Status: in.Status,
	}
	switch {
	case t.Kind != "expense" && t.Kind != "income" && t.Kind != "transfer":
		return t, httpx.Errorf(http.StatusBadRequest, "type must be expense, income or transfer")
	case t.Amount <= 0 || t.Amount > maxAmount:
		return t, httpx.Errorf(http.StatusBadRequest, "enter an amount above zero")
	case t.OccurredAt.IsZero():
		return t, httpx.Errorf(http.StatusBadRequest, "enter a date")
	case utf8.RuneCountInString(t.Payee) > maxText || utf8.RuneCountInString(t.Note) > maxText:
		return t, httpx.Errorf(http.StatusBadRequest, "payee and note must be at most %d characters", maxText)
	case len(in.ClientID) > maxClientID:
		return t, httpx.Errorf(http.StatusBadRequest, "client_id must be at most %d characters", maxClientID)
	}
	t.ClientID = in.ClientID
	if t.Status == "" {
		t.Status = "confirmed"
	} else if t.Status != "confirmed" && t.Status != "review" {
		return t, httpx.Errorf(http.StatusBadRequest, "status must be confirmed or review")
	}
	if len(in.FundID) == 0 {
		t.KeepFund = true
	} else if json.Unmarshal(in.FundID, &t.FundID) != nil {
		return t, httpx.Errorf(http.StatusBadRequest, "fund_id must be a fund's id, or null")
	}
	t.Units = in.Units
	var err error
	t.Tags, err = cleanTags(in.Tags)
	return t, err
}

// CheckNew tidies and checks a record being added from outside this
// package's API (the MCP server) the way the API checks its own, with
// problems the caller can fix reported as an *InvalidError.
func CheckNew(t Transaction) (Transaction, error) {
	in := transactionInput{
		Kind: t.Kind, Amount: t.Amount, AccountID: t.AccountID, ToAccountID: t.ToAccountID,
		CategoryID: t.CategoryID, OccurredAt: t.OccurredAt, Payee: t.Payee, Note: t.Note,
		Status: t.Status, Tags: t.Tags, ClientID: t.ClientID,
	}
	out, err := in.transaction()
	out.FundID, out.Units, out.KeepFund = t.FundID, t.Units, t.KeepFund
	var he *httpx.Error
	if errors.As(err, &he) && he.Status == http.StatusBadRequest {
		return out, &InvalidError{he.Message}
	}
	return out, err
}

func (h *Handler) createTransaction(w http.ResponseWriter, r *http.Request) error {
	var in transactionInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	t, err := in.transaction()
	if err != nil {
		return err
	}
	t.Status = "confirmed" // only notifications create records to review
	t, err = h.store.Create(r.Context(), userID(r), t)
	if err := storeErr(err, "record"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusCreated, t)
	return nil
}

func (h *Handler) updateTransaction(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "record")
	if err != nil {
		return err
	}
	var in transactionInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	t, err := in.transaction()
	if err != nil {
		return err
	}
	t.ID = id
	t, err = h.store.Update(r.Context(), userID(r), t, in.Remember == nil || *in.Remember)
	if err := storeErr(err, "record"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, t)
	return nil
}

func (h *Handler) deleteTransaction(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "record")
	if err != nil {
		return err
	}
	if err := storeErr(h.store.Delete(r.Context(), userID(r), id), "record"); err != nil {
		return err
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}

// ---------- Budgets ----------

func (h *Handler) listBudgets(w http.ResponseWriter, r *http.Request) error {
	list, err := h.store.Budgets(r.Context(), userID(r))
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, list)
	return nil
}

type budgetInput struct {
	Name       string `json:"name"`
	CategoryID *int64 `json:"category_id"`
	Amount     int64  `json:"amount"`
}

func (in budgetInput) budget() (Budget, error) {
	n, err := name(in.Name, "budget")
	if err != nil {
		return Budget{}, err
	}
	if in.Amount <= 0 || in.Amount > maxAmount {
		return Budget{}, httpx.Errorf(http.StatusBadRequest, "enter a monthly limit above zero")
	}
	return Budget{Name: n, CategoryID: in.CategoryID, Amount: in.Amount}, nil
}

func (h *Handler) createBudget(w http.ResponseWriter, r *http.Request) error {
	var in budgetInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	b, err := in.budget()
	if err != nil {
		return err
	}
	b, err = h.store.CreateBudget(r.Context(), userID(r), b)
	if err := storeErr(err, "budget"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusCreated, b)
	return nil
}

func (h *Handler) updateBudget(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "budget")
	if err != nil {
		return err
	}
	var in budgetInput
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	b, err := in.budget()
	if err != nil {
		return err
	}
	b.ID = id
	b, err = h.store.UpdateBudget(r.Context(), userID(r), b)
	if err := storeErr(err, "budget"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, b)
	return nil
}

func (h *Handler) deleteBudget(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "budget")
	if err != nil {
		return err
	}
	if err := storeErr(h.store.DeleteBudget(r.Context(), userID(r), id), "budget"); err != nil {
		return err
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}

// ---------- Import ----------

// importBudgetBakers takes the CSV file as the request body, or JSON:
// {"csv", "accounts": [AccountChoice], "categories": [CategoryChoice]}.
// An AccountChoice with account_id 0 and a new_name sends the account's
// records to the account by that name, created if missing.
// With ?preview=1 it suggests where its accounts and categories go, and
// says what importing with the choices given (or the suggested accounts)
// would do, row by row. tz_offset is the browser's
// Date.getTimezoneOffset(), in minutes.
func (h *Handler) importBudgetBakers(w http.ResponseWriter, r *http.Request) error {
	offset, _ := strconv.Atoi(r.URL.Query().Get("tz_offset"))
	if offset < -14*60 || offset > 14*60 {
		offset = 0
	}
	zone := time.FixedZone("", -offset*60)
	data, choices, err := readImport(w, r)
	if err != nil {
		return err
	}
	if r.URL.Query().Get("preview") == "1" {
		p, err := h.store.PreviewBudgetBakers(r.Context(), userID(r), data, zone, choices)
		if err := storeErr(err, "record"); err != nil {
			return err
		}
		httpx.WriteJSON(w, http.StatusOK, p)
		return nil
	}
	res, err := h.store.ImportBudgetBakers(r.Context(), userID(r), data, zone, choices)
	if err := storeErr(err, "account"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, res)
	return nil
}

// importPayPay takes a PayPay transaction history CSV as the request body,
// or JSON: {"csv", "accounts": [AccountChoice], "categories": [CategoryChoice]}.
// With ?preview=1 it suggests an account for each way of paying in it and
// a category for each shop, and says what importing with the choices given
// (or the suggestions) would do, row by row. Otherwise it imports,
// sending each way of paying to the account chosen for it, given either in
// the JSON or as ?account=<id>:<取引方法> (0, or none: the suggestion;
// -1: don't import it; 0 with a new_name in the JSON: the account by that
// name, created if missing).
func (h *Handler) importPayPay(w http.ResponseWriter, r *http.Request) error {
	data, choices, err := readImport(w, r)
	if err != nil {
		return err
	}
	accounts := map[string]AccountPick{}
	for _, v := range r.URL.Query()["account"] {
		idText, method, ok := strings.Cut(v, ":")
		id, err := strconv.ParseInt(idText, 10, 64)
		if !ok || err != nil || id < SkipAccount {
			return httpx.Errorf(http.StatusBadRequest, "account must be <id>:<payment method>")
		}
		accounts[method] = AccountPick{ID: id}
	}
	var categories []CategoryChoice
	if choices != nil {
		if err := accountPicks(choices.Accounts, SkipAccount, accounts); err != nil {
			return storeErr(err, "account")
		}
		categories = choices.Categories
	}
	if r.URL.Query().Get("preview") == "1" {
		p, err := h.store.PreviewPayPay(r.Context(), userID(r), data, accounts, categories)
		if err := storeErr(err, "account"); err != nil {
			return err
		}
		httpx.WriteJSON(w, http.StatusOK, p)
		return nil
	}
	res, err := h.store.ImportPayPay(r.Context(), userID(r), data, accounts, categories)
	if err := storeErr(err, "account"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, res)
	return nil
}

// importStatement imports a bank's statement (statementBank): MUFG's or
// PayPay Bank's 入出金明細 CSV, as the bank sends it in Shift_JIS, as the
// request body, or JSON: {"csv", "accounts":
// [AccountChoice] by role, "categories": [CategoryChoice], "match_balance"}
// (or ?match_balance=1 with the CSV alone); JSON carries
// the file as text, so it must be UTF-8 there. With ?preview=1 it is a dry
// run: how every row would be recorded, and the bank account's balance
// against the statement's. Otherwise it imports, and reports the same; with
// match_balance it also sets the bank account's starting balance to match
// the statement (Store.importStatement).
func (h *Handler) importStatement(b statementBank) httpx.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) error {
		return h.importStatementFile(b, w, r)
	}
}

func (h *Handler) importStatementFile(b statementBank, w http.ResponseWriter, r *http.Request) error {
	data, choices, err := readImport(w, r)
	if err != nil {
		return err
	}
	if r.URL.Query().Get("preview") == "1" {
		p, err := h.store.previewStatement(r.Context(), userID(r), b, data)
		if err := storeErr(err, "record"); err != nil {
			return err
		}
		httpx.WriteJSON(w, http.StatusOK, p)
		return nil
	}
	accounts := map[string]AccountPick{}
	var categories []CategoryChoice
	match := r.URL.Query().Get("match_balance") == "1"
	if choices != nil {
		if err := accountPicks(choices.Accounts, 0, accounts); err != nil {
			return storeErr(err, "account")
		}
		categories = choices.Categories
		match = match || choices.MatchBalance
	}
	res, err := h.store.importStatement(r.Context(), userID(r), b, data, accounts, categories, match)
	if err := storeErr(err, "account"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, res)
	return nil
}

// importVpass takes a Vpass statement CSV (ご利用明細, as Vpass sends it in
// Shift_JIS) as the request body, or JSON: {"csv", "accounts":
// [AccountChoice] by card name, "categories": [CategoryChoice]}; JSON
// carries the file as text, so it must be UTF-8 there. It answers as
// importPayPay does, each card being a way of paying: with ?preview=1, an
// account suggested for each card, a category for each shop, and what
// importing with the choices given would do, row by row; otherwise it
// imports (Store.ImportVpass).
func (h *Handler) importVpass(w http.ResponseWriter, r *http.Request) error {
	data, choices, err := readImport(w, r)
	if err != nil {
		return err
	}
	accounts := map[string]AccountPick{}
	var categories []CategoryChoice
	if choices != nil {
		if err := accountPicks(choices.Accounts, 0, accounts); err != nil {
			return storeErr(err, "account")
		}
		categories = choices.Categories
	}
	if r.URL.Query().Get("preview") == "1" {
		p, err := h.store.PreviewVpass(r.Context(), userID(r), data, accounts, categories)
		if err := storeErr(err, "account"); err != nil {
			return err
		}
		httpx.WriteJSON(w, http.StatusOK, p)
		return nil
	}
	res, err := h.store.ImportVpass(r.Context(), userID(r), data, accounts, categories)
	if err := storeErr(err, "account"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, res)
	return nil
}

// importBank takes any bank's or card's statement file: text/csv as a
// first look, or JSON {csv, format, accounts, categories}. format (a
// BankFormat) is which column holds what; without it, the one saved for
// files like this is used, else a guess. With ?preview=1 it answers a
// BankPreview: what importing would do, the format used, and the file's
// columns and first rows, so the user can say which is which; a file
// RudWallet has an import of its own for is named (source) instead.
// tz_offset is as for BudgetBakers.
func (h *Handler) importBank(w http.ResponseWriter, r *http.Request) error {
	offset, _ := strconv.Atoi(r.URL.Query().Get("tz_offset"))
	if offset < -14*60 || offset > 14*60 {
		offset = 0
	}
	zone := time.FixedZone("", -offset*60)
	var data []byte
	var format *BankFormat
	var choices ImportChoices
	if mt, _, _ := mime.ParseMediaType(r.Header.Get("Content-Type")); mt == "application/json" {
		var in struct {
			CSV    string      `json:"csv"`
			Format *BankFormat `json:"format"`
			ImportChoices
		}
		if err := httpx.ReadJSON(w, r, 2*maxImport, &in); err != nil {
			return err
		}
		if err := checkImportSize([]byte(in.CSV)); err != nil {
			return err
		}
		data, format, choices = []byte(in.CSV), in.Format, in.ImportChoices
	} else {
		var err error
		if data, err = readCSV(w, r); err != nil {
			return err
		}
	}
	accounts := map[string]AccountPick{}
	if err := accountPicks(choices.Accounts, 0, accounts); err != nil {
		return storeErr(err, "account")
	}
	if r.URL.Query().Get("preview") == "1" {
		p, err := h.store.PreviewBank(r.Context(), userID(r), data, format, zone, accounts, choices.Categories)
		if err := storeErr(err, "account"); err != nil {
			return err
		}
		httpx.WriteJSON(w, http.StatusOK, p)
		return nil
	}
	res, err := h.store.ImportBank(r.Context(), userID(r), data, format, zone, accounts, choices.Categories)
	if err := storeErr(err, "account"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, res)
	return nil
}

// importICCard takes what the phone read from a transit IC card, as JSON:
// {"idm", "history": [hex blocks, newest first], "accounts": [AccountChoice]
// by role, "categories": [CategoryChoice], "match_balance"}. With
// ?preview=1 it is a dry run: how every entry would be recorded, and the
// card's account against the card's balance. Otherwise it imports, and
// reports the same (Store.ImportICCard).
func (h *Handler) importICCard(w http.ResponseWriter, r *http.Request) error {
	var in struct {
		ICCardRead
		ImportChoices
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	if r.URL.Query().Get("preview") == "1" {
		p, err := h.store.PreviewICCard(r.Context(), userID(r), in.ICCardRead)
		if err := storeErr(err, "record"); err != nil {
			return err
		}
		httpx.WriteJSON(w, http.StatusOK, p)
		return nil
	}
	accounts := map[string]AccountPick{}
	if err := accountPicks(in.Accounts, 0, accounts); err != nil {
		return storeErr(err, "account")
	}
	res, err := h.store.ImportICCard(r.Context(), userID(r), in.ICCardRead, accounts, in.Categories, in.MatchBalance)
	if err := storeErr(err, "account"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, res)
	return nil
}

// reconcileAccount takes {"balance", "category_id"?}: what the account
// really holds, in minor units. The difference from the app's balance is
// recorded (Store.Reconcile); the answer is {"transaction"}, null when
// there was none.
func (h *Handler) reconcileAccount(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "account")
	if err != nil {
		return err
	}
	var in struct {
		Balance    *int64 `json:"balance"`
		CategoryID *int64 `json:"category_id"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	if in.Balance == nil {
		return httpx.Errorf(http.StatusBadRequest, "enter the balance")
	}
	t, err := h.store.Reconcile(r.Context(), userID(r), id, *in.Balance, in.CategoryID, time.Now())
	if err := storeErr(err, "account"); err != nil {
		return err
	}
	status := http.StatusOK
	if t != nil {
		status = http.StatusCreated
	}
	httpx.WriteJSON(w, status, map[string]*Transaction{"transaction": t})
	return nil
}

// readImport reads an import: the CSV file as the body, or JSON with the
// file and the choices made in its preview (nil without them).
func readImport(w http.ResponseWriter, r *http.Request) ([]byte, *ImportChoices, error) {
	if mt, _, _ := mime.ParseMediaType(r.Header.Get("Content-Type")); mt != "application/json" {
		data, err := readCSV(w, r)
		return data, nil, err
	}
	var in struct {
		CSV string `json:"csv"`
		ImportChoices
	}
	// JSON escapes can double the file's size.
	if err := httpx.ReadJSON(w, r, 2*maxImport, &in); err != nil {
		return nil, nil, err
	}
	if err := checkImportSize([]byte(in.CSV)); err != nil {
		return nil, nil, err
	}
	return []byte(in.CSV), &in.ImportChoices, nil
}

// readCSV reads an uploaded CSV file. Requiring the text/csv type means a
// form on another site cannot send it.
func readCSV(w http.ResponseWriter, r *http.Request) ([]byte, error) {
	if mt, _, _ := mime.ParseMediaType(r.Header.Get("Content-Type")); mt != "text/csv" {
		return nil, httpx.Errorf(http.StatusUnsupportedMediaType, "Content-Type must be text/csv")
	}
	data, err := io.ReadAll(http.MaxBytesReader(w, r.Body, maxImport))
	var tooBig *http.MaxBytesError
	if errors.As(err, &tooBig) {
		return nil, httpx.Errorf(http.StatusRequestEntityTooLarge, "the file is over %d MB", maxImport>>20)
	}
	if err != nil {
		return nil, err
	}
	return data, checkImportSize(data)
}

// checkImportSize refuses a file too large to import.
func checkImportSize(data []byte) error {
	if len(data) > maxImport {
		return httpx.Errorf(http.StatusRequestEntityTooLarge, "the file is over %d MB", maxImport>>20)
	}
	if bytes.Count(data, []byte("\n")) > maxImportLines {
		return httpx.Errorf(http.StatusRequestEntityTooLarge, "the file has over %d lines; import it in parts", maxImportLines)
	}
	return nil
}
