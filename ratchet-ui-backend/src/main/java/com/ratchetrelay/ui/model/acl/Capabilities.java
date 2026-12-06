package com.ratchetrelay.ui.model.acl;

import java.util.List;
import java.util.Objects;

/**
 * What a user's own rules allow on a cluster ({@code /me}'s {@code can}), mirroring the server's
 * checks (u4.md section 3): reading nodes, health, groups and settings needs {@code monitor} or
 * {@code admin} on {@code *}; changing settings, membership, leader transfer and prepared
 * transactions need {@code admin} on {@code *}; topic actions go by the patterns. For the browser
 * to hide what is not allowed; the server still decides every call. With rights unknown everything
 * is false and {@code acls} is {@link AclScope#OWN}.
 */
public final class Capabilities {

    private final boolean nodes;
    private final boolean health;
    private final boolean groups;
    private final boolean settings;
    private final boolean changeSettings;
    private final boolean membership;
    private final boolean transferLeader;
    private final boolean transactions;
    private final AclScope acls;
    private final List<String> topicAdmin;
    private final List<String> publish;
    private final List<String> consume;

    private Capabilities(Builder b) {
        this.nodes = b.nodes;
        this.health = b.health;
        this.groups = b.groups;
        this.settings = b.settings;
        this.changeSettings = b.changeSettings;
        this.membership = b.membership;
        this.transferLeader = b.transferLeader;
        this.transactions = b.transactions;
        this.acls = Objects.requireNonNull(b.acls, "acls");
        this.topicAdmin = List.copyOf(b.topicAdmin);
        this.publish = List.copyOf(b.publish);
        this.consume = List.copyOf(b.consume);
    }

    /**
     * @return a builder: everything false and empty, {@code acls} {@link AclScope#OWN}
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return may list nodes
     */
    public boolean nodes() {
        return nodes;
    }

    /**
     * @return may read health
     */
    public boolean health() {
        return health;
    }

    /**
     * @return may list data groups
     */
    public boolean groups() {
        return groups;
    }

    /**
     * @return may read the cluster settings
     */
    public boolean settings() {
        return settings;
    }

    /**
     * @return may change the cluster settings
     */
    public boolean changeSettings() {
        return changeSettings;
    }

    /**
     * @return may add, promote and remove nodes
     */
    public boolean membership() {
        return membership;
    }

    /**
     * @return may move a group's leader
     */
    public boolean transferLeader() {
        return transferLeader;
    }

    /**
     * @return may commit and roll back prepared transactions
     */
    public boolean transactions() {
        return transactions;
    }

    /**
     * @return which ACL rules the user sees and may change
     */
    public AclScope acls() {
        return acls;
    }

    /**
     * @return the topic patterns the user is admin on
     */
    public List<String> topicAdmin() {
        return topicAdmin;
    }

    /**
     * @return the topic patterns the user may publish to
     */
    public List<String> publish() {
        return publish;
    }

    /**
     * @return the topic patterns the user may consume
     */
    public List<String> consume() {
        return consume;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Capabilities c
                && c.nodes == nodes
                && c.health == health
                && c.groups == groups
                && c.settings == settings
                && c.changeSettings == changeSettings
                && c.membership == membership
                && c.transferLeader == transferLeader
                && c.transactions == transactions
                && c.acls == acls
                && c.topicAdmin.equals(topicAdmin)
                && c.publish.equals(publish)
                && c.consume.equals(consume);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                nodes,
                health,
                groups,
                settings,
                changeSettings,
                membership,
                transferLeader,
                transactions,
                acls,
                topicAdmin,
                publish,
                consume);
    }

    @Override
    public String toString() {
        return "Capabilities{monitor "
                + nodes
                + ", admin "
                + membership
                + ", acls "
                + acls.id()
                + ", topic admin "
                + topicAdmin
                + ", publish "
                + publish
                + ", consume "
                + consume
                + "}";
    }

    /** Builds {@link Capabilities}. */
    public static final class Builder {

        private boolean nodes;
        private boolean health;
        private boolean groups;
        private boolean settings;
        private boolean changeSettings;
        private boolean membership;
        private boolean transferLeader;
        private boolean transactions;
        private AclScope acls = AclScope.OWN;
        private List<String> topicAdmin = List.of();
        private List<String> publish = List.of();
        private List<String> consume = List.of();

        private Builder() {}

        /**
         * Sets {@code nodes}, {@code health}, {@code groups} and {@code settings}: the reads that
         * need {@code monitor} or {@code admin} on {@code *}.
         *
         * @param value whether they are allowed
         * @return this builder
         */
        public Builder monitorReads(boolean value) {
            this.nodes = value;
            this.health = value;
            this.groups = value;
            this.settings = value;
            return this;
        }

        /**
         * Sets {@code changeSettings}, {@code membership}, {@code transferLeader} and {@code
         * transactions}: the writes that need {@code admin} on {@code *}.
         *
         * @param value whether they are allowed
         * @return this builder
         */
        public Builder clusterWrites(boolean value) {
            this.changeSettings = value;
            this.membership = value;
            this.transferLeader = value;
            this.transactions = value;
            return this;
        }

        /**
         * @param value which ACL rules the user sees and may change
         * @return this builder
         */
        public Builder acls(AclScope value) {
            this.acls = value;
            return this;
        }

        /**
         * @param value topic-admin patterns
         * @return this builder
         */
        public Builder topicAdmin(List<String> value) {
            this.topicAdmin = value;
            return this;
        }

        /**
         * @param value publish patterns
         * @return this builder
         */
        public Builder publish(List<String> value) {
            this.publish = value;
            return this;
        }

        /**
         * @param value consume patterns
         * @return this builder
         */
        public Builder consume(List<String> value) {
            this.consume = value;
            return this;
        }

        /**
         * @return the capabilities
         */
        public Capabilities build() {
            return new Capabilities(this);
        }
    }
}
