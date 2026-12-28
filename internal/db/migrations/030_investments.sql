-- Investment accounts (internal/wallet/investments.go).
--
-- An investment account is a wallet_accounts row with invests set. The API
-- calls its kind "investment"; the kind column keeps 'other', because
-- SQLite can't widen that column's CHECK without rebuilding the table every
-- record refers to, and because the release before this one, running beside
-- it during a deploy, then shows it as an ordinary account.
ALTER TABLE wallet_accounts ADD COLUMN invests BOOLEAN DEFAULT false NOT NULL;

-- What an investment account holds. A fund with a code (the Investment
-- Trusts Association's) is worth its units at the fund's price; one without
-- is worth what the user last said (fund_values), plus what was bought since.
-- opening_units and opening_cost are what was held before the records begin.
CREATE TABLE funds (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    account_id INTEGER NOT NULL REFERENCES wallet_accounts (id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    code TEXT DEFAULT '' NOT NULL,
    opening_units INTEGER DEFAULT 0 NOT NULL,
    opening_cost INTEGER DEFAULT 0 NOT NULL,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    UNIQUE (account_id, name),
    CHECK ((opening_units >= 0)),
    CHECK ((opening_cost >= 0))
);
CREATE INDEX funds_user_id_idx ON funds (user_id);
CREATE INDEX funds_code_idx ON funds (code) WHERE code <> '';

-- What the user said a fund without a code was worth, by when they said it.
CREATE TABLE fund_values (
    fund_id INTEGER NOT NULL REFERENCES funds (id) ON DELETE CASCADE,
    at DATETIME NOT NULL,
    value INTEGER NOT NULL,
    PRIMARY KEY (fund_id, at),
    CHECK ((value >= 0))
);

-- A transfer into an investment account that names a fund bought it, and one
-- out of it sold it. units is null until the user or their broker's report
-- says how many: then it is worked out from the price (investments.go).
ALTER TABLE transactions ADD COLUMN fund_id INTEGER REFERENCES funds (id) ON DELETE SET NULL;
ALTER TABLE transactions ADD COLUMN units INTEGER;
CREATE INDEX transactions_fund_idx ON transactions (fund_id) WHERE fund_id IS NOT NULL;
ALTER TABLE deleted_transactions ADD COLUMN fund_id INTEGER;
ALTER TABLE deleted_transactions ADD COLUMN units INTEGER;

-- A recurring payment into another account of the user's own (a monthly buy)
-- is a transfer: not spending. Its kind column stays 'bill', as above.
ALTER TABLE recurring_payments ADD COLUMN to_account_id INTEGER REFERENCES wallet_accounts (id) ON DELETE SET NULL;

-- Public price data, the same for everyone (internal/prices): every fund
-- whose price can be looked up, and the prices of the ones people hold. A
-- null price is a day the fund has none, such as a holiday.
CREATE TABLE market_funds (
    code TEXT NOT NULL,
    name TEXT NOT NULL,
    price INTEGER NOT NULL,
    day TEXT NOT NULL,
    PRIMARY KEY (code)
);
CREATE TABLE market_prices (
    code TEXT NOT NULL,
    day TEXT NOT NULL,
    price INTEGER,
    PRIMARY KEY (code, day)
);
