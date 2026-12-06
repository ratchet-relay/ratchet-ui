package com.ratchetrelay.ui.dto.acl;

import java.util.List;

/**
 * One row of a change.
 *
 * @param principal the principal pattern
 * @param topic the topic pattern
 * @param actions publish, consume, admin, monitor, or all
 */
public record AclRuleRequest(String principal, String topic, List<String> actions) {}
