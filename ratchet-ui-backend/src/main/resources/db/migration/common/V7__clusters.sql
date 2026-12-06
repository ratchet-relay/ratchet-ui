-- U3b: clusters and the users' certificates for them. Times are milliseconds since the epoch.
-- ${id_column} is a numbered key (see PooledDatabase).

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
CREATE INDEX user_cert_not_after ON user_cert (not_after);

-- The cluster and the principal used, on events that touch a cluster. No foreign key: the events outlive
-- the cluster.
ALTER TABLE audit_event ADD COLUMN cluster_id BIGINT;
ALTER TABLE audit_event ADD COLUMN principal VARCHAR(2048);
CREATE INDEX audit_event_cluster ON audit_event (cluster_id, id);
