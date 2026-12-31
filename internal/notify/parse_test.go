package notify

import (
	"testing"
	"time"
)

const (
	gw = "com.google.android.apps.walletnfcrel"
	pp = "jp.ne.paypay.android.app"
	vp = "com.smbc_card.vpass"
)

// vpassAlert is a Vpass ご利用のお知らせ as the app words it (full width, ideographic spaces).
const vpassAlert = "◇ご利用カード：Ａｍａｚｏｎマスター　◇日時：2026/11/08 10:22　◇利用先：ＡＭＡＺＯＮ．ＣＯ．ＪＰ　◇金額：1,798円"

func TestParse(t *testing.T) {
	t.Parallel()
	tests := []struct {
		name, pkg, title, text string
		status                 string
		amount                 int64
		currency, merchant     string
		source                 string
		refund                 bool
	}{
		{name: "english", pkg: gw, title: "Lawson", text: "¥550 with Visa •••• 1234",
			status: "payment", amount: 550, currency: "JPY", merchant: "Lawson", source: "Google Wallet · Visa ••1234"},
		{name: "japanese", pkg: gw, title: "ファミリーマート", text: "Mastercard ••5678 で ¥1,280 のお支払い",
			status: "payment", amount: 1280, currency: "JPY", merchant: "ファミリーマート", source: "Google Wallet · Mastercard ••5678"},
		{name: "yen after, full width", pkg: gw, title: "セブン-イレブン", text: "１，０２０円",
			status: "payment", amount: 1020, currency: "JPY", merchant: "セブン-イレブン", source: "Google Wallet"},
		{name: "dollars", pkg: gw, title: "Blue Bottle Coffee", text: "$4.50 with Visa ••••1234",
			status: "payment", amount: 450, currency: "USD", merchant: "Blue Bottle Coffee", source: "Google Wallet · Visa ••1234"},
		{name: "amount in the title", pkg: gw, title: "¥680 at Tully's Coffee", text: "Visa •••• 1234",
			status: "payment", amount: 680, currency: "JPY", merchant: "Tully's Coffee", source: "Google Wallet · Visa ••1234"},
		{name: "refund", pkg: gw, title: "Uniqlo", text: "Refund of ¥2,990 to Visa •••• 1234",
			status: "payment", amount: 2990, currency: "JPY", merchant: "Uniqlo", source: "Google Wallet · Visa ••1234", refund: true},
		{name: "declined", pkg: gw, title: "Lawson", text: "Payment of ¥550 declined",
			status: "ignored"},
		{name: "transit balance", pkg: gw, title: "Suica", text: "残高 ¥1,234",
			status: "ignored"},
		{name: "no amount", pkg: gw, title: "Card added", text: "Visa •••• 1234 is ready to use",
			status: "ignored"},
		{name: "other app", pkg: "com.example.chat", title: "Bob", text: "Lunch was ¥1,200",
			status: "ignored"},
		{name: "too many decimals", pkg: gw, title: "Shop", text: "¥550.5",
			status: "unparsed"},

		// Osaifu-Keitai: what the phone's own Suica paid.
		{name: "suica", pkg: osaifuKeitaiApp, title: "モバイルSuica", text: "-100Yen Balance:2,900Yen",
			status: "payment", amount: 100, currency: "JPY", merchant: "モバイルSuica", source: "Osaifu-Keitai · モバイルSuica"},
		{name: "suica, japanese", pkg: osaifuKeitaiApp, title: "モバイルSuica", text: "－1,280円　残高：1,620円",
			status: "payment", amount: 1280, currency: "JPY", merchant: "モバイルSuica", source: "Osaifu-Keitai · モバイルSuica"},
		{name: "suica, nothing charged", pkg: osaifuKeitaiApp, title: "モバイルSuica", text: "No charge Balance:2,900Yen", status: "ignored"},
		{name: "suica top-up", pkg: osaifuKeitaiApp, title: "モバイルSuica", text: "+2,000Yen Balance:4,900Yen", status: "ignored"},
		{name: "suica, worded anew", pkg: osaifuKeitaiApp, title: "モバイルSuica", text: "100Yen, 2,900Yen left", status: "unparsed"},
		{name: "osaifu-keitai running", pkg: osaifuKeitaiApp, title: "Osaifu-Keitai app is running.", text: "Tap for more information.", status: "ignored"},

		// PayPay, as the app words them (full-width colons and all).
		{name: "paypay card", pkg: pp, title: "支払いを受け付けました", text: "お店：ベルマート豊橋店\n金額：1,291円\n日時：2026年10月16日 20:19",
			status: "payment", amount: 1291, currency: "JPY", merchant: "ベルマート豊橋店", source: "PayPay Card"},
		{name: "paypay card abroad", pkg: pp, title: "支払いを受け付けました", text: "お店：Visa海外加盟店\n金額：3,477円（22 USD）\n日時：2026年11月3日 08:09",
			status: "payment", amount: 3477, currency: "JPY", merchant: "Visa海外加盟店", source: "PayPay Card"},
		{name: "paypay card, billed", pkg: pp, title: "支払いが完了しました", text: "お店：ソフトバンクM\n金額：7,065円\n日時：2026年10月15日",
			status: "payment", amount: 7065, currency: "JPY", merchant: "ソフトバンクM", source: "PayPay Card"},
		{name: "paypay balance", pkg: pp, title: "PayPay", text: "取引が完了しました。\n金額：1,550円\n取引番号：05093837355250737154\n店舗名：GOアプリ",
			status: "payment", amount: 1550, currency: "JPY", merchant: "GOアプリ", source: "PayPay"},
		{name: "paypay online", pkg: pp, title: "PayPay", text: "Uber Eatsへの支払いが完了しました。\n金額: 3,994円\n取引番号: 05093583565634363396",
			status: "payment", amount: 3994, currency: "JPY", merchant: "Uber Eats", source: "PayPay"},
		{name: "paypay refund", pkg: pp, title: "支払いを受け付けました", text: "お店：スギ薬局グループ\n金額：7,480円\n返金されました",
			status: "payment", amount: 7480, currency: "JPY", merchant: "スギ薬局グループ", source: "PayPay Card", refund: true},
		{name: "paypay top-up", pkg: pp, title: "PayPay", text: "チャージが完了しました。\n金額：5,000円",
			status: "ignored"},
		{name: "paypay offer", pkg: pp, title: "PayPay", text: "今だけ最大10%戻ってくる！",
			status: "ignored"},
		{name: "paypay without the amount", pkg: pp, title: "PayPay", text: "取引が完了しました。",
			status: "unparsed"},
		{name: "paypay withdrawal", pkg: pp, title: "PayPay", text: "*****45の 2,000円の出金を受け付けました。\n2026-12-16に処理されます。\n取引番号：02428007234321375236",
			status: "payment", amount: 2000, currency: "JPY", merchant: "", source: "PayPay balance"},
		{name: "paypay charge", pkg: pp, title: "PayPay", text: "PayPay残高を50,000円チャージしました（取引番号：02429040354345066500）",
			status: "payment", amount: 50000, currency: "JPY", merchant: "", source: "PayPay charge"},

		// Vpass (三井住友カード).
		{name: "vpass", pkg: vp, title: "ご利用のお知らせ", text: vpassAlert,
			status: "payment", amount: 1798, currency: "JPY", merchant: "AMAZON.CO.JP", source: "Vpass · Amazonマスター"},
		{name: "vpass on lines", pkg: vp, title: "ご利用のお知らせ", text: "◇ご利用カード：三井住友カード\n◇日時：2026/11/08 12:05\n◇利用先：ローソン\n◇金額：550円",
			status: "payment", amount: 550, currency: "JPY", merchant: "ローソン", source: "Vpass · 三井住友カード"},
		{name: "vpass cancelled", pkg: vp, title: "ご利用取消のお知らせ", text: "◇ご利用カード：Ａｍａｚｏｎマスター　◇日時：2026/11/09 09:00　◇利用先：ＡＭＡＺＯＮ．ＣＯ．ＪＰ　◇金額：1,798円",
			status: "payment", amount: 1798, currency: "JPY", merchant: "AMAZON.CO.JP", source: "Vpass · Amazonマスター", refund: true},
		{name: "vpass declined", pkg: vp, title: "カードがご利用いただけませんでした", text: "◇ご利用カード：Ａｍａｚｏｎマスター　◇日時：2026/08/23 10:00　◇利用先：ＡＭＡＺＯＮ．ＣＯ．ＪＰ　◇金額：173円",
			status: "ignored"},
		{name: "vpass bill", pkg: vp, title: "お支払い金額確定のお知らせ", text: "11月26日のお支払い金額が確定しました。",
			status: "ignored"},
		{name: "vpass offer", pkg: vp, title: "キャンペーン", text: "最大10,000円キャッシュバック！",
			status: "ignored"},
		{name: "vpass without the amount", pkg: vp, title: "ご利用のお知らせ", text: "◇ご利用カード：Ａｍａｚｏｎマスター",
			status: "unparsed"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			r := Parse(tc.pkg, tc.title, tc.text, "JPY")
			if r.Status != tc.status {
				t.Fatalf("status %q (%s), want %q", r.Status, r.Detail, tc.status)
			}
			if r.Status != "payment" {
				return
			}
			p := r.Payment
			if p.Amount != tc.amount || p.Currency != tc.currency || p.Merchant != tc.merchant || p.Source != tc.source || p.Refund != tc.refund {
				t.Errorf("payment %+v", p)
			}
		})
	}
}

// A PayPay withdrawal is a transfer to the bank account it names.
func TestParsePayPayWithdrawal(t *testing.T) {
	t.Parallel()
	r := Parse(pp, "PayPay", "＊＊＊＊＊45の　2,000円の出金を受け付けました。\n2026-12-16に処理されます。", "JPY")
	if p := r.Payment; r.Status != "payment" || !p.Transfer || p.To != "*****45" || p.Amount != 2000 || p.Refund {
		t.Errorf("withdrawal %+v", r)
	}
}

// A PayPay charge is a transfer into the PayPay balance from a funding account.
func TestParsePayPayCharge(t *testing.T) {
	t.Parallel()
	r := Parse(pp, "PayPay", "PayPay残高を　５０，０００円チャージしました（取引番号：02429040354345066500）", "JPY")
	if p := r.Payment; r.Status != "payment" || !p.Transfer || p.Source != "PayPay charge" || p.ToSource != "PayPay balance" || p.To != "" || p.Amount != 50000 || p.Refund {
		t.Errorf("charge %+v", r)
	}
}

// A PayPay Card payment carries its own time, in Japan time.
func TestParsePayPayTime(t *testing.T) {
	t.Parallel()
	r := Parse(pp, "支払いを受け付けました", "お店：Visa国内加盟店\n金額：864円\n日時：2026年10月16日 18:20", "JPY")
	if want := time.Date(2026, 10, 16, 9, 20, 0, 0, time.UTC); !r.Payment.OccurredAt.Equal(want) {
		t.Errorf("occurred at %v, want %v", r.Payment.OccurredAt, want)
	}
}

// A card payment abroad is recorded in yen, noting what was charged.
func TestParsePayPayAbroad(t *testing.T) {
	t.Parallel()
	r := Parse(pp, "支払いを受け付けました", "お店：Visa海外加盟店\n金額：3,477円（22 USD）\n日時：2026年11月3日 08:09", "JPY")
	if r.Payment.Amount != 3477 || r.Payment.Currency != "JPY" || r.Payment.Note != "Charged 22 USD." {
		t.Errorf("payment %+v", r.Payment)
	}
}

// A billed payment gives only its date: noon that day, Japan time.
func TestParsePayPayDate(t *testing.T) {
	t.Parallel()
	r := Parse(pp, "支払いが完了しました", "お店：ソフトバンクM\n金額：7,065円\n日時：2026年10月15日", "JPY")
	if want := time.Date(2026, 10, 15, 3, 0, 0, 0, time.UTC); !r.Payment.OccurredAt.Equal(want) {
		t.Errorf("occurred at %v, want %v", r.Payment.OccurredAt, want)
	}
	if want := time.Date(2026, 10, 14, 15, 0, 0, 0, time.UTC); !r.Payment.Day.Equal(want) {
		t.Errorf("day %v, want %v", r.Payment.Day, want)
	}
}

// A Vpass alert carries its own time, in Japan time.
func TestParseVpassTime(t *testing.T) {
	t.Parallel()
	r := Parse(vp, "ご利用のお知らせ", vpassAlert, "JPY")
	if want := time.Date(2026, 11, 8, 1, 22, 0, 0, time.UTC); !r.Payment.OccurredAt.Equal(want) {
		t.Errorf("occurred at %v, want %v", r.Payment.OccurredAt, want)
	}
}

// Google Wallet in other countries: in the phone's language and the shop's
// currency, read for a wallet in mine.
func TestParseGoogleWalletAbroad(t *testing.T) {
	t.Parallel()
	tests := []struct {
		name, mine, title, text string
		status                  string
		amount                  int64
		currency, merchant      string
		refund                  bool
	}{
		{name: "dollars, US wallet", mine: "USD", title: "Target", text: "$12.34 with Visa ••1234",
			status: "payment", amount: 1234, currency: "USD", merchant: "Target"},
		{name: "dollars, Canadian wallet", mine: "CAD", title: "Tim Hortons", text: "$4.50 with Visa ••1234",
			status: "payment", amount: 450, currency: "CAD", merchant: "Tim Hortons"},
		{name: "dollars, Australian wallet", mine: "AUD", title: "Woolworths", text: "$1,234.50 with Mastercard ••5678",
			status: "payment", amount: 123450, currency: "AUD", merchant: "Woolworths"},
		{name: "US dollars named, Canadian wallet", mine: "CAD", title: "Amazon", text: "US$20.00 with Visa ••1234",
			status: "payment", amount: 2000, currency: "USD", merchant: "Amazon"},
		{name: "yen, Chinese wallet", mine: "CNY", title: "全家", text: "¥25.50 Visa ••1234",
			status: "payment", amount: 2550, currency: "CNY", merchant: "全家"},
		{name: "yen, Japanese wallet", mine: "JPY", title: "Lawson", text: "¥550 with Visa ••1234",
			status: "payment", amount: 550, currency: "JPY", merchant: "Lawson"},
		{name: "pesos", mine: "PHP", title: "Jollibee", text: "₱1,250.00 with Visa ••1234",
			status: "payment", amount: 125000, currency: "PHP", merchant: "Jollibee"},
		{name: "euros, decimal comma", mine: "EUR", title: "Lidl", text: "12,50 € mit Visa ••1234",
			status: "payment", amount: 1250, currency: "EUR", merchant: "Lidl"},
		{name: "euros, thousands with points", mine: "EUR", title: "MediaMarkt", text: "1.234,56 € con Mastercard ••5678",
			status: "payment", amount: 123456, currency: "EUR", merchant: "MediaMarkt"},
		{name: "euros, no-break space", mine: "EUR", title: "Fnac", text: "1 234,56 € avec Visa ••1234",
			status: "payment", amount: 123456, currency: "EUR", merchant: "Fnac"},
		{name: "zloty", mine: "PLN", title: "Biedronka", text: "45,99 zł Visa ••1234",
			status: "payment", amount: 4599, currency: "PLN", merchant: "Biedronka"},
		{name: "kronor, Swedish wallet", mine: "SEK", title: "ICA", text: "250 kr med Visa ••1234",
			status: "payment", amount: 25000, currency: "SEK", merchant: "ICA"},
		{name: "kroner, Norwegian wallet", mine: "NOK", title: "Rema 1000", text: "99,90 kr Visa ••1234",
			status: "payment", amount: 9990, currency: "NOK", merchant: "Rema 1000"},
		{name: "rupiah, points group thousands", mine: "IDR", title: "Indomaret", text: "Rp 50.000 dengan Visa ••1234",
			status: "payment", amount: 5000000, currency: "IDR", merchant: "Indomaret"},
		{name: "dong", mine: "VND", title: "Circle K", text: "45.000 ₫ Visa ••1234",
			status: "payment", amount: 45000, currency: "VND", merchant: "Circle K"},
		{name: "rupees", mine: "INR", title: "Swiggy", text: "₹499.00 with Visa ••1234",
			status: "payment", amount: 49900, currency: "INR", merchant: "Swiggy"},
		{name: "rand", mine: "ZAR", title: "Checkers", text: "R150.00 with Visa ••1234",
			status: "payment", amount: 15000, currency: "ZAR", merchant: "Checkers"},
		{name: "reais", mine: "BRL", title: "Padaria", text: "R$ 12,90 com Visa ••1234",
			status: "payment", amount: 1290, currency: "BRL", merchant: "Padaria"},
		{name: "francs, apostrophes", mine: "CHF", title: "Migros", text: "CHF 1'234.50 Visa ••1234",
			status: "payment", amount: 123450, currency: "CHF", merchant: "Migros"},
		{name: "dinars, three decimals", mine: "KWD", title: "Sultan Center", text: "KWD 1.250 with Visa ••1234",
			status: "payment", amount: 1250, currency: "KWD", merchant: "Sultan Center"},
		{name: "code after", mine: "USD", title: "Shop", text: "Paid 12.00 EUR with Visa ••1234",
			status: "payment", amount: 1200, currency: "EUR", merchant: "Shop"},
		{name: "end of a sentence", mine: "USD", title: "Shop", text: "You paid $8.75.",
			status: "payment", amount: 875, currency: "USD", merchant: "Shop"},
		{name: "amount in the title", mine: "GBP", title: "£3.20 at Pret A Manger", text: "Visa ••1234",
			status: "payment", amount: 320, currency: "GBP", merchant: "Pret A Manger"},
		{name: "a word with an R isn't rand", mine: "ZAR", title: "Bar 150", text: "No payment here",
			status: "ignored"},
		{name: "a code that isn't a currency", mine: "USD", title: "Order", text: "ABC 123 shipped",
			status: "ignored"},

		{name: "spanish refund", mine: "EUR", title: "Zara", text: "Reembolso de 29,95 € a Visa ••1234",
			status: "payment", amount: 2995, currency: "EUR", merchant: "Zara", refund: true},
		{name: "german refund", mine: "EUR", title: "Zalando", text: "Erstattung von 49,99 € auf Visa ••1234",
			status: "payment", amount: 4999, currency: "EUR", merchant: "Zalando", refund: true},
		{name: "spanish declined", mine: "EUR", title: "Mercadona", text: "Pago de 12,50 € rechazado", status: "ignored"},
		{name: "portuguese declined", mine: "BRL", title: "Padaria", text: "Pagamento de R$ 12,90 recusado", status: "ignored"},
		{name: "french declined", mine: "EUR", title: "Carrefour", text: "Paiement de 12,50 € refusé", status: "ignored"},
		{name: "german declined", mine: "EUR", title: "Rewe", text: "Zahlung über 12,50 € abgelehnt", status: "ignored"},
		{name: "indonesian failed", mine: "IDR", title: "Alfamart", text: "Pembayaran Rp 25.000 gagal", status: "ignored"},
		{name: "transit balance, dutch", mine: "EUR", title: "OV-chipkaart", text: "Saldo € 12,40", status: "ignored"},
		{name: "korean top-up", mine: "KRW", title: "T-money", text: "₩10,000 충전", status: "ignored"},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			r := Parse(gw, tc.title, tc.text, tc.mine)
			if r.Status != tc.status {
				t.Fatalf("status %q (%s), want %q", r.Status, r.Detail, tc.status)
			}
			if tc.status != "payment" {
				return
			}
			p := r.Payment
			if p.Amount != tc.amount || p.Currency != tc.currency || p.Merchant != tc.merchant || p.Refund != tc.refund {
				t.Errorf("got %d %s %q refund=%v, want %d %s %q refund=%v",
					p.Amount, p.Currency, p.Merchant, p.Refund, tc.amount, tc.currency, tc.merchant, tc.refund)
			}
		})
	}
}

func TestMinorUnits(t *testing.T) {
	t.Parallel()
	for _, tc := range []struct {
		in       string
		exponent int
		want     int64
		ok       bool
	}{
		{"1,280", 0, 1280, true}, {"4.50", 2, 450, true}, {"12,50", 2, 1250, true}, {"1.234,56", 2, 123456, true},
		{"1,234.56", 2, 123456, true}, {"1,23,456.00", 2, 12345600, true}, {"1'234.50", 2, 123450, true}, {"50.000", 2, 5000000, true},
		{"1.250", 3, 1250, true}, {"1,250", 3, 1250000, true}, {"4.5", 2, 450, true}, {"550.00", 0, 550, true},
		{"550.5", 0, 0, false}, {"1,2,3.4.5", 2, 0, false},
	} {
		got, ok := minorUnits(tc.in, tc.exponent)
		if got != tc.want || ok != tc.ok {
			t.Errorf("minorUnits(%q, %d) = %d %v, want %d %v", tc.in, tc.exponent, got, ok, tc.want, tc.ok)
		}
	}
}

func TestPlaceholder(t *testing.T) {
	t.Parallel()
	for _, m := range []string{"Visa国内加盟店", "Visa海外加盟店", "Mastercard加盟店", "ＶＩＳＡ国内加盟店", "加盟店", "JCB 国内加盟店"} {
		if !placeholder(m) {
			t.Errorf("%q is a placeholder", m)
		}
	}
	for _, m := range []string{"フィットイージー", "ベルマート豊橋店", "Visa国内加盟店 ローソン", "セブン加盟店", ""} {
		if placeholder(m) {
			t.Errorf("%q is a shop", m)
		}
	}
}
