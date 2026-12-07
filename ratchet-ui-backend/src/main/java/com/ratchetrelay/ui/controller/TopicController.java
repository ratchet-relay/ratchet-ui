package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.topic.TopicListResponse;
import com.ratchetrelay.ui.dto.topic.TopicResponse;
import com.ratchetrelay.ui.dto.topic.TopicSampleResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.acl.Rights;
import com.ratchetrelay.ui.model.topic.Topic;
import com.ratchetrelay.ui.model.topic.TopicSample;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.TopicService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/clusters/{id}/topics}, {@code /topics/{name}} and {@code /topics/{name}/sample}.
 * Each topic carries what the user's rules allow on it ({@code can}), from the cached rights, so
 * the browser needs no pattern code. Not audited (views).
 */
@RestController
@Tag(
    name = "Topics",
    description =
        "The topics the user may see, each with what the user's rules allow on it (`can`); "
            + "create, alter, drop and extensions.")
public class TopicController {

  private final TopicService topics;
  private final RightsService rights;

  TopicController(TopicService topics, RightsService rights) {
    this.topics = topics;
    this.rights = rights;
  }

  @GetMapping("/api/clusters/{id}/topics")
  @Operation(
      summary = "The topics",
      description = "As the cluster filters them for the certificate; `pattern` narrows the list.")
  @ApiResponse(responseCode = "200", description = "The topics, each with `can`.")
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
  TopicListResponse list(
      @PathVariable long id,
      @RequestParam(required = false) String pattern,
      HttpServletRequest request) {
    long userId = userId();
    String sessionId = request.getSession().getId();
    List<Topic> found = topics.list(userId, sessionId, id, pattern);
    Rights own = rights.me(userId, sessionId, id, false);
    List<TopicResponse> out = new ArrayList<>();

    for (Topic t : found) {
      out.add(TopicResponse.of(t, own.canOn(t.name())));
    }

    return new TopicListResponse(out);
  }

  @GetMapping("/api/clusters/{id}/topics/{name}")
  @Operation(summary = "One topic")
  @ApiResponse(responseCode = "200", description = "The topic, with `can`.")
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster or topic.")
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
  TopicResponse get(@PathVariable long id, @PathVariable String name, HttpServletRequest request) {
    long userId = userId();
    String sessionId = request.getSession().getId();
    Topic t = topics.get(userId, sessionId, id, name);
    return TopicResponse.of(t, rights.me(userId, sessionId, id, false).canOn(t.name()));
  }

  /** 204 when the topic holds no message. */
  @GetMapping("/api/clusters/{id}/topics/{name}/sample")
  @Operation(
      summary = "A look at one message",
      description = "At most `budgetBytes` of the message.")
  @ApiResponse(responseCode = "200", description = "The message.")
  @ApiResponse(responseCode = "204", description = "The topic holds no message.")
  @ApiResponse(responseCode = "400", description = "`invalid`: the budget.")
  @ApiResponse(
      responseCode = "403",
      description = "`denied`: the certificate has no right to this (with `rightsChanged`).")
  @ApiResponse(responseCode = "404", description = "`not-found`: no such cluster or topic.")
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
  ResponseEntity<TopicSampleResponse> sample(
      @PathVariable long id,
      @PathVariable String name,
      @RequestParam(defaultValue = "" + TopicService.DEFAULT_SAMPLE_BYTES) int budgetBytes,
      HttpServletRequest request) {
    Optional<TopicSample> sample =
        topics.sample(userId(), request.getSession().getId(), id, name, budgetBytes);

    if (sample.isEmpty()) {
      return ResponseEntity.noContent().build();
    }

    return ResponseEntity.ok(TopicSampleResponse.of(sample.get()));
  }

  private static long userId() {
    return SessionUser.current()
        .orElseThrow(
            () -> new RefusedException(RefusedException.Reason.STATE, "a signed-in user is needed"))
        .id();
  }
}
