package notify

import (
	"context"
	"database/sql"
	"errors"
	"net/http"
	"regexp"
	"strconv"
	"strings"
	"time"
	"unicode"
	"unicode/utf8"

	"github.com/rudnam/wallet-app/internal/account"
	"github.com/rudnam/wallet-app/internal/httpx"
	"github.com/rudnam/wallet-app/internal/wallet"
)

// Templates: how one app words a payment, taught by the user. In Settings ›
// Payment notifications they tap a notification of an app that RudWallet
// read wrong, or not at all, then tap its amount and, if it names one, the
// shop, and say whether money went out or came in. What is kept is the text
// just around the amount and the shop (Template), so the app's next
// notifications worded the same way are read by it: surely, so they may be
// confirmed by themselves, unlike those read by general rules (ParseAny).
// PayPay, Google Wallet, Vpass and Osaifu-Keitai are read by built-in code (Parse) instead.

// Template is one notification layout the user taught RudWallet.
type Template struct {
	ID      int64  `json:"id"`
	Package string `json:"package"`
	App     string `json:"app"`
	// MoneyIn is set for money received; otherwise it was paid.
	MoneyIn bool `json:"money_in"`
	// Shop is whether it reads the shop (the user may have skipped it).
	Shop      bool      `json:"shop"`
	CreatedAt time.Time `json:"created_at"`

	amountBefore, amountAfter string
	// amountFirst: everything before the amount was kept, so it must come
	// first in the app's next notifications too ("¥550 at Lawson").
	amountFirst           bool
	shopBefore, shopAfter *string
	// title, when neither the amount nor the shop is in it: the app's next
	// notifications must have that title, numbers aside. In a messaging app
	// it is who texted, so a friend's message isn't read as the bank's.
	title *string
}

// Taught is what the user tapped in a notification: rune offsets into its
// title and text joined by a line break, as the API returns them, of the
// amount and of the shop (nil if skipped).
type Taught struct {
	NotificationID int64  `json:"notification_id"`
	Amount         *[]int `json:"amount"`
	Shop           *[]int `json:"shop"`
	MoneyIn        bool   `json:"money_in"`
}

// around is how much text is kept on each side of what was tapped, at most.
const around = 24

// errTeach is a mistake in what was tapped, said to the user.
type errTeach string

func (e errTeach) Error() string { return string(e) }

// learn makes a template from what the user tapped in notification n.
func learn(n Notification, t Taught, mine string) (Template, error) {
	full := halfWidth(n.Title + "\n" + n.Text)
	span := func(r *[]int) (int, int, bool) {
		if r == nil || len(*r) != 2 {
			return 0, 0, false
		}
		count := utf8.RuneCountInString(full)
		a, b := (*r)[0], (*r)[1]
		if a < 0 || b > count || a >= b {
			return 0, 0, false
		}
		return byteAt(full, a), byteAt(full, b), true
	}
	start, end, ok := span(t.Amount)
	if !ok {
		return Template{}, errTeach("Tap the amount.")
	}
	// The amount the taps touch, sign and all, even if they missed a part of it.
	var found *amount
	for _, a := range amounts(full, mine, -1) {
		if a.start < end && start < a.end {
			found = &a
			break
		}
	}
	if found == nil {
		return Template{}, errTeach("That isn't an amount.")
	}
	tp := Template{Package: n.Package, App: n.App, MoneyIn: t.MoneyIn}
	// What is kept on each side of the amount stops at the shop, and the other way round.
	aFrom, aTo, shopStart := 0, len(full), 0
	if t.Shop != nil {
		s, e, ok := span(t.Shop)
		if !ok || (s < found.end && found.start < e) {
			return Template{}, errTeach("Tap the shop's name, not the amount.")
		}
		for s < e && unicode.IsSpace(rune(full[s])) {
			s++
		}
		for e > s && unicode.IsSpace(rune(full[e-1])) {
			e--
		}
		sFrom, sTo := 0, len(full)
		if e <= found.start {
			aFrom, sTo = e, found.start
		} else {
			sFrom, aTo = found.end, s
		}
		b, a := before(full[sFrom:s]), after(full[e:sTo])
		tp.shopBefore, tp.shopAfter, tp.Shop = &b, &a, true
		shopStart = s
	}
	tp.amountBefore, tp.amountAfter = before(full[aFrom:found.start]), after(full[found.end:aTo])
	tp.amountFirst = aFrom == 0 && tp.amountBefore == full[:found.start]
	if title := halfWidth(n.Title); found.start > len(title) && (tp.shopBefore == nil || shopStart > len(title)) {
		tp.title = &title
	}
	return tp, nil
}

// byteAt is the byte offset of rune i of s.
func byteAt(s string, i int) int {
	for b := range s {
		if i == 0 {
			return b
		}
		i--
	}
	return len(s)
}

// before is the end of s, up to around runes, starting at a word where s
// has words; after is the start of s likewise.
func before(s string) string {
	r := []rune(s)
	if len(r) <= around {
		return s
	}
	cut := string(r[len(r)-around:])
	if i := strings.IndexFunc(cut, unicode.IsSpace); i >= 0 && i < len(cut)-1 {
		cut = cut[i+1:]
	}
	return cut
}

func after(s string) string {
	r := []rune(s)
	if len(r) <= around {
		return s
	}
	cut := string(r[:around])
	if i := strings.LastIndexFunc(cut, unicode.IsSpace); i > 0 {
		cut = cut[:i]
	}
	return cut
}

var (
	digitsRe = regexp.MustCompile(`\d+`)
	spacesRe = regexp.MustCompile(`\s+`)
)

// pattern is text kept around a field as a pattern: any number where it had
// a number (a date, a reference, another amount), any spaces where it had
// spaces.
func pattern(s string) string {
	var b strings.Builder
	for i, part := range digitsRe.Split(s, -1) {
		if i > 0 {
			b.WriteString(`\d+`)
		}
		for j, word := range spacesRe.Split(part, -1) {
			if j > 0 {
				b.WriteString(`\s+`)
			}
			b.WriteString(regexp.QuoteMeta(word))
		}
	}
	return b.String()
}

// field finds what stands between before and after in s: (?s) so the text
// kept may run over a line break; the field itself stays on one line.
func field(s, before, after, what string, first, lineEnd bool) (string, bool) {
	end := pattern(after)
	if after == "" && lineEnd {
		end = `[^\S\n]*(?:\n|$)`
	}
	start := ""
	if first {
		start = `^`
	}
	re, err := regexp.Compile(`(?s)` + start + pattern(before) + `(` + what + `)` + end)
	if err != nil {
		return "", false
	}
	m := re.FindStringSubmatch(s)
	if m == nil {
		return "", false
	}
	return strings.TrimSpace(m[1]), true
}

// read reads a notification by the template, if it is worded the same way.
func (tp Template) read(app, title, text, mine string) (Read, bool) {
	if tp.title != nil && !regexp.MustCompile(`^`+pattern(*tp.title)+`$`).MatchString(halfWidth(title)) {
		return Read{}, false
	}
	full := halfWidth(title + "\n" + text)
	// The amount is found by its own pattern, so needs nothing after it.
	found, ok := field(full, tp.amountBefore, tp.amountAfter, amountRe.String(), tp.amountFirst, false)
	if !ok {
		return Read{}, false
	}
	number, cur, _ := findAmount(found, mine)
	if number == "" {
		return Read{}, false
	}
	if notMovedRe.MatchString(full) {
		return Read{Status: "ignored", Detail: "Not money moving (declined, a code, a bill due or an offer)."}, true
	}
	amount, ok := minorUnits(number, wallet.CurrencyExponent(cur))
	if !ok || amount <= 0 {
		return Read{Status: "unparsed", Detail: "Couldn't read the amount " + found + "."}, true
	}
	p := wallet.Payment{Amount: amount, Currency: cur, Refund: tp.MoneyIn, Source: app}
	if tp.shopBefore != nil {
		if shop, ok := field(full, *tp.shopBefore, *tp.shopAfter, `[^\n]{1,80}?`, false, true); ok && !hasAmount(shop, mine) {
			p.Merchant = shop
		}
	}
	return Read{Status: "payment", Payment: p}, true
}

// ---------- Store ----------

const templateColumns = `id, package, app_name, money_in, created_at, amount_before, amount_after, amount_first, shop_before, shop_after, title`

func scanTemplate(row interface{ Scan(...any) error }) (Template, error) {
	var t Template
	var sb, sa, title sql.NullString
	err := row.Scan(&t.ID, &t.Package, &t.App, &t.MoneyIn, &t.CreatedAt, &t.amountBefore, &t.amountAfter, &t.amountFirst, &sb, &sa, &title)
	if sb.Valid {
		t.shopBefore, t.shopAfter, t.Shop = &sb.String, &sa.String, true
	}
	if title.Valid {
		t.title = &title.String
	}
	if t.App == "" {
		t.App = t.Package
	}
	return t, err
}

// Templates returns the user's templates, newest first; only one app's
// when pkg isn't "".
func (s *Store) Templates(ctx context.Context, userID int64, pkg string) ([]Template, error) {
	rows, err := s.db.QueryContext(ctx,
		`SELECT `+templateColumns+` FROM notification_templates
		 WHERE user_id = $1 AND ($2 = '' OR package = $2) ORDER BY created_at DESC, id DESC`, userID, pkg)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	out := []Template{}
	for rows.Next() {
		t, err := scanTemplate(rows)
		if err != nil {
			return nil, err
		}
		out = append(out, t)
	}
	return out, rows.Err()
}

func (s *Store) addTemplate(ctx context.Context, userID int64, t Template) (Template, error) {
	return scanTemplate(s.db.QueryRowContext(ctx,
		`INSERT INTO notification_templates (user_id, package, app_name, amount_before, amount_after, amount_first, shop_before, shop_after, title, money_in)
		 VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10) RETURNING `+templateColumns,
		userID, t.Package, clip(t.App, 100), t.amountBefore, t.amountAfter, t.amountFirst, t.shopBefore, t.shopAfter, t.title, t.MoneyIn))
}

func (s *Store) deleteTemplate(ctx context.Context, userID, id int64) (bool, error) {
	res, err := s.db.ExecContext(ctx, `DELETE FROM notification_templates WHERE user_id = $1 AND id = $2`, userID, id)
	if err != nil {
		return false, err
	}
	n, err := res.RowsAffected()
	return n > 0, err
}

func (s *Store) notification(ctx context.Context, userID, id int64) (Notification, error) {
	return scan(s.db.QueryRowContext(ctx, `SELECT `+columns+` FROM payment_notifications WHERE user_id = $1 AND id = $2`, userID, id))
}

// ---------- HTTP ----------

func (h *Handler) templates(w http.ResponseWriter, r *http.Request) error {
	ts, err := h.store.Templates(r.Context(), account.UserFrom(r).ID, "")
	if err != nil {
		return err
	}
	httpx.WriteJSON(w, http.StatusOK, map[string]any{"templates": ts})
	return nil
}

// teach takes what the user tapped in a notification (Taught) and answers
// with the template made and the notification, read again by it.
func (h *Handler) teach(w http.ResponseWriter, r *http.Request) error {
	var in Taught
	if err := httpx.ReadJSON(w, r, 4<<10, &in); err != nil {
		return err
	}
	userID := account.UserFrom(r).ID
	n, err := h.store.notification(r.Context(), userID, in.NotificationID)
	if errors.Is(err, sql.ErrNoRows) {
		return httpx.Errorf(http.StatusNotFound, "notification not found")
	} else if err != nil {
		return err
	}
	if !n.Teachable {
		return httpx.Errorf(http.StatusBadRequest, "This notification can't be taught.")
	}
	st, err := h.service.wallet.Settings(r.Context(), userID)
	if err != nil {
		return err
	}
	tp, err := learn(n, in, st.Currency)
	var bad errTeach
	if errors.As(err, &bad) {
		return httpx.Errorf(http.StatusBadRequest, "%s", string(bad))
	} else if err != nil {
		return err
	}
	// Taught again from a notification a template read (wrongly): the new one takes its place.
	if n.templateID != nil {
		if _, err := h.store.deleteTemplate(r.Context(), userID, *n.templateID); err != nil {
			return err
		}
	}
	if tp, err = h.store.addTemplate(r.Context(), userID, tp); err != nil {
		return err
	}
	// One not recorded yet is recorded now; one already recorded (read by
	// general rules, waiting in "to check") is left to the user there.
	if n.Status == "ignored" || n.Status == "unparsed" {
		if n, err = h.service.process(r.Context(), userID, n, n.PostedAt); err != nil {
			return err
		}
	} else {
		n.Teachable = false
	}
	httpx.WriteJSON(w, http.StatusOK, map[string]any{"template": tp, "notification": n})
	return nil
}

func (h *Handler) forgetTemplate(w http.ResponseWriter, r *http.Request) error {
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil {
		return httpx.Errorf(http.StatusNotFound, "template not found")
	}
	ok, err := h.store.deleteTemplate(r.Context(), account.UserFrom(r).ID, id)
	if err != nil {
		return err
	}
	if !ok {
		return httpx.Errorf(http.StatusNotFound, "template not found")
	}
	w.WriteHeader(http.StatusNoContent)
	return nil
}
