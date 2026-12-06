package com.ratchetrelay.ui.dto.node;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * One data group.
 *
 * @param name its name
 * @param cluster whether it is the cluster group
 * @param defaultGroup whether it is the default data group ({@code default} in JSON)
 * @param leader the leader's node id, null while it has none
 * @param members the members' node ids
 * @param voters the voters' node ids
 * @param learners the learners' node ids
 * @param topicCount how many topics it holds
 * @param txlogBytes the size of its transaction log
 * @param zoneFilter its zone, or null
 * @param tagFilters the tags its members must have
 * @param degraded whether it has fewer members than it wants
 * @param hostedByAnsweringNode whether the node that answered hosts it
 * @param transferRunning whether a leader transfer is running
 */
public record GroupResponse(
        String name,
        boolean cluster,
        @JsonProperty("default") boolean defaultGroup,
        Integer leader,
        List<Integer> members,
        List<Integer> voters,
        List<Integer> learners,
        long topicCount,
        long txlogBytes,
        String zoneFilter,
        List<String> tagFilters,
        boolean degraded,
        boolean hostedByAnsweringNode,
        boolean transferRunning) {}
