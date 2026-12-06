-- The UI's schema. Times are milliseconds since the epoch. ${id_column} is a numbered key (see
-- DatabaseImpl's placeholders). Runs on SQLite and PostgreSQL alike.

-- Where this install stands: one row, id 1.
CREATE TABLE install (
    id            INTEGER      NOT NULL PRIMARY KEY CHECK (id = 1),
    state         VARCHAR(16)  NOT NULL,
    step_done     VARCHAR(32)  NOT NULL,
    created_at    BIGINT       NOT NULL,
    master_key_id VARCHAR(16),
    key_check     VARCHAR(255)
);

-- UI settings changed by admins (registration mode, retention and the like), as text.
CREATE TABLE setting (
    name          VARCHAR(100) NOT NULL PRIMARY KEY,
    setting_value TEXT         NOT NULL
);

-- The login methods stored by the wizard or an admin. Methods set by properties are not stored.
-- client_secret: sealed with the master key (base64), context auth_provider.client_secret:<slug>.
CREATE TABLE auth_provider (
    slug           VARCHAR(40)  NOT NULL PRIMARY KEY,
    kind           VARCHAR(16)  NOT NULL,
    display_name   VARCHAR(100) NOT NULL,
    client_id      VARCHAR(255),
    client_secret  TEXT,
    issuer         VARCHAR(500),
    verifies_email BOOLEAN      NOT NULL,
    enabled        BOOLEAN      NOT NULL,
    created_at     BIGINT       NOT NULL,
    updated_at     BIGINT       NOT NULL
);

-- What was done in the UI, by whom, with what outcome. Never a secret. No foreign key to the users or
-- the clusters: an event outlives them. cluster_id and principal: on events that touch a cluster, the
-- cluster and the SPIFFE ID used.
CREATE TABLE audit_event (
    id             ${id_column},
    occurred_at    BIGINT        NOT NULL,
    user_id        BIGINT,
    client_address VARCHAR(64),
    action         VARCHAR(64)   NOT NULL,
    target         VARCHAR(255),
    outcome        VARCHAR(16)   NOT NULL,
    error          VARCHAR(1000),
    details        TEXT,
    cluster_id     BIGINT,
    principal      VARCHAR(2048)
);
CREATE INDEX audit_event_occurred_at ON audit_event (occurred_at);
CREATE INDEX audit_event_user ON audit_event (user_id, id);
CREATE INDEX audit_event_action ON audit_event (action, id);
CREATE INDEX audit_event_cluster ON audit_event (cluster_id, id);

-- A user of the UI. email: lower case, held by one user at most, verified or not; email_verified:
-- whether a provider vouched for it (only verified addresses link accounts and pass the allowed
-- domains). state: pending, active or disabled. session_version: raised to end every session of the
-- user (a password reset; an own password change, which keeps the session that made it).
-- passkey_handle: the WebAuthn user handle, 32 random bytes, base64url, made at the first passkey;
-- never the id or e-mail.
CREATE TABLE app_user (
    id              ${id_column},
    display_name    VARCHAR(200) NOT NULL,
    email           VARCHAR(320),
    email_verified  BOOLEAN      NOT NULL,
    state           VARCHAR(16)  NOT NULL,
    created_at      BIGINT       NOT NULL,
    approved_by     BIGINT,
    approved_at     BIGINT,
    last_sign_in_at BIGINT,
    session_version INTEGER      NOT NULL DEFAULT 0,
    passkey_handle  VARCHAR(64)
);
CREATE UNIQUE INDEX app_user_email ON app_user (email);
CREATE INDEX app_user_state ON app_user (state, id);
CREATE UNIQUE INDEX app_user_passkey_handle ON app_user (passkey_handle);

-- A sign-in through OIDC or GitHub that leads to a user. provider + subject is the identity: an OIDC
-- issuer and its sub claim, or GitHub's API address and its numeric user id. method: the login
-- method's slug, as signed in through (kept when the method is deleted).
CREATE TABLE user_login (
    id           ${id_column},
    user_id      BIGINT       NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    method       VARCHAR(40)  NOT NULL,
    provider     VARCHAR(500) NOT NULL,
    subject      VARCHAR(255) NOT NULL,
    created_at   BIGINT       NOT NULL,
    last_used_at BIGINT,
    CONSTRAINT user_login_identity UNIQUE (provider, subject)
);
CREATE INDEX user_login_user ON user_login (user_id);

-- A local account: user name (lower case, unique) and password hash ({bcrypt}..., never the password).
CREATE TABLE local_credential (
    user_id       BIGINT       NOT NULL PRIMARY KEY REFERENCES app_user (id) ON DELETE CASCADE,
    user_name     VARCHAR(64)  NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    must_change   BOOLEAN      NOT NULL,
    updated_at    BIGINT       NOT NULL,
    CONSTRAINT local_credential_user_name UNIQUE (user_name)
);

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

-- A passkey (the unlock: a passkey with the PRF extension or a passphrase wraps the user's data key;
-- the data key encrypts the user's private keys). credential_id, public_key (COSE),
-- attestation_object and client_data: base64url, as the authenticator sent them. state: pending
-- (created, the PRF ceremony not done: neither signs in nor unlocks) or ready. wrapped_key: the data
-- key under HKDF(PRF output with the install's salt, setting passkey.prf-salt), then sealed with the
-- master key (base64, context passkey.wrapped_key:<id>); NULL for a passkey without PRF, which only
-- signs in.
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

-- A cluster. mode: uploaded (users upload certificate and key) or issued (the UI issues session
-- certificates; a later version). server_ca: PEM, one or more CA certificates. server_identity: the
-- SPIFFE pattern a node must present. created_by: the user who added it (NULL once that user is gone).
CREATE TABLE cluster (
    id              ${id_column},
    name            VARCHAR(100)  NOT NULL,
    mode            VARCHAR(16)   NOT NULL,
    server_ca       TEXT          NOT NULL,
    server_identity VARCHAR(2048) NOT NULL,
    created_by      BIGINT        REFERENCES app_user (id) ON DELETE SET NULL,
    created_at      BIGINT        NOT NULL,
    updated_at      BIGINT        NOT NULL
);
CREATE UNIQUE INDEX cluster_name ON cluster (LOWER(name));

-- The nodes to dial, in order (host:port).
CREATE TABLE cluster_node (
    cluster_id BIGINT       NOT NULL REFERENCES cluster (id) ON DELETE CASCADE,
    position   INTEGER      NOT NULL,
    address    VARCHAR(300) NOT NULL,
    PRIMARY KEY (cluster_id, position)
);

-- Addresses the nodes advertise, mapped to the ones the UI dials (exact host:port).
CREATE TABLE cluster_address_map (
    cluster_id   BIGINT       NOT NULL REFERENCES cluster (id) ON DELETE CASCADE,
    from_address VARCHAR(300) NOT NULL,
    to_address   VARCHAR(300) NOT NULL,
    PRIMARY KEY (cluster_id, from_address)
);

-- A user's certificate for a cluster, one at most. certificate: PEM chain, leaf first. fingerprint:
-- SHA-256 of the leaf (hex). private_key: PKCS#8 encrypted under the user's data key, then sealed with the
-- master key (context user_cert.private_key:<user_id>:<cluster_id>); NULL where the UI holds no key.
-- admin_all and rights_checked_at: the last proof of admin on * (an ACL_LIST as the user).
CREATE TABLE user_cert (
    user_id           BIGINT        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    cluster_id        BIGINT        NOT NULL REFERENCES cluster (id) ON DELETE CASCADE,
    spiffe_id         VARCHAR(2048) NOT NULL,
    certificate       TEXT          NOT NULL,
    fingerprint       VARCHAR(64)   NOT NULL,
    key_algorithm     VARCHAR(32)   NOT NULL,
    not_before        BIGINT        NOT NULL,
    not_after         BIGINT        NOT NULL,
    private_key       TEXT,
    admin_all         BOOLEAN       NOT NULL,
    rights_checked_at BIGINT,
    created_at        BIGINT        NOT NULL,
    updated_at        BIGINT        NOT NULL,
    PRIMARY KEY (user_id, cluster_id)
);
CREATE INDEX user_cert_cluster ON user_cert (cluster_id);
