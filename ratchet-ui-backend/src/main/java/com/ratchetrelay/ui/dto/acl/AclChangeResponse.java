package com.ratchetrelay.ui.dto.acl;

/**
 * After a change.
 *
 * @param version the table's new version
 */
public record AclChangeResponse(long version) {}
