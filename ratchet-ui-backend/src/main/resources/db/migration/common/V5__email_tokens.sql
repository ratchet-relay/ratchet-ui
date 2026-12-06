-- U2d: links sent by mail, and a version that ends a user's sessions. Times are milliseconds since the
-- epoch. ${id_column} is a numbered key (see PooledDatabase).

-- A link sent by mail. Only the SHA-256 of its token is stored (hex), never the token. purpose: confirm
-- (email is the address to set on the account) or reset (email is the confirmed address it went to).
-- Single use: a used token is deleted. Expired rows go in the daily clean-up.
CREATE TABLE email_token (
    id          ${id_column},
    user_id     BIGINT       NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    purpose     VARCHAR(16)  NOT NULL,
    token_hash  VARCHAR(64)  NOT NULL,
    email       VARCHAR(320) NOT NULL,
    created_at  BIGINT       NOT NULL,
    expires_at  BIGINT       NOT NULL,
    CONSTRAINT email_token_hash UNIQUE (token_hash)
);
CREATE INDEX email_token_user ON email_token (user_id, purpose);
CREATE INDEX email_token_expires ON email_token (expires_at);

-- Raised to end every session of a user (a password reset; an own password change, which keeps the
-- session that made it). Each session keeps the version it signed in under.
ALTER TABLE app_user ADD COLUMN session_version INTEGER NOT NULL DEFAULT 0;
