-- U2. Times are milliseconds since the epoch. ${id_column} is a numbered key (see PooledDatabase).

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

-- What was done in the UI, by whom, with what outcome. Never a secret. No foreign key to the users:
-- an event outlives its user.
CREATE TABLE audit_event (
    id             ${id_column},
    occurred_at    BIGINT        NOT NULL,
    user_id        BIGINT,
    client_address VARCHAR(64),
    action         VARCHAR(64)   NOT NULL,
    target         VARCHAR(255),
    outcome        VARCHAR(16)   NOT NULL,
    error          VARCHAR(1000),
    details        TEXT
);
CREATE INDEX audit_event_occurred_at ON audit_event (occurred_at);
CREATE INDEX audit_event_user ON audit_event (user_id, id);
CREATE INDEX audit_event_action ON audit_event (action, id);
