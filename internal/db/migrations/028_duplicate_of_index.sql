-- Deleting a record clears duplicate_of_id on the records that point at it:
-- without an index, each delete read every record there is.
--
-- 028, not 002: a database copied from PostgreSQL may have its versions, up
-- to 27, in schema_migrations, and would skip a lower number.
CREATE INDEX transactions_duplicate_of_idx ON transactions (duplicate_of_id) WHERE duplicate_of_id IS NOT NULL;
