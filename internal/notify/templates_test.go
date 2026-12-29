package notify

import (
	"strings"
	"testing"
	"unicode/utf8"
)

// taps is what a user taps in a notification: the runes of amount and shop
// in title + "\n" + text.
func taps(t *testing.T, n Notification, amount, shop string) Taught {
	t.Helper()
	full := n.Title + "\n" + n.Text
	at := func(s string) *[]int {
		if s == "" {
			return nil
		}
		i := strings.Index(full, s)
		if i < 0 {
			t.Fatalf("%q not in %q", s, full)
		}
		a := utf8.RuneCountInString(full[:i])
		return &[]int{a, a + utf8.RuneCountInString(s)}
	}
	return Taught{Amount: at(amount), Shop: at(shop)}
}

func TestTemplates(t *testing.T) {
	t.Parallel()
	type next struct {
		title, text string
		status      string
		amount      int64
		currency    string
		shop        string
	}
	cases := []struct {
		name         string
		title, text  string
		amount, shop string
		moneyIn      bool
		mine         string
		nexts        []next
	}{
		{
			name: "GCash", mine: "PHP",
			title: "GCash", text: "You have paid PHP 250.00 to JOLLIBEE FOODS CORP on 12-01-2026 10:22 AM. Ref. No. 1234567890.",
			amount: "250.00", shop: "JOLLIBEE FOODS CORP", // only the number tapped: the code comes with it
			nexts: []next{
				{"GCash", "You have paid PHP 1,099.50 to Mercury Drug on 12-03-2026 9:05 PM. Ref. No. 99.", "payment", 109950, "PHP", "Mercury Drug"},
				{"GCash", "You have received PHP 500.00 from JUAN D. on 12-03-2026.", "", 0, "", ""}, // worded otherwise: not this template's
				{"GCash", "Your payment of PHP 250.00 to X failed.", "", 0, "", ""},
			},
		},
		{
			name: "money in", mine: "PHP",
			title: "GCash", text: "You have received PHP 500.00 of GCash from JUAN D. Your new balance is PHP 1,234.00.",
			amount: "PHP 500.00", shop: "JUAN D", moneyIn: true,
			nexts: []next{{"GCash", "You have received PHP 20.00 of GCash from MARIA S. Your new balance is PHP 20.00.", "payment", 2000, "PHP", "MARIA S"}},
		},
		{
			name: "no spaces, no shop", mine: "JPY",
			title: "楽天銀行", text: "デビットカードのご利用がありました。利用金額：1,280円 利用日時：2026/12/01 10:22",
			amount: "1,280円",
			nexts: []next{
				{"楽天銀行", "デビットカードのご利用がありました。利用金額：12,000円 利用日時：2026/12/05 18:00", "payment", 12000, "JPY", ""},
				{"楽天銀行", "口座残高は 50,000円 です", "", 0, "", ""},
			},
		},
		{
			name: "shop before amount, in the title", mine: "EUR",
			title: "Café de Flore", text: "−4,50 € · Karte ••1234",
			amount: "4,50 €", shop: "Café de Flore",
			nexts: []next{{"Monoprix", "−32,10 € · Karte ••1234", "payment", 3210, "EUR", "Monoprix"}},
		},
		{
			// A messaging app: the title is who texted. A friend's message worded alike isn't the bank's.
			name: "a bank's text message", mine: "PHP",
			title: "BDO", text: "Your BDO card ending 1234 was used for PHP 1,099.50 at MERCURY DRUG.",
			amount: "PHP 1,099.50", shop: "MERCURY DRUG",
			nexts: []next{
				{"BDO", "Your BDO card ending 1234 was used for PHP 85.00 at 7-ELEVEN.", "payment", 8500, "PHP", "7-ELEVEN"},
				{"Sam", "Your BDO card ending 1234 was used for PHP 85.00 at 7-ELEVEN.", "", 0, "", ""},
			},
		},
		{
			// The amount first: it must come first in the next ones too.
			name: "amount first", mine: "USD",
			title: "$4.50 at Corner Café", text: "Visa ••1234",
			amount: "$4.50", shop: "Corner Café",
			nexts: []next{
				{"$12.00 at Noodle Bar", "Visa ••1234", "payment", 1200, "USD", "Noodle Bar"},
				{"Balance $1,000.00 at Noodle Bar", "Visa ••1234", "", 0, "", ""},
			},
		},
		{
			name: "declined, worded the same", mine: "USD",
			title: "Chase", text: "A $12.00 transaction at Corner Store was approved.",
			amount: "$12.00", shop: "Corner Store",
			nexts: []next{
				{"Chase", "A $8.25 transaction at Noodle Bar was approved.", "payment", 825, "USD", "Noodle Bar"},
				{"Chase", "A $8.25 transaction at Noodle Bar was declined.", "ignored", 0, "", ""},
			},
		},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			n := Notification{Package: "com.example", App: "Example", Title: c.title, Text: c.text}
			taught := taps(t, n, c.amount, c.shop)
			taught.MoneyIn = c.moneyIn
			tp, err := learn(n, taught, c.mine)
			if err != nil {
				t.Fatalf("learn: %v", err)
			}
			// What was taught from reads itself.
			first := []next{{c.title, c.text, "payment", -1, "", strings.TrimSuffix(c.shop, ".")}}
			for _, x := range append(first, c.nexts...) {
				r, ok := tp.read("Example", x.title, x.text, c.mine)
				if x.status == "" {
					if ok {
						t.Errorf("%q: read %+v, want not matched", x.text, r)
					}
					continue
				}
				if !ok || r.Status != x.status {
					t.Errorf("%q: %v %+v, want %s", x.text, ok, r, x.status)
					continue
				}
				p := r.Payment
				if x.status == "payment" && (x.amount >= 0 && (p.Amount != x.amount || p.Currency != x.currency) || p.Merchant != x.shop || p.Refund != c.moneyIn || p.Unsure) {
					t.Errorf("%q: %+v, want %d %s %q", x.text, p, x.amount, x.currency, x.shop)
				}
			}
		})
	}
}

func TestLearnMistakes(t *testing.T) {
	t.Parallel()
	n := Notification{Title: "GCash", Text: "You have paid PHP 250.00 to JOLLIBEE on 12-01-2026."}
	for _, c := range []struct{ amount, shop, want string }{
		{"", "", "Tap the amount."},
		{"JOLLIBEE", "", "That isn't an amount."},
		{"PHP 250.00", "250.00 to", "Tap the shop's name, not the amount."},
	} {
		taught := taps(t, n, c.amount, c.shop)
		if _, err := learn(n, taught, "PHP"); err == nil || err.Error() != c.want {
			t.Errorf("%q %q: %v, want %s", c.amount, c.shop, err, c.want)
		}
	}
}
