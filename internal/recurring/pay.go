package recurring

import (
	"context"
	"slices"
	"time"
)

// payDays is how long ago the last pay may be: a month's, with time for the
// next to be late.
const payDays = 45

// salaryIcons mark the category pay goes under, whatever its name (the
// second is what older wallets keep).
var salaryIcons = []string{"salary", "💼"}

// Pay is the user's last pay, and when the next one is due.
type Pay struct {
	TransactionID int64
	Payee         string
	Amount        int64
	Day           Date
	// Until is the next payday.
	Until Date
}

// LastPay finds it among the user's records: confirmed income under Salary,
// or that a recurring income of theirs expects. Something much smaller than
// the largest of them (a refunded expense, an allowance) isn't pay. Nil
// without one, or once the next is overdue.
func (h *Handler) LastPay(ctx context.Context, userID int64, now time.Time, zone *time.Location) (*Pay, error) {
	today := dateOf(now.In(zone))
	records, err := h.store.payments(ctx, userID, now.Add(-history), zone)
	if err != nil {
		return nil, err
	}
	list, err := h.store.List(ctx, userID)
	if err != nil {
		return nil, err
	}
	return lastPay(records, list, today), nil
}

func lastPay(records []Payment, list []Recurring, today Date) *Pay {
	expected := func(p Payment) *Recurring {
		for i := range list {
			if r := &list[i]; r.Active && r.Kind == "income" && r.fits(p) {
				return r
			}
		}
		return nil
	}
	var largest int64
	var found []Payment
	since := today.addDays(-2 * payDays)
	for _, p := range records {
		if p.kind != "income" || !p.Confirmed || p.Date.before(since) || today.before(p.Date) || !p.salary && expected(p) == nil {
			continue
		}
		found = append(found, p)
		largest = max(largest, p.Amount)
	}
	i := slices.IndexFunc(found, func(p Payment) bool { return p.Amount*2 >= largest })
	if i < 0 || found[i].Date.before(today.addDays(-payDays)) {
		return nil
	}
	p := found[i]
	pay := &Pay{TransactionID: p.TransactionID, Payee: p.Label, Amount: p.Amount, Day: p.Date, Until: p.Date.addMonths(1, p.Date.Day())}
	if r := expected(p); r != nil {
		pay.Until = p.Date.addMonths(r.Months, r.StartDate.Day())
		if !p.Date.addDays(20 * r.Months).before(pay.Until) {
			// Paid early or late across a month's end: a whole month on from then.
			pay.Until = p.Date.addMonths(r.Months, p.Date.Day())
		}
	}
	if pay.Until.before(today) {
		return nil
	}
	return pay
}
