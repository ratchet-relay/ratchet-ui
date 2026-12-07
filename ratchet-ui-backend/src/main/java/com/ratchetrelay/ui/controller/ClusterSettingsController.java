package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.node.ClusterSettingListResponse;
import com.ratchetrelay.ui.dto.node.ClusterSettingRequest;
import com.ratchetrelay.ui.dto.node.ClusterSettingResponse;
import com.ratchetrelay.ui.dto.node.PendingResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.cluster.ChangeOutcome;
import com.ratchetrelay.ui.model.node.ClusterSettingValues;
import com.ratchetrelay.ui.service.ClusterNodeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/clusters/{id}/settings}: the cluster-wide settings. Not audited (a view). */
@RestController
@Tag(name = "Cluster settings", description = "The cluster-wide settings: read them, set one.")
public class ClusterSettingsController {

  private final ClusterNodeService nodes;

  ClusterSettingsController(ClusterNodeService nodes) {
    this.nodes = nodes;
  }

  @GetMapping("/api/clusters/{id}/settings")
  @Operation(summary = "The cluster-wide settings")
  @ApiResponse(responseCode = "200", description = "The settings.")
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
  ClusterSettingListResponse settings(@PathVariable long id, HttpServletRequest request) {
    ClusterSettingValues s =
        nodes.settings(NodeController.userId(), request.getSession().getId(), id);
    return new ClusterSettingListResponse(
        s.maxFrameBytes(), s.maxInflightAppends(), s.minVoters(), s.maxGroups());
  }

  /**
   * Sets one setting: 200 {@code {"restartRequired": ..}}, or 202 {@code {"done": false}}. One per
   * request: each is its own replicated change.
   */
  @PutMapping("/api/clusters/{id}/settings/{name}")
  @Operation(
      summary = "Set one cluster-wide setting",
      description =
          "Each setting is its own replicated change; the call waits for it, then "
              + "answers 202 if the wait runs out.")
  @ApiResponse(
      responseCode = "200",
      description = "Set; whether a restart is needed.",
      content = @Content(schema = @Schema(implementation = ClusterSettingResponse.class)))
  @ApiResponse(
      responseCode = "202",
      description = "The wait ran out: `{\"done\": false}`; the change may still finish.",
      content = @Content(schema = @Schema(implementation = PendingResponse.class)))
  @ApiResponse(
      responseCode = "400",
      description = "`invalid`: no value, or a value or setting the cluster refuses.")
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster or setting.")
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
  ResponseEntity<Object> set(
      @PathVariable long id,
      @PathVariable String name,
      @RequestBody ClusterSettingRequest body,
      HttpServletRequest request) {
    if (body.value() == null) {
      throw new RefusedException(RefusedException.Reason.INVALID, "value is needed");
    }

    ChangeOutcome<Boolean> set =
        nodes.setSetting(
            NodeController.userId(), request.getSession().getId(), id, name, body.value());

    if (!set.isDone()) {
      return NodeController.pending();
    }

    return ResponseEntity.ok(new ClusterSettingResponse(set.value().orElseThrow()));
  }
}
