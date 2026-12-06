package com.ratchetrelay.ui.rights;

import com.ratchetrelay.client.RatchetClient;

/**
 * ACL calls through a client, as UI values. The SDK implementation is the only class that touches
 * the SDK's ACL values; tests put a fake in its place.
 */
public interface AclGateway {

    /**
     * Every rule the client may see ({@code ACL_LIST}).
     *
     * @param client the client
     * @return the table as the caller sees it
     */
    AclTableView list(RatchetClient client);

    /**
     * The rules whose principal pattern is exactly this text, among those the client may see.
     *
     * @param client the client
     * @param principal a principal pattern, compared as text
     * @return those rules; the version is the whole table's
     */
    AclTableView list(RatchetClient client, String principal);
}
