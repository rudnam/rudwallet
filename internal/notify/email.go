package notify

// Payments an assistant read from the user's mail (internal/mcp/email.go):
// a second way a payment is reported, recorded like a notification's.

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"strconv"
	"time"

	"github.com/rudnam/wallet-app/internal/wallet"
)

// Email is one payment an email reports.
type Email struct {
	// ID is the email's own, the same each time it's read. Part tells the
	// payments of one email apart.
	ID   string
	Part int
	// Sender is the address it came from, and the card its account is
	// learned under (wallet.CardRule).
	Sender   string
	Received time.Time
	Payment  wallet.Payment
}

// ReceiveEmail records the payment, unless this email was recorded before
// (Duplicate) or the payment was, another way (matched).
func (s *Service) ReceiveEmail(ctx context.Context, userID int64, in Email) (Notification, error) {
	sum := sha256.Sum256([]byte(in.ID + "\x00" + strconv.Itoa(in.Part)))
	n, fresh, err := s.store.claim(ctx, userID, wallet.EmailPackage+"|"+hex.EncodeToString(sum[:16]),
		Incoming{Package: wallet.EmailPackage, App: in.Sender}, in.Received)
	if err != nil || !fresh {
		n.Duplicate = !fresh
		return n, err
	}
	in.Payment.Email, in.Payment.Source = true, in.Sender
	n.Status, n.Detail = "payment", ""
	return s.record(ctx, userID, n, in.Payment)
}
