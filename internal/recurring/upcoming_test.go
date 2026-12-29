package recurring

import (
	"testing"

	"github.com/rudnam/wallet-app/internal/wallet"
)

func TestPlan(t *testing.T) {
	t.Parallel()
	today := mustDate(t, "2026-12-19")
	bank, card, amazon, paypayBank := int64(1), int64(2), int64(3), int64(4)
	accounts := []wallet.Account{
		{ID: bank, Kind: "bank", Balance: 242698},
		{ID: card, Kind: "credit_card", Balance: -244019},
		{ID: amazon, Kind: "credit_card", Balance: -95000},
		{ID: paypayBank, Kind: "bank", Balance: 304035},
	}
	txID := int64(99)
	oneOffs := []OneOff{
		{ID: 1, Name: "PayPay Card", Kind: "transfer", Amount: 121253, DueDate: mustDate(t, "2026-12-28"), AccountID: bank, ToAccountID: &card},
		{ID: 2, Name: "Amazon Mastercard", Kind: "transfer", Amount: 66678, DueDate: mustDate(t, "2026-12-28"), AccountID: bank, ToAccountID: &amazon},
		{ID: 3, Name: "Early payment", Kind: "transfer", Amount: 27200, DueDate: mustDate(t, "2026-12-21"), AccountID: bank, ToAccountID: &amazon, TransactionID: &txID},
		{ID: 4, Name: "Rent", Kind: "expense", Amount: 80000, DueDate: mustDate(t, "2027-01-27"), AccountID: bank},
	}
	next := mustDate(t, "2026-12-25")
	far := mustDate(t, "2027-04-01")
	list := []Recurring{
		{ID: 7, Name: "Salary", Kind: "income", Months: 1, Active: true, Estimate: 300000, NextDue: &next, AccountID: &bank},
		{ID: 8, Name: "Insurance", Kind: "bill", Months: 12, Active: true, Estimate: 50000, NextDue: &far, AccountID: &bank},
		{ID: 9, Name: "Gym", Kind: "subscription", Months: 1, Active: false, Estimate: 8000, NextDue: &next},
	}
	u := plan(oneOffs, list, accounts, today)

	var names []string
	for _, it := range u.Upcoming {
		names = append(names, it.Name)
	}
	want := []string{"Early payment", "Salary", "PayPay Card", "Amazon Mastercard", "Rent"}
	if len(names) != len(want) {
		t.Fatalf("items %v, want %v (no stopped one, none past the horizon)", names, want)
	}
	for i := range want {
		if names[i] != want[i] {
			t.Fatalf("items %v, want %v", names, want)
		}
	}
	byName := map[string]Item{}
	for _, it := range u.Upcoming {
		byName[it.Name] = it
	}
	if it := byName["Early payment"]; it.Status != "paid" || it.BalanceAfter != nil {
		t.Errorf("a paid one counts no more: %+v", it)
	}
	if it := byName["Salary"]; it.Type != "recurring" || it.Kind != "income" || *it.BalanceAfter != 542698 {
		t.Errorf("salary %+v", it)
	}
	if it := byName["Amazon Mastercard"]; *it.BalanceAfter != 542698-121253-66678 || it.Short {
		t.Errorf("after both bills %+v", it)
	}
	if it := byName["Rent"]; *it.BalanceAfter != 542698-121253-66678-80000 {
		t.Errorf("rent %+v", it)
	}
	if u.Soon.Count != 2 || u.Soon.Total != 121253+66678 || u.Soon.Until.String() != "2026-12-28" || u.Soon.Short {
		t.Errorf("soon %+v: the two bills in the next two weeks, the paid one and the salary not counted", u.Soon)
	}

	// Without the salary, MUFG doesn't cover both bills: the second is short.
	u = plan(oneOffs, list[1:], []wallet.Account{{ID: bank, Kind: "bank", Balance: 150000}, accounts[1], accounts[2]}, today)
	if it := u.Upcoming[2]; it.Name != "Amazon Mastercard" || !it.Short || !u.Soon.Short || *u.Soon.ShortAccountID != bank {
		t.Errorf("short %+v, soon %+v", it, u.Soon)
	}
	if it := u.Upcoming[1]; it.Short {
		t.Errorf("the card bill MUFG still covers isn't short: %+v", it)
	}
}

func mustDate(t *testing.T, s string) Date {
	t.Helper()
	d, err := parseDate(s)
	if err != nil {
		t.Fatal(err)
	}
	return d
}
