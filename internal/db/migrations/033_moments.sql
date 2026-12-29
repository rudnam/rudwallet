-- What the app has already asked about (internal/moments): the pay last
-- shared out between the user's goals (a transaction's id), and the last
-- month looked back on, as YYYY-MM.
ALTER TABLE user_settings ADD COLUMN payday_shared INTEGER;
ALTER TABLE user_settings ADD COLUMN month_closed TEXT;
