package notify

import (
	"regexp"
	"strings"

	"github.com/rudnam/wallet-app/internal/wallet"
)

// Notifications from apps the user picked themselves (Settings › Payment
// notifications › Other apps): their bank's or e-wallet's app, or the
// messaging app their bank texts them in. Their wording is anyone's, so they
// are read by general rules: an amount in a currency, words saying money
// went out or came in, and the shop after "at", "to" or "from". What they
// become always waits in "to check" (Payment.Unsure): a rule that guessed
// wrong must not count by itself.

var (
	// Money that went out: paid, spent, charged, debited, sent, withdrawn,
	// in the languages of the countries most of the world banks in.
	spentRe = regexp.MustCompile(`(?i)\bpaid\b|\bpayments?\b|\bspent\b|\bspend\b|purchase|\bbought\b|charged|\bdebit|withdr[ae]w|\bsent\b|transferred|transfer to|\bused\b|` +
		`支払|お支払い|決済|ご利用|利用しました|引き落とし|引落|出金|送金|` +
		`pagaste|pagado|pago|compra|cargo|débito|retiro|enviaste|transferiste|` +
		`pagou|pagamento|compra|débito|saque|enviou|transferiu|` +
		`paiement|payé|achat|débit|retrait|envoyé|virement émis|` +
		`zahlung|bezahlt|abbuchung|belastet|lastschrift|überwiesen|` +
		`pagamento|pagato|addebit|acquisto|prelievo|` +
		`betaling|betaald|afgeschreven|` +
		`płatność|zapłac|obciąż|transakcja kartą|` +
		`ödeme|harcama|` +
		`pembayaran|dibayar|pembelian|transfer keluar|didebit|` +
		`nagbayad|binayaran|bayad|ipinadala|` +
		`thanh toán|chi tiêu|trừ|` +
		`ชำระ|จ่าย|ถอน|โอนเงินออก|` +
		`결제|출금|이체|승인|` +
		`支付|消费|付款|扣款|转出|消費|扣款|` +
		`भुगतान|डेबिट`)
	// Money that came in: received, credited, deposited, someone sent you.
	receivedRe = regexp.MustCompile(`(?i)received|you got|sent you|credited|deposit|incoming|cash.?in|added to your|` +
		`入金|受け取り|受取|振込がありました|` +
		`recibiste|recibido|acreditad|abono|depósito|` +
		`recebeu|recebido|creditad|` +
		`reçu|crédité|virement reçu|` +
		`erhalten|gutgeschrieben|eingang|` +
		`ricevuto|accreditat|` +
		`ontvangen|bijgeschreven|` +
		`otrzyma|wpływ|uznan|` +
		`alındı|yatırıldı|` +
		`diterima|masuk|dikredit|` +
		`natanggap|tinanggap|` +
		`nhận|ghi có|cộng|` +
		`ได้รับ|เงินเข้า|` +
		`입금|받았|` +
		`收到|到账|入账|收款|` +
		`प्राप्त|क्रेडिट`)
	// Notifications with an amount that aren't money moving: a refused or
	// failed payment, a code to type in, a bill or statement due, an offer.
	// (Payment alerts often end "never share your OTP" or mention reward
	// points, so those words alone don't count.)
	notMovedRe = regexp.MustCompile(`(?i)declin|fail|unsuccessful|couldn.t|could not|not complete|reversed|` +
		`otp (?:is|for)|is your (?:otp|code|verification|one.?time)|verification code|security code|one.?time (?:password|pin|code)|` +
		`payment due|is due|due date|due on|minimum (?:amount|payment)|statement is ready|bill is ready|reminder|` +
		`\boffer\b|cashback up to|up to \d|\d+ ?% off|\bpromo|voucher|coupon|` +
		`拒否|失敗|できません|認証コード|確認コード|ワンタイムパスワード|お支払い期限|お支払い予定|キャンペーン|クーポン|` +
		`rechaz|fallid|no se pudo|código de verificación|código de seguridad|fecha límite|promoción|cupón|` +
		`recusad|falh|não foi|código de verificação|código de segurança|vencimento|promoção|cupom|` +
		`refusé|échou|code de vérification|code de sécurité|échéance|promotion|` +
		`abgelehnt|fehlgeschlagen|bestätigungscode|sicherheitscode|fällig|gutschein|` +
		`ditolak|gagal|kode otp|kode verifikasi|jatuh tempo|` +
		`tinanggihan|nabigo|` +
		`bị từ chối|thất bại|mã xác|mã otp|` +
		`ถูกปฏิเสธ|ไม่สำเร็จ|รหัส otp|รหัสยืนยัน|` +
		`거절|실패|인증번호|` +
		`拒绝|失败|验证码|拒絕|驗證碼|优惠券|` +
		`अस्वीकृत|विफल`)
	// A card named in passing ("credited to your debit card") says nothing about which way money went.
	cardWordsRe = regexp.MustCompile(`(?i)\b(?:debit|credit)\s+card\b|デビットカード|クレジットカード`)
	// "£4.50 at Pret": an amount and a shop (a name, capitalised) is a payment,
	// even without a verb; "see you at 7" or "at home" isn't.
	atShopRe = regexp.MustCompile(`(?:^|\s)(?:[Aa][Tt]|@)\s+\p{Lu}`)
	// Topping up a wallet moves money between the user's own accounts.
	topUpRe = regexp.MustCompile(`(?i)top.?up|topped up|reload|チャージ|recarga|recharg|aufgeladen|isi ulang|nạp tiền|เติมเงิน|충전|充值|儲值`)

	// The other side of a payment: the shop after "at", "to", "from" and
	// their like, up to where the sentence moves on (on a date, via a
	// card, a full stop).
	partyRe = regexp.MustCompile(`(?i)(?:^|[\s(])(at|@|to|from|en|em|a|à|chez|de|bei|an|von|presso|da|bij|aan|van|w|u|di|ke|dari|sa|kay|mula kay|tại|cho|từ|ที่|ให้|จาก)\s+` +
		`([^\n.,;!()]{2,60}?)` +
		`(?:\s+(?:on|via|with|using|for|ref|ref\.|at|el|le|am|op|pada|noong|lúc|ngày|vào|เมื่อ|del|du|vom|para|por|pour|für|untuk|com|con|avec|mit|dengan|no dia|em)\b|\s+\d{1,2}[/-]|\s*[\n.,;!()]|\s*$)`)
	// Words that mean an account or card, not a shop: "to your account", "from Visa ••1234".
	notPartyRe = regexp.MustCompile(`(?i)\b(?:your|you|my|account|a/c|acct|card|cartão|cartao|tarjeta|carte|karte|kartu|wallet|balance|saldo|compte|konto|conta|cuenta|rekening|tài khoản)\b|[•·*x]{2,}\d|^\d`)
)

// ParseAny reads a notification from an app the user picked, named app on
// their phone, for a wallet in currency mine. It is a payment if it has an
// amount and says money went out or came in; anything else is ignored.
func ParseAny(app, title, text, mine string) Read {
	title, text = halfWidth(strings.TrimSpace(title)), halfWidth(strings.TrimSpace(text))
	all := title + "\n" + text
	number, currency, found := findAmount(all, mine)
	switch {
	case found == "":
		return Read{Status: "ignored", Detail: "No amount, so not a payment."}
	case notMovedRe.MatchString(all):
		return Read{Status: "ignored", Detail: "Not money moving (declined, a code, a bill due or an offer)."}
	case topUpRe.MatchString(all):
		return Read{Status: "ignored", Detail: "A top-up, between your own accounts."}
	}
	words := cardWordsRe.ReplaceAllString(all, "")
	in, out := receivedRe.FindStringIndex(words), spentRe.FindStringIndex(words)
	if out == nil {
		out = atShopRe.FindStringIndex(words)
	}
	if in == nil && out == nil && !refundRe.MatchString(words) {
		return Read{Status: "ignored", Detail: "Doesn't say money was paid or received."}
	}
	// Money in when it says so first, or is a refund, or someone "sent you" it (which says "sent" too).
	refund := refundRe.MatchString(words) || strings.Contains(strings.ToLower(words), "sent you") ||
		(in != nil && (out == nil || in[0] < out[0]))
	amount, ok := minorUnits(number, wallet.CurrencyExponent(currency))
	if !ok || amount <= 0 {
		return Read{Status: "unparsed", Detail: "Couldn't read the amount " + found + "."}
	}
	p := wallet.Payment{Amount: amount, Currency: currency, Refund: refund, Source: app, Unsure: true, Merchant: party(title, text, refund, mine)}
	return Read{Status: "payment", Payment: p}
}

// party is who was paid (or, for money in, who paid): the words after "at"
// or "to" ("from" for money in) in the title or text, or "" if none.
func party(title, text string, in bool, mine string) string {
	var best string
	bestRank := 99
	for _, s := range []string{title, text} {
		for _, m := range partyRe.FindAllStringSubmatch(s, -1) {
			word, name := strings.ToLower(m[1]), strings.TrimSpace(m[2])
			if notPartyRe.MatchString(name) || hasAmount(name, mine) {
				continue
			}
			rank := 2 // a preposition that could go either way: "a", "de", "sa"
			switch {
			case !in && (word == "at" || word == "@" || word == "chez" || word == "bei" || word == "presso" || word == "tại" || word == "ที่"):
				rank = 0
			case !in && (word == "to" || word == "à" || word == "an" || word == "aan" || word == "ke" || word == "kay" || word == "cho" || word == "ให้"):
				rank = 1
			case in && (word == "from" || word == "von" || word == "van" || word == "dari" || word == "mula kay" || word == "từ" || word == "จาก"):
				rank = 0
			case word == "at" || word == "to" || word == "from":
				rank = 3
			}
			if rank < bestRank {
				best, bestRank = name, rank
			}
		}
	}
	// No title stands in for it: in a messaging app the title is who texted (the bank), not the shop.
	return best
}
