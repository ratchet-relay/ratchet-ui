package com.ratchetrelay.ui.dto.node;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import org.jspecify.annotations.Nullable;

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
 * @param membersNotOpen the node ids of the members that reported the group as not open on them
 *     (closed, lost or held out), in the order of members; empty when every member has it open or
 *     the node that answered does not host it
 * @param topicCount how many topics it holds
 * @param txlogBytes the size of its transaction log
 * @param zoneFilter its zone, or null
 * @param tagFilters the tags its members must have
 * @param degraded whether it is degraded: a voter is unhealthy, has no recent report or reported
 *     the group as not open, or no leader is known
 * @param hostedByAnsweringNode whether the node that answered hosts it
 * @param transferRunning whether a leader transfer is running
 */
public record GroupResponse(
    String name,
    boolean cluster,
    @JsonProperty("default") boolean defaultGroup,
    @Nullable Integer leader,
    List<Integer> members,
    List<Integer> voters,
    List<Integer> learners,
    List<Integer> membersNotOpen,
    long topicCount,
    long txlogBytes,
    @Nullable String zoneFilter,
    List<String> tagFilters,
    boolean degraded,
    boolean hostedByAnsweringNode,
    boolean transferRunning) {}
