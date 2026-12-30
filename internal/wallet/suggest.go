package wallet

import (
	"context"
	"net/http"
	"slices"
	"strings"
	"time"
	"unicode"

	"github.com/rudnam/wallet-app/internal/httpx"
)

// A payment waiting for a check whose shop has nothing learned (ruleCategory)
// gets a suggestion instead, for the app to offer as one tap: the category of
// a shop with a similar name, else what a well-known shop usually is. It is
// only ever offered, never filled in: a wrong guess costs nothing.

// guesses is how many categories a record waiting for a check is offered.
const guesses = 3

// usualDays is how far back the categories used the most are looked for.
const usualDays = 90

// suggestCategories sets SuggestedCategoryID on the records waiting for a
// check without a category, and GuessedCategoryIDs on every one waiting: the
// category it has or that suggestion, then those the user files the most
// under. The rest are left alone, and a list without any costs nothing.
func (s *Store) suggestCategories(ctx context.Context, userID int64, list []Transaction) error {
	waiting := false
	for _, t := range list {
		waiting = waiting || guessed(t)
	}
	if !waiting {
		return nil
	}
	cats, err := s.Categories(ctx, userID)
	if err != nil {
		return err
	}
	shops, err := s.shopsFiled(ctx, userID)
	if err != nil {
		return err
	}
	usual, err := s.usualCategories(ctx, userID, cats)
	if err != nil {
		return err
	}
	for i, t := range list {
		if !guessed(t) {
			continue
		}
		if t.CategoryID == nil {
			if id := similarShop(shops, t.Kind, t.Payee); id != nil {
				list[i].SuggestedCategoryID = id
			} else if name := guessCategory(t.Kind, t.Payee, t.Note); name != "" {
				g := ImportCategory{Kind: t.Kind}
				suggestNamed(cats, &g, name)
				list[i].SuggestedCategoryID = g.CategoryID
			}
		}
		list[i].GuessedCategoryIDs = guessesFor(list[i], usual)
	}
	return nil
}

func guessed(t Transaction) bool { return t.Status == "review" && t.Kind != "transfer" }

func guessesFor(t Transaction, usual map[string][]int64) []int64 {
	out := []int64{}
	add := func(id int64) {
		if len(out) < guesses && !slices.Contains(out, id) {
			out = append(out, id)
		}
	}
	for _, id := range []*int64{t.CategoryID, t.SuggestedCategoryID} {
		if id != nil {
			add(*id)
		}
	}
	for _, id := range usual[t.Kind] {
		add(id)
	}
	return out
}

// usualCategories are the categories to offer when nothing says more, for
// each kind: those the user filed the most under lately, then the main
// ones in their order.
func (s *Store) usualCategories(ctx context.Context, userID int64, cats []Category) (map[string][]int64, error) {
	rows, err := s.db.QueryContext(ctx, `
		SELECT c.kind, c.id FROM transactions t JOIN categories c ON c.id = t.category_id AND c.kind = t.kind
		WHERE t.user_id = $1 AND t.status = 'confirmed' AND t.occurred_at >= $2
		GROUP BY c.id ORDER BY count(*) DESC, c.id LIMIT 20`, userID, time.Now().AddDate(0, 0, -usualDays))
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := map[string][]int64{}
	for rows.Next() {
		var kind string
		var id int64
		if err := rows.Scan(&kind, &id); err != nil {
			return nil, err
		}
		out[kind] = append(out[kind], id)
	}
	for _, c := range cats {
		if c.ParentID == nil {
			out[c.Kind] = append(out[c.Kind], c.ID)
		}
	}
	return out, rows.Err()
}

// Ask is a payment just read from a notification that waits for the user:
// what the phone needs to ask where it goes.
type Ask struct {
	TransactionID int64  `json:"transaction_id"`
	Payee         string `json:"payee"`
	Kind          string `json:"kind"`
	Amount        int64  `json:"amount"`
	AccountID     int64  `json:"account_id"`
	// CategoryIDs are up to three to offer, the likeliest first.
	CategoryIDs []int64 `json:"category_ids"`
}

// Ask is the question about a record, or nil if one tap can't answer it: it
// is filed already, moves money between the user's accounts, may be a
// duplicate, or has no amount in their currency.
func (s *Store) Ask(ctx context.Context, userID, id int64) (*Ask, error) {
	t, err := s.Get(ctx, userID, id)
	if err != nil {
		return nil, err
	}
	if !guessed(t) || t.Amount <= 0 || t.DuplicateOfID != nil {
		return nil, nil
	}
	list := []Transaction{t}
	if err := s.suggestCategories(ctx, userID, list); err != nil {
		return nil, err
	}
	return &Ask{TransactionID: t.ID, Payee: t.Payee, Kind: t.Kind, Amount: t.Amount, AccountID: t.AccountID,
		CategoryIDs: list[0].GuessedCategoryIDs}, nil
}

// File puts a record waiting for a check under a category and confirms it,
// as the user's answer to Ask. The category is remembered for a shop that
// had none. One answered already stays as it is.
func (s *Store) File(ctx context.Context, userID, id, categoryID int64) (Transaction, error) {
	t, err := s.Get(ctx, userID, id)
	if err != nil || t.Status != "review" {
		return t, err
	}
	if t.Amount <= 0 {
		return t, invalid("enter an amount above zero")
	}
	learn := t.CategoryID == nil || *t.CategoryID == categoryID
	t.CategoryID, t.Status, t.KeepFund = &categoryID, "confirmed", true
	return s.Update(ctx, userID, t, learn)
}

func (h *Handler) fileTransaction(w http.ResponseWriter, r *http.Request) error {
	id, err := pathID(r, "record")
	if err != nil {
		return err
	}
	var in struct {
		CategoryID int64 `json:"category_id"`
	}
	if err := httpx.ReadJSON(w, r, httpx.MaxBody, &in); err != nil {
		return err
	}
	t, err := h.store.File(r.Context(), userID(r), id, in.CategoryID)
	if err := storeErr(err, "record"); err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, t)
	return nil
}

// shopFiled is how often the user filed a shop under a category.
type shopFiled struct {
	key, kind  string
	categoryID int64
	count      int
}

func (s *Store) shopsFiled(ctx context.Context, userID int64) ([]shopFiled, error) {
	rows, err := s.db.QueryContext(ctx,
		`SELECT t.payee, c.kind, t.category_id, count(*) FROM transactions t
		 JOIN categories c ON c.id = t.category_id AND c.kind = t.kind
		 WHERE t.user_id = $1 AND t.status = 'confirmed' AND t.payee <> ''
		 GROUP BY t.payee, c.kind, t.category_id
		 ORDER BY count(*) DESC, t.payee, t.category_id`, userID)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []shopFiled
	for rows.Next() {
		var f shopFiled
		if err := rows.Scan(&f.key, &f.kind, &f.categoryID, &f.count); err != nil {
			return nil, err
		}
		f.key = PayeeKey(f.key)
		out = append(out, f)
	}
	return out, rows.Err()
}

// similarShop is the category of the shop whose name has the most in common
// with payee (sharedName), the one filed there most often if several do.
func similarShop(shops []shopFiled, kind, payee string) *int64 {
	key := PayeeKey(payee)
	var best *shopFiled
	most := 0
	for i := range shops {
		f := &shops[i]
		if f.kind != kind {
			continue
		}
		if n := sharedName(f.key, key); n > most || n > 0 && n == most && f.count > best.count {
			best, most = f, n
		}
	}
	if best == nil {
		return nil
	}
	return &best.categoryID
}

// sharedName is how many characters two shops' names (PayeeKey) start with in
// common, when that is a name in itself: "amazon" of "amazon.co.jp" and
// "amazon market", イオン of イオン刈谷店 and イオン 名古屋店. 0 when they share less
// than a whole word (ファミリー of ファミリーマート), or too little of one to go by.
func sharedName(a, b string) int {
	ra, rb := []rune(a), []rune(b)
	n := 0
	for n < len(ra) && n < len(rb) && ra[n] == rb[n] {
		n++
	}
	for n > 0 && (!wordEnds(ra, n) || !wordEnds(rb, n)) {
		n--
	}
	word := strings.TrimFunc(string(ra[:n]), func(r rune) bool { return !unicode.IsLetter(r) && !unicode.IsDigit(r) })
	least := 4
	if !isASCIIWord(word) {
		least = 3
	}
	if len([]rune(word)) < least || notNames[word] {
		return 0
	}
	return n
}

// notNames are words many shops' names start with.
var notNames = map[string]bool{
	"株式会社": true, "有限会社": true, "合同会社": true, "レストラン": true, "カフェ": true, "ホテル": true, "スーパー": true,
	"hotel": true, "cafe": true, "restaurant": true, "super": true, "payment": true,
}

// wordEnds says whether a word ends before r[n]: at the end of the name, at
// anything but a letter or digit, or where the script changes (イオン|刈谷店).
func wordEnds(r []rune, n int) bool {
	return n == len(r) || script(r[n]) == 0 || script(r[n]) != script(r[n-1])
}

func script(r rune) int {
	switch {
	case r == 'ー':
		return 3 // as the katakana it lengthens
	case unicode.Is(unicode.Han, r):
		return 1
	case unicode.Is(unicode.Hiragana, r):
		return 2
	case unicode.Is(unicode.Katakana, r):
		return 3
	case unicode.IsLetter(r), unicode.IsDigit(r):
		return 4
	}
	return 0
}
