-- One-off payments the user expects (internal/recurring, upcoming.go): a
-- card's bill on its due date, a transfer they plan, a bill that won't come
-- back. Each is paid by the record that turns up for it (an import, a
-- notification, by hand): transaction_id, found when asked and kept, so a
-- deleted record makes it due again. Repeating payments stay in
-- recurring_payments. The previous release doesn't read this table.
CREATE TABLE upcoming_payments (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id        BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name           TEXT NOT NULL,
    kind           TEXT NOT NULL CHECK (kind IN ('transfer', 'expense', 'income')),
    amount         BIGINT NOT NULL CHECK (amount > 0),
    due_date       DATE NOT NULL,
    -- Where the money comes from (income: where it goes).
    account_id     BIGINT NOT NULL REFERENCES wallet_accounts (id) ON DELETE CASCADE,
    -- A transfer's other side, e.g. the card a bank account pays.
    to_account_id  BIGINT REFERENCES wallet_accounts (id) ON DELETE CASCADE,
    category_id    BIGINT REFERENCES categories (id) ON DELETE SET NULL,
    note           TEXT NOT NULL DEFAULT '',
    transaction_id BIGINT REFERENCES transactions (id) ON DELETE SET NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX upcoming_payments_user_idx ON upcoming_payments (user_id, due_date);
CREATE UNIQUE INDEX upcoming_payments_transaction_idx ON upcoming_payments (transaction_id);
