package wallet

import (
	"slices"
	"testing"
)

func TestPayPayWithdrawal(t *testing.T) {
	t.Parallel()
	for _, c := range []struct {
		what, payee string
		want        bool
	}{
		{"出金", "PayPay銀行 *****45", true},
		{"Bank Transfer", "三菱ＵＦＪ銀行 *****44", true},
		{"-", "PayPay銀行 ＊＊＊＊＊45", true},
		{"支払い", "ローソン", false},
		{"送った金額", "サミー", false},
		{"支払い", "銀行カフェ", false},
	} {
		if got := payPayWithdrawal(c.what, c.payee); got != c.want {
			t.Errorf("payPayWithdrawal(%q, %q) = %v", c.what, c.payee, got)
		}
	}
	if w := bankWords("三菱ＵＦＪ銀行 *****44"); !slices.Contains(w, "mufg") {
		t.Errorf("MUFG's words: %v", w)
	}
	if w := bankWords("PayPay銀行 *****45"); !slices.Contains(w, "paypay") {
		t.Errorf("PayPay Bank's words: %v", w)
	}
	if bankWords("どこかの銀行") != nil {
		t.Error("an unknown bank has no words")
	}
}
