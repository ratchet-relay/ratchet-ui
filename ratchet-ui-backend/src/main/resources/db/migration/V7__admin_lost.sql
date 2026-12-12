-- Issue 74: the rights read that took away a user's UI admin, kept for the adminLost banner. One row
-- per user, written when a read found the user's last valid proof of admin on * gone; deleted when
-- the user is a UI admin again or dismisses the banner. principal: the SPIFFE ID the read was made
-- as; checked_at: when; rights_known: false when the cluster refused the rules list; bootstrap_only:
-- admin there only through the server's admin_principal, which the UI does not count.
CREATE TABLE admin_lost (
    user_id        BIGINT        PRIMARY KEY REFERENCES app_user (id) ON DELETE CASCADE,
    cluster_id     BIGINT        NOT NULL REFERENCES cluster (id) ON DELETE CASCADE,
    principal      VARCHAR(2048) NOT NULL,
    checked_at     BIGINT        NOT NULL,
    rights_known   BOOLEAN       NOT NULL,
    bootstrap_only BOOLEAN       NOT NULL
);
