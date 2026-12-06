package com.ratchetrelay.ui.dto.acl;

import java.util.List;

/**
 * The rules the user may see.
 *
 * @param version the whole table's version (for a change)
 * @param view {@code all}, {@code scoped} or {@code own}
 * @param rules the rules, in table order
 */
public record AclTableResponse(long version, String view, List<AclRuleResponse> rules) {}
