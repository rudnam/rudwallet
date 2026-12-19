-- The whole schema, in SQLite's dialect: what 001–027 built in PostgreSQL
-- (002 was deleted), squashed when RudWallet moved to SQLite (git history
-- has the old files).
--
-- Amounts are whole numbers of the currency's smallest unit (INTEGER), so
-- money is exact. Timestamps are UTC text in DATETIME columns. Queries pass
-- times from Go (db.Now()); a created_at left out of an INSERT defaults to
-- the database's UTC clock in the same format. recurring_payments.start_date
-- and upcoming_payments.due_date are 'YYYY-MM-DD' text.
--
-- Ids are AUTOINCREMENT, so that, as in PostgreSQL, an id is never given
-- again after its row is deleted: a deleted record keeps its id to be
-- restored with.
--
-- A record's tags are rows of transaction_tags (the end of this file), since
-- the record list filters and searches by them. Lists that are only read
-- whole are JSON arrays in TEXT: deleted_transactions' notification_ids,
-- duplicate_ids and tags (kept to restore a record as it was),
-- recurring_payments.matches and mcp_clients.redirect_uris.
-- import_formats.format is a JSON object.

CREATE TABLE app_codes (
    code_hash BLOB NOT NULL,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    challenge BLOB NOT NULL,
    expires_at DATETIME NOT NULL,
    PRIMARY KEY (code_hash)
);
CREATE INDEX app_codes_user_id_idx ON app_codes (user_id);

CREATE TABLE budgets (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    category_id INTEGER REFERENCES categories (id) ON DELETE CASCADE,
    amount INTEGER NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    CHECK ((amount > 0))
);
CREATE INDEX budgets_user_id_idx ON budgets (user_id);

CREATE TABLE categories (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    kind TEXT NOT NULL,
    icon TEXT DEFAULT '' NOT NULL,
    color TEXT DEFAULT '#66706b' NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    parent_id INTEGER REFERENCES categories (id) ON DELETE SET NULL,
    UNIQUE (user_id, kind, name),
    CHECK ((kind IN ('expense', 'income')))
);
CREATE INDEX categories_parent_id_idx ON categories (parent_id) WHERE parent_id IS NOT NULL;

CREATE TABLE deleted_transactions (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind TEXT NOT NULL,
    amount INTEGER NOT NULL,
    account_id INTEGER NOT NULL REFERENCES wallet_accounts (id) ON DELETE CASCADE,
    to_account_id INTEGER REFERENCES wallet_accounts (id) ON DELETE CASCADE,
    category_id INTEGER REFERENCES categories (id) ON DELETE SET NULL,
    occurred_at DATETIME NOT NULL,
    payee TEXT NOT NULL,
    note TEXT NOT NULL,
    status TEXT NOT NULL,
    source TEXT NOT NULL,
    source_label TEXT NOT NULL,
    duplicate_of_id INTEGER,
    import_key TEXT,
    created_at DATETIME NOT NULL,
    notification_ids TEXT DEFAULT '[]' NOT NULL,
    duplicate_ids TEXT DEFAULT '[]' NOT NULL,
    deleted_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    tags TEXT DEFAULT '[]' NOT NULL,
    set_aside BOOLEAN DEFAULT false NOT NULL,
    import_batch_id INTEGER
);
CREATE INDEX deleted_transactions_user_idx ON deleted_transactions (user_id, deleted_at);

CREATE TABLE email_tokens (
    token_hash BLOB NOT NULL,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    email TEXT NOT NULL,
    expires_at DATETIME NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    PRIMARY KEY (token_hash)
);
CREATE INDEX email_tokens_user_id_idx ON email_tokens (user_id);

CREATE TABLE import_batches (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    source TEXT NOT NULL,
    label TEXT DEFAULT '' NOT NULL,
    period_from DATETIME,
    period_to DATETIME,
    imported INTEGER DEFAULT 0 NOT NULL,
    duplicates INTEGER DEFAULT 0 NOT NULL,
    matched INTEGER DEFAULT 0 NOT NULL,
    skipped INTEGER DEFAULT 0 NOT NULL,
    adjusted_account_id INTEGER REFERENCES wallet_accounts (id) ON DELETE SET NULL,
    adjusted_amount INTEGER DEFAULT 0 NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    undone_at DATETIME
);
CREATE INDEX import_batches_user_idx ON import_batches (user_id, created_at DESC);

CREATE TABLE import_formats (
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    signature TEXT NOT NULL,
    format TEXT NOT NULL,
    updated_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    PRIMARY KEY (user_id, signature)
);

CREATE TABLE import_skips (
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    source TEXT NOT NULL,
    PRIMARY KEY (user_id, source)
);

CREATE TABLE mcp_auth_codes (
    code_hash BLOB NOT NULL,
    client_id TEXT NOT NULL REFERENCES mcp_clients (client_id) ON DELETE CASCADE,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    redirect_uri TEXT NOT NULL,
    code_challenge TEXT NOT NULL,
    expires_at DATETIME NOT NULL,
    read_only BOOLEAN DEFAULT false NOT NULL,
    PRIMARY KEY (code_hash)
);

CREATE TABLE mcp_clients (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    client_id TEXT NOT NULL,
    name TEXT NOT NULL,
    redirect_uris TEXT NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    UNIQUE (client_id)
);

CREATE TABLE mcp_tokens (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    token_hash BLOB NOT NULL,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name TEXT DEFAULT '' NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    last_used_at DATETIME,
    client_id TEXT REFERENCES mcp_clients (client_id) ON DELETE CASCADE,
    expires_at DATETIME,
    refresh_hash BLOB,
    read_only BOOLEAN DEFAULT false NOT NULL,
    UNIQUE (refresh_hash),
    UNIQUE (token_hash)
);
CREATE INDEX mcp_tokens_user_id_idx ON mcp_tokens (user_id);

CREATE TABLE notification_templates (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    package TEXT NOT NULL,
    app_name TEXT DEFAULT '' NOT NULL,
    amount_before TEXT NOT NULL,
    amount_after TEXT NOT NULL,
    amount_first BOOLEAN DEFAULT false NOT NULL,
    shop_before TEXT,
    shop_after TEXT,
    title TEXT,
    money_in BOOLEAN DEFAULT false NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL
);
CREATE INDEX notification_templates_user ON notification_templates (user_id, package);

CREATE TABLE password_tokens (
    token_hash BLOB NOT NULL,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    email TEXT NOT NULL,
    expires_at DATETIME NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    PRIMARY KEY (token_hash)
);
CREATE INDEX password_tokens_user_id_idx ON password_tokens (user_id);

CREATE TABLE payee_rules (
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    payee_key TEXT NOT NULL,
    category_id INTEGER NOT NULL REFERENCES categories (id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, payee_key)
);

CREATE TABLE payment_notifications (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    dedup_key TEXT NOT NULL,
    package TEXT NOT NULL,
    title TEXT DEFAULT '' NOT NULL,
    body TEXT DEFAULT '' NOT NULL,
    posted_at DATETIME NOT NULL,
    status TEXT NOT NULL,
    detail TEXT DEFAULT '' NOT NULL,
    transaction_id INTEGER REFERENCES transactions (id) ON DELETE SET NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    app_name TEXT DEFAULT '' NOT NULL,
    template_id INTEGER REFERENCES notification_templates (id) ON DELETE SET NULL,
    UNIQUE (user_id, dedup_key),
    CHECK ((status IN ('payment', 'matched', 'ignored', 'unparsed')))
);
CREATE INDEX payment_notifications_tx_idx ON payment_notifications (transaction_id);
CREATE INDEX payment_notifications_user_idx ON payment_notifications (user_id, created_at DESC);

CREATE TABLE recurring_dismissed (
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    key TEXT NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    PRIMARY KEY (user_id, key)
);

CREATE TABLE recurring_payments (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    kind TEXT NOT NULL,
    matches TEXT DEFAULT '[]' NOT NULL,
    amount INTEGER NOT NULL,
    months INTEGER DEFAULT 1 NOT NULL,
    start_date TEXT NOT NULL,
    category_id INTEGER REFERENCES categories (id) ON DELETE SET NULL,
    account_id INTEGER REFERENCES wallet_accounts (id) ON DELETE SET NULL,
    active BOOLEAN DEFAULT true NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    CHECK ((amount > 0)),
    CHECK ((kind IN ('subscription', 'bill', 'income'))),
    CHECK ((months IN (1, 2, 3, 6, 12)))
);
CREATE INDEX recurring_payments_user_idx ON recurring_payments (user_id);

CREATE TABLE sessions (
    token_hash BLOB NOT NULL,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    expires_at DATETIME NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    PRIMARY KEY (token_hash)
);
CREATE INDEX sessions_expires_at_idx ON sessions (expires_at);
CREATE INDEX sessions_user_id_idx ON sessions (user_id);

CREATE TABLE source_rules (
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    source TEXT NOT NULL,
    account_id INTEGER NOT NULL REFERENCES wallet_accounts (id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, source)
);

CREATE TABLE transactions (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind TEXT NOT NULL,
    amount INTEGER NOT NULL,
    account_id INTEGER NOT NULL REFERENCES wallet_accounts (id) ON DELETE CASCADE,
    to_account_id INTEGER REFERENCES wallet_accounts (id) ON DELETE CASCADE,
    category_id INTEGER REFERENCES categories (id) ON DELETE SET NULL,
    occurred_at DATETIME NOT NULL,
    payee TEXT DEFAULT '' NOT NULL,
    note TEXT DEFAULT '' NOT NULL,
    status TEXT DEFAULT 'confirmed' NOT NULL,
    source TEXT DEFAULT 'manual' NOT NULL,
    source_label TEXT DEFAULT '' NOT NULL,
    duplicate_of_id INTEGER REFERENCES transactions (id) ON DELETE SET NULL,
    import_key TEXT,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    client_id TEXT,
    import_batch_id INTEGER REFERENCES import_batches (id) ON DELETE SET NULL,
    CHECK ((amount >= 0)),
    CHECK (((kind = 'transfer') = (to_account_id IS NOT NULL))),
    CHECK ((kind IN ('expense', 'income', 'transfer'))),
    CHECK ((source IN ('manual', 'email', 'import', 'notification'))),
    CHECK ((status IN ('confirmed', 'review')))
);
CREATE UNIQUE INDEX transactions_client_id ON transactions (user_id, client_id) WHERE client_id IS NOT NULL;
CREATE INDEX transactions_import_batch_idx ON transactions (import_batch_id) WHERE import_batch_id IS NOT NULL;
CREATE UNIQUE INDEX transactions_import_key_idx ON transactions (user_id, import_key) WHERE import_key IS NOT NULL;
CREATE INDEX transactions_user_status_idx ON transactions (user_id, status);
CREATE INDEX transactions_user_time_idx ON transactions (user_id, occurred_at DESC);

-- One-off payments the user expects (internal/recurring, upcoming.go): a
-- card's bill on its due date, a transfer they plan, a bill that won't come
-- back. Each is paid by the record that turns up for it, found when asked
-- and kept in transaction_id, so a deleted record makes it due again.
CREATE TABLE upcoming_payments (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    kind TEXT NOT NULL,
    amount INTEGER NOT NULL,
    due_date TEXT NOT NULL,
    account_id INTEGER NOT NULL REFERENCES wallet_accounts (id) ON DELETE CASCADE,
    to_account_id INTEGER REFERENCES wallet_accounts (id) ON DELETE CASCADE,
    category_id INTEGER REFERENCES categories (id) ON DELETE SET NULL,
    note TEXT DEFAULT '' NOT NULL,
    transaction_id INTEGER REFERENCES transactions (id) ON DELETE SET NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    CHECK ((amount > 0)),
    CHECK ((kind IN ('transfer', 'expense', 'income')))
);
CREATE INDEX upcoming_payments_user_idx ON upcoming_payments (user_id, due_date);
CREATE UNIQUE INDEX upcoming_payments_transaction_idx ON upcoming_payments (transaction_id);

CREATE TABLE user_settings (
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    currency TEXT DEFAULT 'JPY' NOT NULL,
    auto_confirm BOOLEAN DEFAULT false NOT NULL,
    default_account_id INTEGER REFERENCES wallet_accounts (id) ON DELETE SET NULL,
    currency_chosen BOOLEAN DEFAULT false NOT NULL,
    PRIMARY KEY (user_id)
);

CREATE TABLE users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    email TEXT NOT NULL,
    password_hash TEXT NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    google_sub TEXT,
    email_verified_at DATETIME,
    demo_expires_at DATETIME,
    UNIQUE (email),
    UNIQUE (google_sub)
);
CREATE INDEX users_demo_expires_at_idx ON users (demo_expires_at) WHERE demo_expires_at IS NOT NULL;

CREATE TABLE wallet_accounts (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    kind TEXT NOT NULL,
    initial_balance INTEGER DEFAULT 0 NOT NULL,
    color TEXT DEFAULT '#2f5d50' NOT NULL,
    archived BOOLEAN DEFAULT false NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    "position" INTEGER,
    UNIQUE (user_id, name),
    CHECK ((kind IN ('cash', 'bank', 'credit_card', 'e_money', 'savings', 'other')))
);

CREATE TABLE widget_codes (
    code_hash BLOB NOT NULL,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    challenge BLOB NOT NULL,
    expires_at DATETIME NOT NULL,
    PRIMARY KEY (code_hash)
);
CREATE INDEX widget_codes_user_id_idx ON widget_codes (user_id);

CREATE TABLE widget_tokens (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    token_hash BLOB NOT NULL,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    device TEXT DEFAULT '' NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    last_used_at DATETIME,
    UNIQUE (token_hash)
);
CREATE INDEX widget_tokens_user_id_idx ON widget_tokens (user_id);

-- A record's tags, in the order they were given. A record has each tag at
-- most once, ignoring case (internal/wallet/tags.go).
CREATE TABLE transaction_tags (
    transaction_id INTEGER NOT NULL REFERENCES transactions (id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    tag TEXT NOT NULL,
    PRIMARY KEY (transaction_id, position)
);
