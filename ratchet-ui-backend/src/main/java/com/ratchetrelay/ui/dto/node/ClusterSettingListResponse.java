package com.ratchetrelay.ui.dto.node;

/**
 * The cluster-wide settings.
 *
 * @param maxFrameBytes the largest frame, in bytes
 * @param maxInflightAppends appends in flight per follower
 * @param minVoters the fewest voters the cluster keeps
 * @param maxGroups the most data groups
 */
public record ClusterSettingListResponse(
        long maxFrameBytes, int maxInflightAppends, int minVoters, int maxGroups) {}
