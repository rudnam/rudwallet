-- Run by rudnam-pg2sqlite (rudnam-infra) after it has copied the tables
-- RudWallet's PostgreSQL and SQLite databases share. pg.transactions is the
-- copied PostgreSQL table, whose tags column (a JSON array here) became
-- transaction_tags.
INSERT INTO transaction_tags (transaction_id, position, tag)
SELECT t.id, j.key, j.value
FROM pg.transactions t, json_each(t.tags) j;
