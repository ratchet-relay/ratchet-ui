package com.ratchetrelay.ui.dto.acl;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * An ACL change.
 *
 * @param version the table's version the user read
 * @param grant rules to add actions to
 * @param revoke rules to take actions from
 * @param removePrincipals principal patterns whose rules all go
 */
public record AclChangeRequest(
    Long version,
    @Nullable List<AclRuleRequest> grant,
    @Nullable List<AclRuleRequest> revoke,
    @Nullable List<String> removePrincipals) {}
