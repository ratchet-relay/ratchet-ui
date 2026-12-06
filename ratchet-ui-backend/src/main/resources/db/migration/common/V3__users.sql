-- U2b: users and how they sign in. Times are milliseconds since the epoch. ${id_column} is a numbered
-- key (see PooledDatabase).

-- A user of the UI. email: lower case; email_verified: whether a provider vouched for it (only verified
-- addresses link accounts and pass the allowed domains). state: pending, active or disabled.
CREATE TABLE app_user (
    id              ${id_column},
    display_name    VARCHAR(200) NOT NULL,
    email           VARCHAR(320),
    email_verified  BOOLEAN      NOT NULL,
    state           VARCHAR(16)  NOT NULL,
    created_at      BIGINT       NOT NULL,
    approved_by     BIGINT,
    approved_at     BIGINT,
    last_sign_in_at BIGINT
);
-- At most one user holds a given verified e-mail. A partial index: SQLite and PostgreSQL both have them.
CREATE UNIQUE INDEX app_user_verified_email ON app_user (email) WHERE email_verified;
CREATE INDEX app_user_state ON app_user (state, id);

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
