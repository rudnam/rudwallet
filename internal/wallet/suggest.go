package wallet

import (
	"context"
	"strings"
	"unicode"
)

// A payment waiting for a check whose shop has nothing learned (ruleCategory)
// gets a suggestion instead, for the app to offer as one tap: the category of
// a shop with a similar name, else what a well-known shop usually is. It is
// only ever offered, never filled in: a wrong guess costs nothing.

// suggestCategories sets SuggestedCategoryID on the records waiting for a
// check without a category. The rest are left alone, and a list without any
// costs nothing.
func (s *Store) suggestCategories(ctx context.Context, userID int64, list []Transaction) error {
	waiting := false
	for _, t := range list {
		waiting = waiting || needsSuggestion(t)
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
	for i, t := range list {
		if !needsSuggestion(t) {
			continue
		}
		if id := similarShop(shops, t.Kind, t.Payee); id != nil {
			list[i].SuggestedCategoryID = id
		} else if name := guessCategory(t.Kind, t.Payee, t.Note); name != "" {
			g := ImportCategory{Kind: t.Kind}
			suggestNamed(cats, &g, name)
			list[i].SuggestedCategoryID = g.CategoryID
		}
	}
	return nil
}

func needsSuggestion(t Transaction) bool {
	return t.Status == "review" && t.CategoryID == nil && t.Kind != "transfer"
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
