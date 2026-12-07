package com.ratchetrelay.ui.dto.node;

import org.jspecify.annotations.Nullable;

/**
 * A member after a change.
 *
 * @param id its id
 * @param address its address
 * @param voting whether it votes
 * @param readOnly whether it never votes
 * @param answering whether it answered the call
 * @param health its health state
 * @param healthReportAgeMs the age of its last health report
 * @param seed whether the cluster entry dials it (a membership change does not change the entry's
 *     node list)
 */
public record NodeMemberResponse(
    int id,
    String address,
    boolean voting,
    boolean readOnly,
    boolean answering,
    String health,
    @Nullable Long healthReportAgeMs,
    boolean seed) {}
