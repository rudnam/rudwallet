package notify

import "testing"

// Notifications as banks, e-wallets and bank texts word them, from apps a
// user picked (Settings › Payment notifications › Other apps).
func TestParseAny(t *testing.T) {
	t.Parallel()
	tests := []struct {
		name, app, title, text, mine string
		status                       string
		amount                       int64
		currency, merchant           string
		in                           bool
	}{
		{name: "e-wallet payment", app: "GCash", mine: "PHP", title: "GCash",
			text:   "You have paid PHP 250.00 to JOLLIBEE FOODS CORP on 01-12-2026 10:22 AM. Ref. No. 1234567890.",
			status: "payment", amount: 25000, currency: "PHP", merchant: "JOLLIBEE FOODS CORP"},
		{name: "e-wallet money in", app: "GCash", mine: "PHP", title: "GCash",
			text:   "You have received PHP 1,000.00 from JUAN DELA CRUZ. Ref. No. 9876543210.",
			status: "payment", amount: 100000, currency: "PHP", merchant: "JUAN DELA CRUZ", in: true},
		{name: "someone sent you", app: "Venmo", mine: "USD", title: "Venmo", text: "Alex Kim sent you $20.00",
			status: "payment", amount: 2000, currency: "USD", in: true},
		{name: "bank text", app: "Messages", mine: "INR", title: "AX-HDFCBK",
			text:   "Rs.500.00 debited from a/c **1234 on 12-01-26 to VPA swiggy@icici (UPI Ref No 123456789). Not you? Call 18002586161",
			status: "payment", amount: 50000, currency: "INR", merchant: "VPA swiggy@icici"},
		{name: "card payment with balance after", app: "Messages", mine: "INR", title: "VM-ICICIB",
			text:   "INR 1,249.00 spent on ICICI Bank Card XX4321 on 05-Dec-26 at AMAZON PAY. Avl Limit: INR 48,751.00. Never share your OTP.",
			status: "payment", amount: 124900, currency: "INR", merchant: "AMAZON PAY"},
		{name: "amount at a shop", app: "Monzo", mine: "GBP", title: "£4.50 at Pret A Manger", text: "☕",
			status: "payment", amount: 450, currency: "GBP", merchant: "Pret A Manger"},
		{name: "paid at", app: "Revolut", mine: "EUR", title: "Paid €12.40 at Café Central", text: "",
			status: "payment", amount: 1240, currency: "EUR", merchant: "Café Central"},
		{name: "portuguese", app: "Nubank", mine: "BRL", title: "Compra aprovada",
			text:   "Compra de R$ 45,90 APROVADA em PADARIA REAL para o cartão com final 1234",
			status: "payment", amount: 4590, currency: "BRL", merchant: "PADARIA REAL"},
		{name: "german", app: "N26", mine: "EUR", title: "Zahlung", text: "Zahlung von 12,50 € an REWE Markt",
			status: "payment", amount: 1250, currency: "EUR", merchant: "REWE Markt"},
		{name: "japanese debit", app: "楽天銀行", mine: "JPY", title: "【デビット】ご利用のお知らせ", text: "ご利用金額 1,280円 ご利用先 ローソン",
			status: "payment", amount: 1280, currency: "JPY"},
		{name: "credited to a debit card", app: "Chase", mine: "USD", title: "Chase", text: "$45.00 was credited to your debit card ending 9876",
			status: "payment", amount: 4500, currency: "USD", in: true},
		{name: "refund", app: "Chase", mine: "USD", title: "Chase", text: "Refund of $19.99 from Target",
			status: "payment", amount: 1999, currency: "USD", merchant: "Target", in: true},
		{name: "abroad", app: "Wise", mine: "PHP", title: "Wise", text: "You spent $5.00 at Blue Bottle Coffee",
			status: "payment", amount: 500, currency: "USD", merchant: "Blue Bottle Coffee"},

		{name: "code", app: "Messages", mine: "INR", title: "AD-SBIOTP", text: "Your OTP for transaction of Rs 500 at Amazon is 123456. Do not share.",
			status: "ignored"},
		{name: "declined", app: "Chase", mine: "USD", title: "Chase", text: "Your card payment of $20.00 at Shell was declined",
			status: "ignored"},
		{name: "offer", app: "GCash", mine: "PHP", title: "GCash", text: "Get 20% off when you pay PHP 500 or more!",
			status: "ignored"},
		{name: "bill due", app: "BPI", mine: "PHP", title: "BPI", text: "Your payment of PHP 3,200.00 is due on Dec 15.",
			status: "ignored"},
		{name: "balance", app: "Chase", mine: "USD", title: "Chase", text: "Your balance is $1,234.56",
			status: "ignored"},
		{name: "top-up", app: "Revolut", mine: "EUR", title: "Revolut", text: "You topped up €50.00",
			status: "ignored"},
		{name: "chat without a payment", app: "Messages", mine: "USD", title: "Sam", text: "Lunch was $12, pay me back?",
			status: "ignored"},
		{name: "no amount", app: "Messages", mine: "USD", title: "Sam", text: "See you at 7",
			status: "ignored"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			r := ParseAny(tt.app, tt.title, tt.text, tt.mine)
			if r.Status != tt.status {
				t.Fatalf("status = %q (%s), want %q", r.Status, r.Detail, tt.status)
			}
			if r.Status != "payment" {
				return
			}
			p := r.Payment
			if p.Amount != tt.amount || p.Currency != tt.currency || p.Merchant != tt.merchant || p.Refund != tt.in || p.Source != tt.app || !p.Unsure {
				t.Errorf("got %d %s %q in=%v from %q unsure=%v, want %d %s %q in=%v from %q",
					p.Amount, p.Currency, p.Merchant, p.Refund, p.Source, p.Unsure, tt.amount, tt.currency, tt.merchant, tt.in, tt.app)
			}
		})
	}
}
