-- Payments the user's own AI assistant reads from their mail
-- (internal/notify/email.go, internal/mcp/email.go). Each email is a
-- payment_notifications row with the package 'email', so mail and
-- notifications share one check against recording a payment twice; none of
-- an email's text is kept. This is up to when the assistant has read.
ALTER TABLE user_settings ADD COLUMN email_read_until DATETIME;
