package com.ratchetrelay.ui.dto.audit;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * One event. {@code at}: ISO-8601 in UTC; {@code userName}: the user's name now, null when the user
 * is gone or none is known; {@code details}: facts by name, never secrets; {@code clusterId} and
 * {@code principal}: the cluster an event touches and the SPIFFE ID used there.
 */
public record AuditEventResponse(
    long id,
    String at,
    @Nullable Long userId,
    @Nullable String userName,
    @Nullable String client,
    String action,
    @Nullable String target,
    String outcome,
    @Nullable String error,
    Map<String, String> details,
    @Nullable Long clusterId,
    @Nullable String principal) {}
