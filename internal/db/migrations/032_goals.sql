-- What the user is saving up for (internal/goals).
--
-- follows says how much is there already: 'worth' is everything they have,
-- 'account' the balance of account_id, and 'set_aside' what they put aside
-- for it (goal_deposits), which stays in whichever accounts it's in.
CREATE TABLE goals (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    icon TEXT DEFAULT '' NOT NULL,
    amount INTEGER NOT NULL,
    follows TEXT NOT NULL,
    account_id INTEGER REFERENCES wallet_accounts (id) ON DELETE SET NULL,
    -- What goes towards it each month, and the day of the month it's put
    -- aside by itself (null: the user adds it). next_add is when that is
    -- next, as YYYY-MM-DD.
    monthly INTEGER DEFAULT 0 NOT NULL,
    add_day INTEGER,
    next_add TEXT,
    -- The money is spent once it's all there, as for a car.
    spends BOOLEAN DEFAULT false NOT NULL,
    done_at DATETIME,
    created_at DATETIME DEFAULT (strftime('%Y-%m-%d %H:%M:%f+00:00', 'now')) NOT NULL,
    CHECK ((amount > 0)),
    CHECK ((monthly >= 0)),
    CHECK ((follows IN ('worth', 'account', 'set_aside')))
);
CREATE INDEX goals_user_id_idx ON goals (user_id);
CREATE INDEX goals_next_add_idx ON goals (next_add) WHERE next_add IS NOT NULL;

-- Money put aside for a goal, or below zero, taken back out.
CREATE TABLE goal_deposits (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    goal_id INTEGER NOT NULL REFERENCES goals (id) ON DELETE CASCADE,
    amount INTEGER NOT NULL,
    at DATETIME NOT NULL,
    CHECK ((amount <> 0))
);
CREATE INDEX goal_deposits_goal_id_idx ON goal_deposits (goal_id);

-- What the years ahead are worked out from: what's saved each month in all
-- (null: what the last months kept), growth a year in hundredths of a
-- percent, and the year the user was born, to give their age.
ALTER TABLE user_settings ADD COLUMN plan_monthly INTEGER;
ALTER TABLE user_settings ADD COLUMN plan_growth INTEGER DEFAULT 300 NOT NULL;
ALTER TABLE user_settings ADD COLUMN birth_year INTEGER;
