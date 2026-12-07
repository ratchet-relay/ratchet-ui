package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.node.GroupListResponse;
import com.ratchetrelay.ui.dto.node.GroupResponse;
import com.ratchetrelay.ui.dto.node.LeaderResponse;
import com.ratchetrelay.ui.dto.node.LeaderTransferRequest;
import com.ratchetrelay.ui.dto.node.PendingResponse;
import com.ratchetrelay.ui.model.cluster.ChangeOutcome;
import com.ratchetrelay.ui.model.node.DataGroup;
import com.ratchetrelay.ui.service.ClusterNodeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/clusters/{id}/groups}. Not audited (a view). */
@RestController
@Tag(name = "Groups", description = "The cluster's data groups and their leaders.")
public class GroupController {

  private final ClusterNodeService nodes;

  GroupController(ClusterNodeService nodes) {
    this.nodes = nodes;
  }

  @GetMapping("/api/clusters/{id}/groups")
  @Operation(summary = "The data groups")
  @ApiResponse(responseCode = "200", description = "The groups.")
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster.")
  @ApiResponse(responseCode = "409", description = "`no-certificate`, `certificate-expired`.")
  @ApiResponse(
      responseCode = "422",
      description = "`tls-refused`: the cluster refused the certificate.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  @ApiResponse(responseCode = "502", description = "`connection-failed` or `server-error`.")
  @ApiResponse(
      responseCode = "503",
      description = "`retry`: the cluster is busy or between leaders; retryable.")
  @ApiResponse(responseCode = "504", description = "`timeout`: the cluster did not answer in time.")
  GroupListResponse groups(@PathVariable long id, HttpServletRequest request) {
    List<GroupResponse> out = new ArrayList<>();

    for (DataGroup g : nodes.groups(NodeController.userId(), request.getSession().getId(), id)) {
      out.add(
          new GroupResponse(
              g.name(),
              g.clusterGroup(),
              g.defaultGroup(),
              g.leader().orElse(null),
              g.members(),
              g.voters(),
              g.learners(),
              g.topicCount(),
              g.txlogBytes(),
              g.zoneFilter().orElse(null),
              g.tagFilters(),
              g.degraded(),
              g.hostedByAnsweringNode(),
              g.transferRunning()));
    }

    return new GroupListResponse(out);
  }

  /** 200 {@code {"leader": id}}, or 202 {@code {"done": false}}. */
  @PostMapping("/api/clusters/{id}/groups/{name}/leader")
  @Operation(
      summary = "Transfer a group's leader",
      description =
          "To the node in the body's `to`, or to any other node without one; waits, then "
              + "answers 202 if the wait runs out.")
  @ApiResponse(
      responseCode = "200",
      description = "Moved: the new leader.",
      content = @Content(schema = @Schema(implementation = LeaderResponse.class)))
  @ApiResponse(
      responseCode = "202",
      description = "The wait ran out: `{\"done\": false}`; the change may still finish.",
      content = @Content(schema = @Schema(implementation = PendingResponse.class)))
  @ApiResponse(responseCode = "400", description = "`invalid`.")
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster, group or node.")
  @ApiResponse(
      responseCode = "409",
      description = "`no-certificate`, `certificate-expired`, `conflict`.")
  @ApiResponse(responseCode = "422", description = "`tls-refused`, or `rejected` by the cluster.")
  @ApiResponse(
      responseCode = "423",
      description = "`locked`: unlock first (`unlockWith` names how).")
  @ApiResponse(responseCode = "502", description = "`connection-failed` or `server-error`.")
  @ApiResponse(
      responseCode = "503",
      description = "`retry`: the cluster is busy or between leaders; retryable.")
  @ApiResponse(responseCode = "504", description = "`timeout`: the cluster did not answer in time.")
  ResponseEntity<Object> transferLeader(
      @PathVariable long id,
      @PathVariable String name,
      @RequestBody(required = false) LeaderTransferRequest body,
      HttpServletRequest request) {
    ChangeOutcome<Integer> moved =
        nodes.transferLeader(
            NodeController.userId(),
            request.getSession().getId(),
            id,
            name,
            body == null ? null : body.to());

    if (!moved.isDone()) {
      return NodeController.pending();
    }

    return ResponseEntity.ok(new LeaderResponse(moved.value().orElseThrow()));
  }
}
