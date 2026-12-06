-- How the user's own statement files are laid out: which column is the
-- date, the amount and what it was (internal/wallet, BankFormat), set up
-- once and known again by the file's header row (signature). The previous
-- release doesn't read it.
CREATE TABLE import_formats (
    user_id    BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    signature  TEXT NOT NULL,
    format     JSONB NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, signature)
);
