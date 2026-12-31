package notify

import (
	"regexp"
	"strconv"
	"strings"
	"time"

	"github.com/rudnam/wallet-app/internal/wallet"
)

// Apps whose notifications the server reads, by Android package. The app
// sends only these (PAYMENT_APPS in android/core/data); add a package there too.
var apps = map[string]string{
	"com.google.android.apps.walletnfcrel": "Google Wallet",
	payPayApp:                              "PayPay",
	vpassApp:                               "Vpass",
	osaifuKeitaiApp:                        "Osaifu-Keitai",
}

const (
	payPayApp = "jp.ne.paypay.android.app"
	vpassApp  = "com.smbc_card.vpass" // 三井住友カード's app, for its cards (the Amazon Mastercard among them)
	// おサイフケータイ, which reports what the phone's own Suica or PASMO pays.
	osaifuKeitaiApp = "com.felicanetworks.mfm.main"
)

// Read is what a notification turned out to be.
type Read struct {
	// Status is "payment", "ignored" or "unparsed".
	Status  string
	Detail  string
	Payment wallet.Payment
}

var (
	// The card, as Google Wallet abbreviates it: "Visa •••• 1234", "Mastercard ··5678".
	cardRe = regexp.MustCompile(`(?i)\b(visa|mastercard|master card|jcb|american express|amex|diners(?: club)?|discover)?\s*[•·*●]{2,}\s*(\d{4})`)
	// Notifications with an amount that aren't a payment made: a declined
	// card, a transit card's balance or top-up. Google Wallet words them in
	// the phone's language: English, Japanese, Spanish, Portuguese, French,
	// German, Italian, Dutch, Polish, Turkish, Indonesian, Vietnamese, Thai,
	// Korean and Chinese.
	notPaymentRe = regexp.MustCompile(`(?i)declin|fail|couldn.t|could not|wasn.t|not complete|balance|top.?up|reload|` +
		`拒否|失敗|できません|できませんでした|残高|チャージ|入金|` +
		`rechaz|denegad|fallid|no se pudo|saldo|recarga|recusad|negad|falh|não foi|` +
		`refus|échou|\bsolde\b|recharg|abgelehnt|fehlgeschlagen|nicht möglich|guthaben|aufgeladen|aufladung|` +
		`rifiutat|non riuscit|ricaric|geweigerd|mislukt|opgewaardeerd|odrzucon|nieudan|doładowan|` +
		`reddedildi|başarısız|bakiye|ditolak|gagal|isi ulang|bị từ chối|thất bại|số dư|nạp tiền|` +
		`ถูกปฏิเสธ|ไม่สำเร็จ|ยอดคงเหลือ|เติมเงิน|거절|실패|잔액|충전|拒绝|失败|余额|充值|拒絕|餘額|儲值|加值`)
	refundRe = regexp.MustCompile(`(?i)refund|返金|返品|reembols|devoluci|estorno|rembours|erstatt|rückerstatt|gutschrift|` +
		`rimbors|terugbetal|zwrot|\biade|pengembalian dana|hoàn tiền|คืนเงิน|환불|退款`)
	atRe = regexp.MustCompile(`(?i)\b(?:at|@)\s+(.+)$`)
	// What a card network reports in place of a shop whose name doesn't
	// come through (PayPay Card's Visa国内加盟店 and Visa海外加盟店, Vpass's
	// Mastercard加盟店), as wallet.PayeeKey writes it.
	placeholderRe = regexp.MustCompile(`^(?:visa|mastercard|jcb|amex|american express|diners club)?\s*(?:国内|海外)?加盟店$`)
)

// placeholder reports whether a merchant is a card network's stand-in for
// the shop rather than the shop.
func placeholder(merchant string) bool { return placeholderRe.MatchString(wallet.PayeeKey(merchant)) }

// Parse reads a payment app's notification for a wallet in currency mine.
// Google Wallet's payment notifications name the shop in the title and the
// amount and card in the text, e.g. "Lawson" / "¥550 with Visa •••• 1234",
// in the phone's language and the shop's currency.
func Parse(pkg, title, text, mine string) Read {
	app, ok := apps[pkg]
	if !ok {
		return Read{Status: "ignored", Detail: "Not from a payment app this server reads."}
	}
	title, text = halfWidth(strings.TrimSpace(title)), halfWidth(strings.TrimSpace(text))
	switch pkg {
	case payPayApp:
		return payPay(title, text)
	case vpassApp:
		return vpass(title, text)
	case osaifuKeitaiApp:
		return osaifuKeitai(title, text)
	}
	all := title + "\n" + text
	number, currency, found := findAmount(all, mine)
	if found == "" {
		return Read{Status: "ignored", Detail: "No amount, so not a payment."}
	}
	if notPaymentRe.MatchString(all) {
		return Read{Status: "ignored", Detail: "Not a payment made (declined, a balance or a top-up)."}
	}
	amount, ok := minorUnits(number, wallet.CurrencyExponent(currency))
	if !ok || amount <= 0 {
		return Read{Status: "unparsed", Detail: "Couldn't read the amount " + found + "."}
	}

	p := wallet.Payment{Amount: amount, Currency: currency, Refund: refundRe.MatchString(all), Source: app}
	if c := cardRe.FindStringSubmatch(all); c != nil {
		card := "••" + c[2]
		if c[1] != "" {
			card = c[1] + " " + card
		}
		p.Source = app + " · " + card
	}
	// The shop is the title, unless the title is the amount ("¥550 at Lawson").
	switch {
	case !hasAmount(title, mine) && title != app:
		p.Merchant = title
	default:
		for _, s := range []string{title, text} {
			if at := atRe.FindStringSubmatch(s); at != nil {
				p.Merchant = strings.TrimSpace(cardRe.ReplaceAllString(at[1], ""))
				break
			}
		}
	}
	return Read{Status: "payment", Payment: p}
}

var (
	// A labelled line of a PayPay notification, e.g. "金額:1,291円" (after
	// halfWidth, so the colon is ASCII).
	payPayField = regexp.MustCompile(`(?m)^\s*(お店|店舗名|金額|日時)\s*:\s*(.+?)\s*$`)
	// "Uber Eatsへの支払いが完了しました。"
	payPayTo = regexp.MustCompile(`^(.+?)への支払いが完了しました`)
	// "2026年10月16日 20:19", or the date alone: "2026年10月15日".
	payPayTime = regexp.MustCompile(`^(\d{4})年(\d{1,2})月(\d{1,2})日(?:\s*(\d{1,2}):(\d{2}))?$`)
	// 金額's value: yen, then what was charged abroad, if anything:
	// "1,291円", or "3,477円(22 USD)" (after halfWidth).
	payPayAmount = regexp.MustCompile(`^(\d[\d,]*)\s*円\s*(?:\((.+?)\))?$`)
	// A payment that was cancelled is money back.
	payPayCancel = regexp.MustCompile(`取り?消`)
	// A withdrawal from the balance to the user's bank account:
	// "*****45の 2,000円の出金を受け付けました。".
	payPayWithdrawal = regexp.MustCompile(`^(.+?)の\s*(\d[\d,]*)\s*円の出金を受け付けました`)
	// A top-up into the PayPay balance:
	// "PayPay残高を50,000円チャージしました(取引番号:02429040354345066500)".
	payPayCharge = regexp.MustCompile(`PayPay残高を\s*(\d[\d,]*)\s*円チャージしました`)
)

// payPayBalance labels the PayPay balance's own account, apart from
// "PayPay", whose payments may be paid with PayPay Card.
const payPayBalance = "PayPay balance"

// jst is Japan time, which PayPay's times are in. Japan has no daylight saving.
var jst = time.FixedZone("JST", 9*60*60)

// payPay reads the PayPay app's payment notifications. A PayPay Card
// payment is titled 支払いを受け付けました, with お店, 金額 and 日時 lines;
// a billed one (a phone bill) is titled 支払いが完了しました, with the same
// lines and a 日時 without the time.
// A payment from the PayPay balance is titled PayPay and reads
// 取引が完了しました。 with 金額, 取引番号 and 店舗名 lines, or
// "Uber Eatsへの支払いが完了しました。" with 金額 and 取引番号. The two are
// told apart (Source), so each can go to its own account.
// A card payment abroad gives the amount in yen and what was charged:
// 金額:3,477円(22 USD). It is recorded in yen, noting the foreign amount.
// A withdrawal to the bank is titled PayPay and reads
// "*****45の 2,000円の出金を受け付けました。": a transfer from the balance
// to the bank account it names (To). A charge into the balance reads
// "PayPay残高を50,000円チャージしました": a transfer from the funding
// account into the balance (ToSource). Both are the balance's own, labelled
// payPayBalance: the account learned for "PayPay" is where the user's PayPay
// payments go, which is PayPay Card for one who pays with it.
func payPay(title, text string) Read {
	all := title + "\n" + text
	if m := payPayWithdrawal.FindStringSubmatch(text); m != nil {
		p := wallet.Payment{Currency: "JPY", Source: payPayBalance, Transfer: true, To: strings.TrimSpace(m[1])}
		var ok bool
		if p.Amount, ok = minorUnits(m[2], 0); !ok || p.Amount <= 0 {
			return Read{Status: "unparsed", Detail: "Couldn't read the amount " + m[2] + "円."}
		}
		return Read{Status: "payment", Payment: p}
	}
	if m := payPayCharge.FindStringSubmatch(text); m != nil {
		p := wallet.Payment{Currency: "JPY", Source: "PayPay charge", Transfer: true, ToSource: payPayBalance}
		var ok bool
		if p.Amount, ok = minorUnits(m[1], 0); !ok || p.Amount <= 0 {
			return Read{Status: "unparsed", Detail: "Couldn't read the amount " + m[1] + "円."}
		}
		return Read{Status: "payment", Payment: p}
	}
	fields := map[string]string{}
	for _, m := range payPayField.FindAllStringSubmatch(all, -1) {
		fields[m[1]] = m[2]
	}
	p := wallet.Payment{Currency: "JPY", Refund: refundRe.MatchString(all) || payPayCancel.MatchString(all)}
	switch {
	case strings.Contains(title, "支払いを受け付けました"), strings.Contains(title, "支払いが完了しました"):
		p.Source, p.Merchant = "PayPay Card", fields["お店"]
		if m := payPayTime.FindStringSubmatch(fields["日時"]); m != nil {
			n := func(i int) int { v, _ := strconv.Atoi(m[i]); return v }
			if m[4] == "" { // the date alone: noon that day, unless the notification came that day
				p.Day = time.Date(n(1), time.Month(n(2)), n(3), 0, 0, 0, 0, jst)
				p.OccurredAt = p.Day.Add(12 * time.Hour)
			} else {
				p.OccurredAt = time.Date(n(1), time.Month(n(2)), n(3), n(4), n(5), 0, 0, jst)
			}
		}
		p.Untimed = p.OccurredAt.IsZero()
	case strings.Contains(text, "取引が完了しました"), strings.Contains(text, "支払いが完了しました"):
		p.Source, p.Merchant = "PayPay", fields["店舗名"]
		if m := payPayTo.FindStringSubmatch(text); m != nil && p.Merchant == "" {
			p.Merchant = strings.TrimSpace(m[1])
		}
	default:
		return Read{Status: "ignored", Detail: "Not a PayPay payment."}
	}
	if notPaymentRe.MatchString(all) {
		return Read{Status: "ignored", Detail: "Not a payment made (declined, a balance or a top-up)."}
	}
	amount, ok := fields["金額"]
	if !ok {
		return Read{Status: "unparsed", Detail: "No amount in the notification."}
	}
	m := payPayAmount.FindStringSubmatch(amount)
	if m == nil {
		return Read{Status: "unparsed", Detail: "Couldn't read the amount " + amount + "."}
	}
	if p.Amount, ok = minorUnits(m[1], 0); !ok || p.Amount <= 0 {
		return Read{Status: "unparsed", Detail: "Couldn't read the amount " + amount + "."}
	}
	if m[2] != "" {
		p.Note = "Charged " + strings.TrimSpace(m[2]) + "."
	}
	return Read{Status: "payment", Payment: p}
}

var (
	// 日時's value in a Vpass notification: "2026/11/08 10:22".
	vpassTime = regexp.MustCompile(`^(\d{4})/(\d{1,2})/(\d{1,2})\s+(\d{1,2}):(\d{2})$`)
	// A card that was refused, which Vpass also reports.
	vpassDeclined = regexp.MustCompile(`いただけ|利用不可|不正`)
)

// vpass reads 三井住友カード's per-purchase alerts (ご利用通知サービス),
// titled ご利用のお知らせ, with ◇-marked fields on one line, e.g.
// "◇ご利用カード：Ａｍａｚｏｎマスター　◇日時：2026/11/08 10:22
// ◇利用先：ＡＭＡＺＯＮ．ＣＯ．ＪＰ　◇金額：1,798円". The card's name is
// the Source, so each card can go to its own account. Anything else Vpass
// sends (bills, offers) has no such fields and is ignored.
func vpass(title, text string) Read {
	all := title + "\n" + text
	fields := map[string]string{}
	for _, part := range strings.Split(all, "◇") {
		if k, v, ok := strings.Cut(part, ":"); ok {
			fields[strings.TrimSpace(k)] = strings.TrimSpace(v)
		}
	}
	amount, ok := fields["金額"]
	switch {
	case !ok && strings.Contains(title, "ご利用"):
		return Read{Status: "unparsed", Detail: "No amount in the notification."}
	case !ok:
		return Read{Status: "ignored", Detail: "Not a card payment."}
	case vpassDeclined.MatchString(all) || notPaymentRe.MatchString(title):
		return Read{Status: "ignored", Detail: "Not a payment made (declined, a balance or a top-up)."}
	}
	m := payPayAmount.FindStringSubmatch(amount)
	if m == nil {
		return Read{Status: "unparsed", Detail: "Couldn't read the amount " + amount + "."}
	}
	p := wallet.Payment{Currency: "JPY", Merchant: fields["利用先"], Source: "Vpass",
		Refund: refundRe.MatchString(all) || payPayCancel.MatchString(all)}
	if card := fields["ご利用カード"]; card != "" {
		p.Source = "Vpass · " + card
	}
	if p.Amount, ok = minorUnits(m[1], 0); !ok || p.Amount <= 0 {
		return Read{Status: "unparsed", Detail: "Couldn't read the amount " + amount + "."}
	}
	if m[2] != "" {
		p.Note = "Charged " + strings.TrimSpace(m[2]) + "."
	}
	if t := vpassTime.FindStringSubmatch(fields["日時"]); t != nil {
		n := func(i int) int { v, _ := strconv.Atoi(t[i]); return v }
		p.OccurredAt = time.Date(n(1), time.Month(n(2)), n(3), n(4), n(5), 0, 0, jst)
	}
	return Read{Status: "payment", Payment: p}
}

var (
	// The transit cards a phone can hold, by the name Osaifu-Keitai titles
	// their notifications with: "モバイルSuica".
	transitCard = regexp.MustCompile(`(?i)suica|pasmo|icoca`)
	// What a card paid, and what's left: "-100Yen Balance:2,900Yen" (after
	// halfWidth). The Japanese wording is the likely one, not yet seen.
	osaifuPaid = regexp.MustCompile(`(?i)^[-−]\s*¥?\s*(\d[\d,]*)\s*(?:yen|円)?\s*(?:balance|残高)`)
	// Money put on the card, which what paid for it reports, and a gate
	// passed or the card read without paying: "No charge Balance:2,900Yen".
	osaifuNotPaid = regexp.MustCompile(`(?i)^\+|no charge|チャージ|入金`)
)

// osaifuKeitai reads what the phone's own transit card paid. It names
// neither the shop nor the station, so the payment goes under the card's
// name. The app reports other things too (that it's running, other e-money).
func osaifuKeitai(title, text string) Read {
	m := osaifuPaid.FindStringSubmatch(text)
	switch {
	case !transitCard.MatchString(title):
		return Read{Status: "ignored", Detail: "Not a transit card's payment."}
	case m == nil && osaifuNotPaid.MatchString(text):
		return Read{Status: "ignored", Detail: "Not a payment made (nothing charged, or a top-up)."}
	case m == nil:
		return Read{Status: "unparsed", Detail: "Couldn't read what the card paid."}
	}
	p := wallet.Payment{Currency: "JPY", Merchant: title, Source: "Osaifu-Keitai · " + title, TransitCard: true}
	var ok bool
	if p.Amount, ok = minorUnits(m[1], 0); !ok || p.Amount <= 0 {
		return Read{Status: "unparsed", Detail: "Couldn't read the amount " + m[1] + "円."}
	}
	return Read{Status: "payment", Payment: p}
}

func hasAmount(s, mine string) bool {
	_, _, found := findAmount(s, mine)
	return found != ""
}

// halfWidth turns full-width letters, digits and spaces into ASCII.
func halfWidth(s string) string {
	return strings.Map(func(r rune) rune {
		switch {
		case r >= 0xFF01 && r <= 0xFF5E:
			return r - 0xFEE0
		case r == 0x3000:
			return ' '
		}
		return r
	}, s)
}
