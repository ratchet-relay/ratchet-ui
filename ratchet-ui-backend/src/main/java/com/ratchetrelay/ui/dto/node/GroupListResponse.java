package com.ratchetrelay.ui.dto.node;

import java.util.List;

/**
 * The data groups.
 *
 * @param groups the cluster group, the default group, then the rest
 */
public record GroupListResponse(List<GroupResponse> groups) {}
