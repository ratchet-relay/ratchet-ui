package com.ratchetrelay.ui.model.acl;

import java.util.Locale;

/** Which ACL rules a user sees and may change on a cluster. */
public enum AclScope {
    /** Admin on {@code *}: every rule, and may change any. */
    ALL,
    /** Topic admin: its own rules and those of the topics it covers, and may change the latter. */
    SCOPED,
    /** Its own rules only; may change none. */
    OWN;

    /**
     * @return the form in JSON, lower case
     */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
