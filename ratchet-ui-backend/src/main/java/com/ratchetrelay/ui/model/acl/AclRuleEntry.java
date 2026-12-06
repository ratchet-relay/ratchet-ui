package com.ratchetrelay.ui.model.acl;

import java.util.List;
import java.util.Objects;

/**
 * One ACL rule: principal and topic patterns, actions in lower case ({@code publish}, {@code
 * consume}, {@code admin}, {@code monitor}).
 */
public final class AclRuleEntry {

    private final String principal;
    private final String topic;
    private final List<String> actions;

    /**
     * @param principal the principal pattern
     * @param topic the topic pattern
     * @param actions the actions: {@code publish}, {@code consume}, {@code admin}, {@code monitor}
     */
    public AclRuleEntry(String principal, String topic, List<String> actions) {
        this.principal = Objects.requireNonNull(principal, "principal");
        this.topic = Objects.requireNonNull(topic, "topic");
        this.actions = List.copyOf(actions);
    }

    /**
     * @return the principal pattern
     */
    public String principal() {
        return principal;
    }

    /**
     * @return the topic pattern
     */
    public String topic() {
        return topic;
    }

    /**
     * @return the actions, in lower case
     */
    public List<String> actions() {
        return actions;
    }

    /**
     * @param action an action in lower case
     * @return whether the rule holds it
     */
    public boolean has(String action) {
        return actions.contains(action);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AclRuleEntry r
                && r.principal.equals(principal)
                && r.topic.equals(topic)
                && r.actions.equals(actions);
    }

    @Override
    public int hashCode() {
        return Objects.hash(principal, topic, actions);
    }

    @Override
    public String toString() {
        return "AclRuleEntry{" + principal + " " + actions + " " + topic + "}";
    }
}
