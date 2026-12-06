package com.ratchetrelay.ui.dto.acl;

import java.util.List;

/**
 * One rule.
 *
 * @param principal the principal pattern
 * @param topic the topic pattern
 * @param actions the actions, lower case
 */
public record AclRuleResponse(String principal, String topic, List<String> actions) {}
