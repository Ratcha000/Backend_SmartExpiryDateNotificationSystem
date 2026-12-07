-- Refresh token store (auth). Run on Supabase/PostgreSQL BEFORE deploying the version
-- that adds RefreshToken: the prod profile uses ddl-auto=validate and will not start without it.
CREATE TABLE IF NOT EXISTS refresh_tokens (
    id          VARCHAR(36)              NOT NULL PRIMARY KEY,
    user_id     VARCHAR(36)              NOT NULL,
    token_hash  VARCHAR(64)              NOT NULL UNIQUE,  -- SHA-256 hex of the refresh token; the raw token is never stored
    expires_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    revoked_at  TIMESTAMP WITH TIME ZONE,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user_id ON refresh_tokens (user_id);
