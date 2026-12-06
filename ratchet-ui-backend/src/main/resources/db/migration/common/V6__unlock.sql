-- U3a: the B unlock. A passkey (WebAuthn with the PRF extension) or a passphrase wraps the user's data
-- key; the data key encrypts the user's private keys (U3b). Nothing here opens without the user's passkey
-- or passphrase. Times are milliseconds since the epoch. ${id_column} is a numbered key (see PooledDatabase).

-- The WebAuthn user handle: 32 random bytes, base64url; made at the first passkey. Never the id or e-mail.
ALTER TABLE app_user ADD COLUMN passkey_handle VARCHAR(64);
CREATE UNIQUE INDEX app_user_passkey_handle ON app_user (passkey_handle);

-- A passkey. credential_id, public_key (COSE), attestation_object and client_data: base64url, as the
-- authenticator sent them. state: pending (created, the PRF ceremony not done: neither signs in nor
-- unlocks) or ready. wrapped_key: the data key under HKDF(PRF output with the install's salt, setting
-- passkey.prf-salt), then sealed with the master key (base64, context passkey.wrapped_key:<id>); NULL for a
-- passkey without PRF, which only signs in.
CREATE TABLE passkey (
    id                 ${id_column},
    user_id            BIGINT        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    credential_id      VARCHAR(1400) NOT NULL,
    public_key         TEXT          NOT NULL,
    sign_count         BIGINT        NOT NULL,
    uv_initialized     BOOLEAN       NOT NULL,
    backup_eligible    BOOLEAN       NOT NULL,
    backup_state       BOOLEAN       NOT NULL,
    transports         VARCHAR(200),
    attestation_object TEXT,
    client_data        TEXT,
    label              VARCHAR(100)  NOT NULL,
    state              VARCHAR(16)   NOT NULL,
    wrapped_key        TEXT,
    created_at         BIGINT        NOT NULL,
    last_used_at       BIGINT,
    CONSTRAINT passkey_credential UNIQUE (credential_id)
);
CREATE INDEX passkey_user ON passkey (user_id);

-- The passphrase, at most one per user: never the passphrase, only the KDF, its salt (base64url) and
-- parameters, and the wrapped data key (sealed, base64, context unlock_passphrase.wrapped_key:<user_id>).
CREATE TABLE unlock_passphrase (
    user_id     BIGINT       NOT NULL PRIMARY KEY REFERENCES app_user (id) ON DELETE CASCADE,
    kdf         VARCHAR(16)  NOT NULL,
    kdf_params  VARCHAR(100) NOT NULL,
    salt        VARCHAR(64)  NOT NULL,
    wrapped_key TEXT         NOT NULL,
    created_at  BIGINT       NOT NULL,
    updated_at  BIGINT       NOT NULL
);
