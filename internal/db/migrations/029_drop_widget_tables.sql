-- Widgets have signed in with the app's own session since before SQLite;
-- nothing has read or written these since.
DROP TABLE widget_codes;
DROP TABLE widget_tokens;
