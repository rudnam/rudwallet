-- Payment notifications from any app the user picks on their phone.
--
-- app_name is the app's name as the phone shows it ("GCash", "Messages"):
-- the server has no name of its own for those apps. template_id is the
-- layout the user taught RudWallet that read it, if one did. The previous
-- release reads neither, and its inserts get the defaults.
ALTER TABLE payment_notifications ADD COLUMN app_name TEXT NOT NULL DEFAULT '';

-- A notification layout of one app that the user taught RudWallet, by
-- tapping the amount (and the shop) in one of its notifications. Kept is
-- the text just around each: enough to find them in the app's next
-- notifications, and not the rest of what that one said.
CREATE TABLE notification_templates (
    id            BIGSERIAL PRIMARY KEY,
    user_id       BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    package       TEXT NOT NULL,
    app_name      TEXT NOT NULL DEFAULT '',
    amount_before TEXT NOT NULL,
    amount_after  TEXT NOT NULL,
    -- The amount came first, nothing before it: it must in the next ones too.
    amount_first  BOOLEAN NOT NULL DEFAULT FALSE,
    -- No shop when the user skipped it.
    shop_before   TEXT,
    shop_after    TEXT,
    -- The title, when the amount and the shop aren't in it (in a messaging
    -- app, who texted): the next ones must have it too.
    title         TEXT,
    money_in      BOOLEAN NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX notification_templates_user ON notification_templates (user_id, package);

ALTER TABLE payment_notifications ADD COLUMN template_id BIGINT REFERENCES notification_templates (id) ON DELETE SET NULL;
