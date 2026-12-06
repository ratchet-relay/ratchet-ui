package com.ratchetrelay.ui.repository;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.ui.model.acl.AclEdit;
import com.ratchetrelay.ui.model.acl.AclRuleSet;

/**
 * ACL calls through a client, as UI values. The SDK implementation is the only class that touches
 * the SDK's ACL values; tests put a fake in its place.
 */
public interface AclRepository {

    /**
     * Every rule the client may see ({@code ACL_LIST}).
     *
     * @param client the client
     * @return the table as the caller sees it
     */
    AclRuleSet list(RatchetClient client);

    /**
     * The rules whose principal pattern is exactly this text, among those the client may see.
     *
     * @param client the client
     * @param principal a principal pattern, compared as text
     * @return those rules; the version is the whole table's
     */
    AclRuleSet list(RatchetClient client, String principal);

    /**
     * Sends an ACL change ({@code ACL_CHANGE}), all rows or none. The change is built from a fresh
     * read of the table: when its version is no longer the one in the edit, nothing is sent.
     *
     * @param client the client
     * @param edit the change
     * @return the table's new version
     * @throws com.ratchetrelay.client.exception.StaleVersionException when the table changed since
     *     the edit's version
     */
    long change(RatchetClient client, AclEdit edit);
}
