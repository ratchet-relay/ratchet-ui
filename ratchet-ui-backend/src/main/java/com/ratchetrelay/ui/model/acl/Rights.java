package com.ratchetrelay.ui.model.acl;

import com.ratchetrelay.ui.support.AclPatterns;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * A user's rights on a cluster, worked out from an {@code ACL_LIST} as the user (backend.md section
 * 7): own rules are those whose principal pattern matches the SPIFFE ID. {@code admin}: an own rule
 * with {@code admin} on {@code *}. {@code monitor}: {@code monitor} or {@code admin} on {@code *}.
 * Topic admin, publish and consume: the topic patterns of own rules with that action (topic admin
 * {@code ["*"]} for an admin; publish and consume are never implied by admin, as on the server).
 * Only table rules count, never the server's bootstrap {@code admin_principal}.
 */
public final class Rights {

    private static final String ADMIN = "admin";
    private static final String MONITOR = "monitor";
    private static final String PUBLISH = "publish";
    private static final String CONSUME = "consume";

    private final long clusterId;
    private final String principal;
    private final boolean rightsKnown;
    private final boolean admin;
    private final boolean monitor;
    private final List<String> topicAdmin;
    private final List<String> publish;
    private final List<String> consume;
    private final List<AclRuleEntry> rules;
    private final Long tableVersion;
    private final boolean bootstrapOnly;
    private final Instant checkedAt;

    private Rights(Builder b) {
        this.clusterId = b.clusterId;
        this.principal = Objects.requireNonNull(b.principal, "principal");
        this.rightsKnown = b.rightsKnown;
        this.admin = b.admin;
        this.monitor = b.monitor;
        this.topicAdmin = List.copyOf(b.topicAdmin);
        this.publish = List.copyOf(b.publish);
        this.consume = List.copyOf(b.consume);
        this.rules = List.copyOf(b.rules);
        this.tableVersion = b.tableVersion;
        this.bootstrapOnly = b.bootstrapOnly;
        this.checkedAt = Objects.requireNonNull(b.checkedAt, "checkedAt");
    }

    /**
     * Starts a builder.
     *
     * @param clusterId the cluster
     * @param principal the user's SPIFFE ID there
     * @param checkedAt when the list was read
     * @return a builder
     */
    public static Builder builder(long clusterId, String principal, Instant checkedAt) {
        return new Builder(clusterId, principal, checkedAt);
    }

    /**
     * Works out the rights from the ACL table the user read.
     *
     * @param clusterId the cluster
     * @param principal the user's SPIFFE ID
     * @param table what {@code ACL_LIST} showed the user
     * @param at when
     * @return the rights
     */
    public static Rights from(long clusterId, String principal, AclRuleSet table, Instant at) {
        return fromRules(clusterId, principal, table.version(), table.rules(), at);
    }

    /**
     * Works out the rights from the rules of an ACL table.
     *
     * @param clusterId the cluster
     * @param principal the user's SPIFFE ID
     * @param version the table's version
     * @param table the rules the user read
     * @param at when
     * @return the rights
     */
    public static Rights fromRules(
            long clusterId, String principal, long version, List<AclRuleEntry> table, Instant at) {
        SortedSet<String> topicAdmin = new TreeSet<>();
        SortedSet<String> publish = new TreeSet<>();
        SortedSet<String> consume = new TreeSet<>();
        List<AclRuleEntry> own = new ArrayList<>();
        boolean admin = false;
        boolean monitor = false;

        for (AclRuleEntry r : table) {
            if (!AclPatterns.matches(r.principal(), principal)) {
                continue;
            }

            own.add(r);
            boolean everyTopic = AclPatterns.matches(r.topic(), AclPatterns.ALL);

            if (r.has(ADMIN)) {
                topicAdmin.add(r.topic());

                if (everyTopic) {
                    admin = true;
                }
            }

            if (everyTopic && (r.has(MONITOR) || r.has(ADMIN))) {
                monitor = true;
            }

            if (r.has(PUBLISH)) {
                publish.add(r.topic());
            }

            if (r.has(CONSUME)) {
                consume.add(r.topic());
            }
        }

        boolean bootstrapOnly = !admin && seesOthersOutsideScope(table, principal, topicAdmin);
        Builder b =
                builder(clusterId, principal, at)
                        .rightsKnown(true)
                        .monitor(monitor)
                        .rules(own)
                        .tableVersion(version)
                        .bootstrapOnly(bootstrapOnly);

        // Admin on * covers every topic's admin actions. Publish and consume are separate actions
        // on the server (an admin-only rule gives neither), so they come from the rules.
        if (admin) {
            return b.admin(true)
                    .topicAdmin(List.of(AclPatterns.ALL))
                    .publish(new ArrayList<>(publish))
                    .consume(new ArrayList<>(consume))
                    .build();
        }

        return b.topicAdmin(new ArrayList<>(topicAdmin))
                .publish(new ArrayList<>(publish))
                .consume(new ArrayList<>(consume))
                .build();
    }

    /**
     * The rights of a user whose {@code ACL_LIST} was {@code DENIED} (a server older than the one
     * that lets every certificate read its own rules): unknown.
     *
     * @param clusterId the cluster
     * @param principal the user's SPIFFE ID
     * @param at when
     * @return rights unknown, everything false and empty
     */
    public static Rights unknown(long clusterId, String principal, Instant at) {
        return builder(clusterId, principal, at).rightsKnown(false).build();
    }

    /**
     * Only an admin on {@code *} reads rules of other principals outside its own topic-admin scope.
     * A list holding such rules, while no own rule gives admin on {@code *}, means the server's
     * bootstrap {@code admin_principal} let the call through.
     */
    private static boolean seesOthersOutsideScope(
            List<AclRuleEntry> table, String principal, SortedSet<String> topicAdmin) {
        for (AclRuleEntry r : table) {
            if (AclPatterns.matches(r.principal(), principal)) {
                continue;
            }

            boolean covered = false;

            for (String scope : topicAdmin) {
                if (AclPatterns.covers(scope, r.topic())) {
                    covered = true;
                    break;
                }
            }

            if (!covered) {
                return true;
            }
        }

        return false;
    }

    /**
     * What the rights allow on the cluster ({@code /me}'s {@code can}).
     *
     * @return the capabilities; all false with rights unknown
     */
    public Capabilities can() {
        if (!rightsKnown) {
            return Capabilities.builder().build();
        }

        AclScope acls;

        if (admin) {
            acls = AclScope.ALL;
        } else if (!topicAdmin.isEmpty()) {
            acls = AclScope.SCOPED;
        } else {
            acls = AclScope.OWN;
        }

        return Capabilities.builder()
                .monitorReads(monitor)
                .clusterWrites(admin)
                .acls(acls)
                .topicAdmin(topicAdmin)
                .publish(publish)
                .consume(consume)
                .build();
    }

    /**
     * What the rights allow on one topic, with the server's pattern match.
     *
     * @param topic the topic name
     * @return admin, publish and consume on it; all false with rights unknown
     */
    public TopicCan canOn(String topic) {
        return new TopicCan(
                anyMatches(topicAdmin, topic),
                anyMatches(publish, topic),
                anyMatches(consume, topic));
    }

    /**
     * Whether two readings give the same rights: the same principal, known or not, admin, monitor
     * and patterns (when read and the table version do not count).
     *
     * @param other the other reading
     * @return true when they allow the same
     */
    public boolean sameRightsAs(Rights other) {
        return other.principal.equals(principal)
                && other.rightsKnown == rightsKnown
                && other.admin == admin
                && other.monitor == monitor
                && other.topicAdmin.equals(topicAdmin)
                && other.publish.equals(publish)
                && other.consume.equals(consume);
    }

    /**
     * Whether these rights lost something an earlier reading of the same principal had: rights
     * known, admin or monitor gone, or a topic-admin, publish or consume pattern gone (a narrowed
     * pattern counts: the wider one is gone). Gains do not count.
     *
     * @param before the earlier reading
     * @return true when something was lost; false for readings of different principals
     */
    public boolean lostAgainst(Rights before) {
        if (!before.principal.equals(principal)) {
            return false;
        }

        return (before.rightsKnown && !rightsKnown)
                || (before.admin && !admin)
                || (before.monitor && !monitor)
                || !topicAdmin.containsAll(before.topicAdmin)
                || !publish.containsAll(before.publish)
                || !consume.containsAll(before.consume);
    }

    /**
     * The first row of an ACL change these rights do not cover, for the problem of a topic admin's
     * {@code DENIED} (the server's refusal of the batch names no row). A grant or revoke is covered
     * when a topic admin pattern covers its topic pattern ({@link AclPatterns#covers}). A principal
     * removal needs every rule of that principal in scope, and the rules outside the scope are not
     * visible here: so when every grant and revoke is covered, the first removal is named.
     *
     * @param edit the change
     * @return the row's index in {@link AclEdit#rows()}; empty for a full admin, or when no row can
     *     be named
     */
    public OptionalInt firstOutOfScope(AclEdit edit) {
        if (admin) {
            return OptionalInt.empty();
        }

        List<AclEdit.Row> rows = edit.rows();
        int removal = -1;

        for (int i = 0; i < rows.size(); i++) {
            AclEdit.Row row = rows.get(i);

            if (row.op() == AclEdit.Op.REMOVE_PRINCIPAL) {
                if (removal < 0) {
                    removal = i;
                }

                continue;
            }

            if (!anyCovers(topicAdmin, row.topic())) {
                return OptionalInt.of(i);
            }
        }

        return removal < 0 ? OptionalInt.empty() : OptionalInt.of(removal);
    }

    private static boolean anyCovers(List<String> scopes, String pattern) {
        for (String scope : scopes) {
            if (AclPatterns.covers(scope, pattern)) {
                return true;
            }
        }

        return false;
    }

    private static boolean anyMatches(List<String> patterns, String topic) {
        for (String p : patterns) {
            if (AclPatterns.matches(p, topic)) {
                return true;
            }
        }

        return false;
    }

    /**
     * The same rights for another cluster id (a cluster checked before it was saved).
     *
     * @param id the cluster's id
     * @return the copy
     */
    public Rights forCluster(long id) {
        return builder(id, principal, checkedAt)
                .rightsKnown(rightsKnown)
                .admin(admin)
                .monitor(monitor)
                .topicAdmin(topicAdmin)
                .publish(publish)
                .consume(consume)
                .rules(rules)
                .tableVersion(tableVersion)
                .bootstrapOnly(bootstrapOnly)
                .build();
    }

    /**
     * @return the cluster
     */
    public long clusterId() {
        return clusterId;
    }

    /**
     * @return the user's SPIFFE ID there
     */
    public String principal() {
        return principal;
    }

    /**
     * @return false when the server refused the list (an old server)
     */
    public boolean rightsKnown() {
        return rightsKnown;
    }

    /**
     * @return whether an own rule gives {@code admin} on {@code *}
     */
    public boolean admin() {
        return admin;
    }

    /**
     * @return whether an own rule gives {@code monitor} or {@code admin} on {@code *}
     */
    public boolean monitor() {
        return monitor;
    }

    /**
     * @return the topic patterns the user is admin on, sorted
     */
    public List<String> topicAdmin() {
        return topicAdmin;
    }

    /**
     * @return the topic patterns the user may publish to, sorted
     */
    public List<String> publish() {
        return publish;
    }

    /**
     * @return the topic patterns the user may consume, sorted
     */
    public List<String> consume() {
        return consume;
    }

    /**
     * @return the user's own rules, in table order
     */
    public List<AclRuleEntry> rules() {
        return rules;
    }

    /**
     * @return the ACL table's version, empty when the rights are unknown
     */
    public Optional<Long> tableVersion() {
        return Optional.ofNullable(tableVersion);
    }

    /**
     * @return true when the list shows the caller is admin only through the server's bootstrap
     *     {@code admin_principal} (which the UI does not count)
     */
    public boolean bootstrapOnly() {
        return bootstrapOnly;
    }

    /**
     * @return when the list was read
     */
    public Instant checkedAt() {
        return checkedAt;
    }

    @Override
    public String toString() {
        return "Rights{cluster "
                + clusterId
                + ", "
                + principal
                + (rightsKnown ? "" : ", unknown")
                + (admin ? ", admin" : "")
                + (monitor ? ", monitor" : "")
                + ", topic admin "
                + topicAdmin
                + ", publish "
                + publish
                + ", consume "
                + consume
                + "}";
    }

    /** Builds {@link Rights}. */
    public static final class Builder {

        private final long clusterId;
        private final String principal;
        private final Instant checkedAt;
        private boolean rightsKnown;
        private boolean admin;
        private boolean monitor;
        private List<String> topicAdmin = List.of();
        private List<String> publish = List.of();
        private List<String> consume = List.of();
        private List<AclRuleEntry> rules = List.of();
        private Long tableVersion;
        private boolean bootstrapOnly;

        private Builder(long clusterId, String principal, Instant checkedAt) {
            this.clusterId = clusterId;
            this.principal = principal;
            this.checkedAt = checkedAt;
        }

        /**
         * @param value whether the server answered the list
         * @return this builder
         */
        public Builder rightsKnown(boolean value) {
            this.rightsKnown = value;
            return this;
        }

        /**
         * @param value admin on {@code *}
         * @return this builder
         */
        public Builder admin(boolean value) {
            this.admin = value;
            return this;
        }

        /**
         * @param value monitor on {@code *}
         * @return this builder
         */
        public Builder monitor(boolean value) {
            this.monitor = value;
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
         * @param value own rules
         * @return this builder
         */
        public Builder rules(List<AclRuleEntry> value) {
            this.rules = value;
            return this;
        }

        /**
         * @param value the table version
         * @return this builder
         */
        public Builder tableVersion(Long value) {
            this.tableVersion = value;
            return this;
        }

        /**
         * @param value admin through the bootstrap principal only
         * @return this builder
         */
        public Builder bootstrapOnly(boolean value) {
            this.bootstrapOnly = value;
            return this;
        }

        /**
         * @return the rights
         */
        public Rights build() {
            return new Rights(this);
        }
    }
}
