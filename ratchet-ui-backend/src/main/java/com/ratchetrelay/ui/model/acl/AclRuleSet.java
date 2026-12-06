package com.ratchetrelay.ui.model.acl;

import java.util.List;

/**
 * What an {@code ACL_LIST} showed the caller: the table's version and the rules it may see, in
 * table order.
 */
public final class AclRuleSet {

    private final long version;
    private final List<AclRuleEntry> rules;

    /**
     * @param version the version of the whole table
     * @param rules the rules the caller may see
     */
    public AclRuleSet(long version, List<AclRuleEntry> rules) {
        this.version = version;
        this.rules = List.copyOf(rules);
    }

    /**
     * @return the version of the whole table
     */
    public long version() {
        return version;
    }

    /**
     * @return the rules the caller may see, in table order
     */
    public List<AclRuleEntry> rules() {
        return rules;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AclRuleSet t && t.version == version && t.rules.equals(rules);
    }

    @Override
    public int hashCode() {
        return Long.hashCode(version) * 31 + rules.hashCode();
    }

    @Override
    public String toString() {
        return "AclRuleSet{version " + version + ", " + rules.size() + " rules}";
    }
}
