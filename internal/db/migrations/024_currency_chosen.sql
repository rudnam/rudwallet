-- Whether the user has chosen their wallet's currency (Settings › Currency,
-- or the app's welcome step), rather than kept the one the server guessed
-- from their language when it set the wallet up. Wallets that exist already
-- count as chosen; new ones don't, so the app asks. The previous release
-- doesn't read it, and its inserts get the default.
ALTER TABLE user_settings ADD COLUMN currency_chosen BOOLEAN NOT NULL DEFAULT true;
ALTER TABLE user_settings ALTER COLUMN currency_chosen SET DEFAULT false;
