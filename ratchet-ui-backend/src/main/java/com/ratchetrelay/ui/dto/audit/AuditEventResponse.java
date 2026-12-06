package com.ratchetrelay.ui.dto.audit;

import java.util.Map;

/**
 * One event. {@code at}: ISO-8601 in UTC; {@code userName}: the user's name now, null when the user
 * is gone or none is known; {@code details}: facts by name, never secrets; {@code clusterId} and
 * {@code principal}: the cluster an event touches and the SPIFFE ID used there.
 */
public record AuditEventResponse(
        long id,
        String at,
        Long userId,
        String userName,
        String client,
        String action,
        String target,
        String outcome,
        String error,
        Map<String, String> details,
        Long clusterId,
        String principal) {}
