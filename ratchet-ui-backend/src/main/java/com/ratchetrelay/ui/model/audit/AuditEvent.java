package com.ratchetrelay.ui.model.audit;

import com.ratchetrelay.ui.service.AuditService;
import java.time.Instant;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/**
 * One audited action. Never holds a secret: callers put names, ids and outcomes in it, not values.
 * The time and the client address are filled in by the {@link AuditService} when left out.
 */
public final class AuditEvent {

    private final Long id;
    private final Instant at;
    private final Long userId;
    private final String client;
    private final String action;
    private final String target;
    private final AuditOutcome outcome;
    private final String error;
    private final Map<String, String> details;
    private final Long clusterId;
    private final String principal;

    private AuditEvent(Builder b) {
        this.id = b.id;
        this.at = b.at;
        this.userId = b.userId;
        this.client = b.client;
        this.action = Objects.requireNonNull(b.action, "action");
        this.target = b.target;
        this.outcome = Objects.requireNonNull(b.outcome, "outcome");
        this.error = b.error;
        this.details = Collections.unmodifiableMap(new TreeMap<>(b.details));
        this.clusterId = b.clusterId;
        this.principal = b.principal;
    }

    /**
     * Starts an event.
     *
     * @param action what was done, such as {@code setup.database} or {@code login-method.create}
     * @param outcome how it ended
     * @return a builder
     */
    public static Builder builder(String action, AuditOutcome outcome) {
        return new Builder(action, outcome);
    }

    /**
     * @return the stored id, empty before it is stored
     */
    public Optional<Long> id() {
        return Optional.ofNullable(id);
    }

    /**
     * @return when, empty until the log fills it in
     */
    public Optional<Instant> at() {
        return Optional.ofNullable(at);
    }

    /**
     * @return the user who acted, or whose sign-in this was; empty for none known (a setup session,
     *     an unknown account). The log fills in the signed-in user of the current request when left
     *     out.
     */
    public Optional<Long> userId() {
        return Optional.ofNullable(userId);
    }

    /**
     * @return the client address
     */
    public Optional<String> client() {
        return Optional.ofNullable(client);
    }

    /**
     * @return what was done
     */
    public String action() {
        return action;
    }

    /**
     * @return what it was done to: a slug, a user id, a setting name
     */
    public Optional<String> target() {
        return Optional.ofNullable(target);
    }

    /**
     * @return how it ended
     */
    public AuditOutcome outcome() {
        return outcome;
    }

    /**
     * @return why it failed or was refused
     */
    public Optional<String> error() {
        return Optional.ofNullable(error);
    }

    /**
     * @return more facts, sorted by name; never secrets
     */
    public Map<String, String> details() {
        return details;
    }

    /**
     * @return the cluster the event touches, if any
     */
    public Optional<Long> clusterId() {
        return Optional.ofNullable(clusterId);
    }

    /**
     * @return the principal (SPIFFE ID) used on that cluster, if any
     */
    public Optional<String> principal() {
        return Optional.ofNullable(principal);
    }

    /**
     * A copy with the fields the log fills in.
     *
     * @param newId the stored id
     * @param newAt the time, when not set
     * @param newClient the client address, when not set
     * @param newUserId the user, when not set
     * @return the copy
     */
    public AuditEvent completed(Long newId, Instant newAt, String newClient, Long newUserId) {
        Builder b = toBuilder();
        b.id = newId;

        if (b.userId == null) {
            b.userId = newUserId;
        }

        if (b.at == null) {
            b.at = newAt;
        }

        if (b.client == null) {
            b.client = newClient;
        }

        return b.build();
    }

    private Builder toBuilder() {
        Builder b = new Builder(action, outcome);
        b.id = id;
        b.at = at;
        b.userId = userId;
        b.client = client;
        b.target = target;
        b.error = error;
        b.details.putAll(details);
        b.clusterId = clusterId;
        b.principal = principal;
        return b;
    }

    @Override
    public String toString() {
        return "AuditEvent{"
                + action
                + " "
                + outcome.id()
                + (target == null ? "" : " " + target)
                + (userId == null ? "" : " user " + userId)
                + (error == null ? "" : " error " + error)
                + "}";
    }

    /** Builds an {@link AuditEvent}. */
    public static final class Builder {

        private Long id;
        private Instant at;
        private Long userId;
        private String client;
        private final String action;
        private String target;
        private final AuditOutcome outcome;
        private String error;
        private final Map<String, String> details = new TreeMap<>();
        private Long clusterId;
        private String principal;

        private Builder(String action, AuditOutcome outcome) {
            this.action = action;
            this.outcome = outcome;
        }

        /**
         * @param value when it happened; default now
         * @return this builder
         */
        public Builder at(Instant value) {
            this.at = value;
            return this;
        }

        /**
         * @param value the user who acted
         * @return this builder
         */
        public Builder userId(Long value) {
            this.userId = value;
            return this;
        }

        /**
         * @param value the client address; default the current request's
         * @return this builder
         */
        public Builder client(String value) {
            this.client = value;
            return this;
        }

        /**
         * @param value what it was done to
         * @return this builder
         */
        public Builder target(String value) {
            this.target = value;
            return this;
        }

        /**
         * @param value why it failed or was refused; never a secret
         * @return this builder
         */
        public Builder error(String value) {
            this.error = value;
            return this;
        }

        /**
         * @param name a fact's name
         * @param value its value; never a secret; null leaves it out
         * @return this builder
         */
        public Builder detail(String name, String value) {
            if (value != null) {
                details.put(name, value);
            }

            return this;
        }

        /**
         * @param value the cluster the event touches
         * @return this builder
         */
        public Builder clusterId(Long value) {
            this.clusterId = value;
            return this;
        }

        /**
         * @param value the principal (SPIFFE ID) used on that cluster
         * @return this builder
         */
        public Builder principal(String value) {
            this.principal = value;
            return this;
        }

        /**
         * @return the event
         */
        public AuditEvent build() {
            return new AuditEvent(this);
        }
    }
}
