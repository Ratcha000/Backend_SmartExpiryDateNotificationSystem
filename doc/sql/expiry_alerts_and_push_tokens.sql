-- Expiry alerts + push notifications. Run on Supabase/PostgreSQL BEFORE deploying this version:
-- the prod profile uses ddl-auto=validate and will not start without these changes.

-- once-per-day key for the daily expiry digest (null for other notifications)
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS dedup_key VARCHAR(120);
CREATE INDEX IF NOT EXISTS idx_notifications_user_dedup ON notifications (user_id, dedup_key);

-- notifications.type is stored as text; widen it if it was created shorter than the new values
ALTER TABLE notifications ALTER COLUMN type TYPE VARCHAR(40);

-- If notifications.type was created with a CHECK constraint listing the enum values
-- (Hibernate 6+ does this for EnumType.STRING), drop it so the new types can be saved:
ALTER TABLE notifications DROP CONSTRAINT IF EXISTS notifications_type_check;

CREATE TABLE IF NOT EXISTS push_tokens (
    id          VARCHAR(36)              NOT NULL PRIMARY KEY,
    user_id     VARCHAR(36)              NOT NULL,
    token       VARCHAR(255)             NOT NULL UNIQUE,  -- Expo push token, e.g. ExponentPushToken[...]
    platform    VARCHAR(20),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_push_tokens_user_id ON push_tokens (user_id);
