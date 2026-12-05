-- Where this install stands: one row, id 1. Times are milliseconds since the epoch.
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
