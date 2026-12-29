package recurring

import (
	"context"
	"slices"
	"time"
)

// identifyWindow is how far from its due date a charge can be and still be
// taken as a recurring payment's.
const identifyWindow = 7 * 24 * time.Hour

// Identify names a charge its card reported without the shop (PayPay Card's
// Visa国内加盟店, say): it is the one active recurring expense paid from
// the account, whose next payment costs exactly the amount and is due within
// a week of the charge. It answers the payee that recurring payment's
// records go by (its name if it has none), or "" when none fits or several
// do.
func (s *Store) Identify(ctx context.Context, userID, accountID, amount int64, at time.Time) (string, error) {
	list, err := s.List(ctx, userID)
	if err != nil {
		return "", err
	}
	records, err := s.payments(ctx, userID, at.Add(-history), at.Location())
	if err != nil {
		return "", err
	}
	return identify(list, records, accountID, amount, dateOf(at)), nil
}

// identify is Identify's choice among the recurring payments, from the
// records (newest first) as they stood on the charge's day.
func identify(list []Recurring, records []Payment, accountID, amount int64, day Date) string {
	// A charge read late mustn't see the payments that came after it.
	if i := slices.IndexFunc(records, func(p Payment) bool { return !day.before(p.Date) }); i >= 0 {
		records = records[i:]
	} else {
		records = nil
	}
	name, found := "", 0
	for _, r := range list {
		if !r.Active || r.Kind == "income" || r.ToAccountID != nil {
			continue
		}
		r.status(records, day)
		gap := r.NextDue.Sub(day.Time).Abs()
		if r.Estimate != amount || gap > identifyWindow || !r.paidFrom(accountID) {
			continue
		}
		found++
		name = r.Name
		if r.LastPaid != nil {
			name = r.LastPaid.Label
		}
	}
	if found != 1 {
		return ""
	}
	return name
}

// paidFrom reports whether r is paid from the account: its last payment's,
// or the account it was given if it has no payments yet.
func (r *Recurring) paidFrom(accountID int64) bool {
	if r.LastPaid != nil {
		return r.LastPaid.accountID == accountID
	}
	return r.AccountID != nil && *r.AccountID == accountID
}
