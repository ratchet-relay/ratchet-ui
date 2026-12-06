package com.ratchetrelay.ui.model.acl;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * A change to a cluster's ACL table, sent as one batch (all or nothing): the version the user read,
 * then grants, revokes and principals to remove, in that order. Actions are in lower case ({@code
 * publish}, {@code consume}, {@code admin}, {@code monitor}).
 */
public final class AclEdit {

    /** The most rows one change may hold (the SDK's limit). */
    public static final int MAX_ROWS = 64;

    /** What a row does. */
    public enum Op {
        /** Adds actions to a rule. */
        GRANT,
        /** Takes actions from a rule. */
        REVOKE,
        /** Removes every rule of a principal pattern. */
        REMOVE_PRINCIPAL;

        /**
         * @return the form in audit details, lower case with dashes
         */
        public String id() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    /** One row of the change. */
    public static final class Row {

        private final Op op;
        private final String principal;
        private final String topic;
        private final List<String> actions;

        /**
         * @param op what it does
         * @param principal the principal pattern
         * @param topic the topic pattern; null for {@link Op#REMOVE_PRINCIPAL}
         * @param actions the actions; empty for {@link Op#REMOVE_PRINCIPAL}
         */
        public Row(Op op, String principal, String topic, List<String> actions) {
            this.op = Objects.requireNonNull(op, "op");
            this.principal = Objects.requireNonNull(principal, "principal");
            this.topic = topic;
            this.actions = List.copyOf(actions);
        }

        /**
         * @return what it does
         */
        public Op op() {
            return op;
        }

        /**
         * @return the principal pattern
         */
        public String principal() {
            return principal;
        }

        /**
         * @return the topic pattern; null for {@link Op#REMOVE_PRINCIPAL}
         */
        public String topic() {
            return topic;
        }

        /**
         * @return the actions, lower case; empty for {@link Op#REMOVE_PRINCIPAL}
         */
        public List<String> actions() {
            return actions;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Row r
                    && r.op == op
                    && r.principal.equals(principal)
                    && Objects.equals(r.topic, topic)
                    && r.actions.equals(actions);
        }

        @Override
        public int hashCode() {
            return Objects.hash(op, principal, topic, actions);
        }

        /** Principals and patterns are not secrets. */
        @Override
        public String toString() {
            return op.id() + " " + principal + (topic == null ? "" : " " + topic + " " + actions);
        }
    }

    private final long version;
    private final List<Row> rows;

    private AclEdit(Builder b) {
        this.version = b.version;
        this.rows = List.copyOf(b.rows);
    }

    /**
     * @param version the table's version the user read
     * @return a builder
     */
    public static Builder builder(long version) {
        return new Builder(version);
    }

    /**
     * @return the table's version the user read
     */
    public long version() {
        return version;
    }

    /**
     * @return the rows: grants, then revokes, then principals to remove
     */
    public List<Row> rows() {
        return rows;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AclEdit e && e.version == version && e.rows.equals(rows);
    }

    @Override
    public int hashCode() {
        return Long.hashCode(version) * 31 + rows.hashCode();
    }

    @Override
    public String toString() {
        return "AclEdit{version " + version + ", " + rows + "}";
    }

    /** Builds {@link AclEdit}. */
    public static final class Builder {

        private final long version;
        private final List<Row> grants = new ArrayList<>();
        private final List<Row> revokes = new ArrayList<>();
        private final List<Row> removes = new ArrayList<>();
        private final List<Row> rows = new ArrayList<>();

        private Builder(long version) {
            this.version = version;
        }

        /**
         * @param principal the principal pattern
         * @param topic the topic pattern
         * @param actions the actions, lower case
         * @return this builder
         */
        public Builder grant(String principal, String topic, List<String> actions) {
            grants.add(new Row(Op.GRANT, principal, topic, actions));
            return this;
        }

        /**
         * @param principal the principal pattern
         * @param topic the topic pattern
         * @param actions the actions, lower case
         * @return this builder
         */
        public Builder revoke(String principal, String topic, List<String> actions) {
            revokes.add(new Row(Op.REVOKE, principal, topic, actions));
            return this;
        }

        /**
         * @param principal the principal pattern whose rules all go
         * @return this builder
         */
        public Builder removePrincipal(String principal) {
            removes.add(new Row(Op.REMOVE_PRINCIPAL, principal, null, List.of()));
            return this;
        }

        /**
         * @return the change
         */
        public AclEdit build() {
            rows.clear();
            rows.addAll(grants);
            rows.addAll(revokes);
            rows.addAll(removes);
            return new AclEdit(this);
        }
    }
}
