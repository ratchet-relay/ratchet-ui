package com.ratchetrelay.ui.controller;

import com.ratchetrelay.ui.dto.topic.TopicAlterRequest;
import com.ratchetrelay.ui.dto.topic.TopicAlterResponse;
import com.ratchetrelay.ui.dto.topic.TopicCreateRequest;
import com.ratchetrelay.ui.dto.topic.TopicDropResponse;
import com.ratchetrelay.ui.dto.topic.TopicExtensionRequest;
import com.ratchetrelay.ui.dto.topic.TopicExtensionResponse;
import com.ratchetrelay.ui.dto.topic.TopicResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.topic.AlterImpactReport;
import com.ratchetrelay.ui.model.topic.DropImpactReport;
import com.ratchetrelay.ui.model.topic.ExtensionEdit;
import com.ratchetrelay.ui.model.topic.ExtensionImpactReport;
import com.ratchetrelay.ui.model.topic.Topic;
import com.ratchetrelay.ui.model.topic.TopicEdit;
import com.ratchetrelay.ui.model.topic.TopicSpec;
import com.ratchetrelay.ui.security.SessionUser;
import com.ratchetrelay.ui.service.RightsService;
import com.ratchetrelay.ui.service.TopicService;
import com.ratchetrelay.ui.support.ApiNames;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The topic writes under {@code /api/clusters/{id}/topics}: create, alter, drop and extensions,
 * each but create with {@code ?dryRun=true} to preview. Retention in milliseconds: null for the
 * server's default (or, in a change, for no change), -1 for forever. Audited, dry runs aside.
 */
@RestController
@Tag(
    name = "Topics",
    description =
        "The topics the user may see, each with what the user's rules allow on it (`can`); "
            + "create, alter, drop and extensions.")
public class TopicAdminController {

  private final TopicService topics;
  private final RightsService rights;

  TopicAdminController(TopicService topics, RightsService rights) {
    this.topics = topics;
    this.rights = rights;
  }

  @PostMapping("/api/clusters/{id}/topics")
  @Operation(
      summary = "Create a topic",
      description =
          "Retention in milliseconds: none for the server's default, -1 for forever. "
              + "`encryption` is `serverDefault` (when left out), `on` or `off`.")
  @ApiResponse(
      responseCode = "201",
      description = "Created: the topic, with `can`.",
      content = @Content(schema = @Schema(implementation = TopicResponse.class)))
  @ApiResponse(responseCode = "400", description = "`invalid`: the name or a setting.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`noCertificate`, `certificateExpired`, `conflict` (it exists), " + "`goneAfterCreate`.")
  @ResponseStatus(HttpStatus.CREATED)
  @ClusterCallResponses
  TopicResponse create(
      @PathVariable long id, @RequestBody TopicCreateRequest body, HttpServletRequest request) {
    long userId = userId();
    String sessionId = request.getSession().getId();
    TopicSpec.Builder spec =
        TopicSpec.builder(body.name() == null ? "" : body.name())
            .partitions(body.partitions())
            .maxMessageBytes(body.maxMessageBytes())
            .segmentBytes(body.segmentBytes())
            .encryption(encryption(body.encryption()))
            .group(body.group())
            .createGroup(body.createGroup())
            .extensions(body.extensions() == null ? List.of() : body.extensions());
    Long retentionMs = body.retentionMs();

    if (retentionMs != null) {
      if (retentionMs == AlterImpactReport.FOREVER) {
        spec.retainForever();
      } else {
        spec.retention(retention(retentionMs));
      }
    }

    Topic t = topics.create(userId, sessionId, id, spec.build());
    return TopicResponse.of(t, rights.me(userId, sessionId, id, false).canOn(t.name()));
  }

  @PatchMapping("/api/clusters/{id}/topics/{name}")
  @Operation(
      summary = "Alter a topic",
      description =
          "`?dryRun=true` previews the impact. A change that removes data needs "
              + "`confirmReductions`; without it, 409 `confirmReduction` with the `impact`. "
              + "`changed` and `reductions` name `retention`, `maxMessageBytes` and "
              + "`segmentBytes`. `measured` false: the removed counts are unknown.")
  @ApiResponse(responseCode = "200", description = "Altered, or the preview of a dry run.")
  @ApiResponse(responseCode = "400", description = "`invalid`: no `settingsVersion`, or a setting.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster or topic.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`noCertificate`, `certificateExpired`, `staleVersion` (with `version`), "
              + "`confirmReduction` (with `impact`), `conflict`.")
  @ClusterCallResponses
  TopicAlterResponse alter(
      @PathVariable long id,
      @PathVariable String name,
      @RequestParam(defaultValue = "false") boolean dryRun,
      @RequestBody TopicAlterRequest body,
      HttpServletRequest request) {
    if (body.settingsVersion() == null) {
      throw invalid("settingsVersion is the topic's settings version you read");
    }

    TopicEdit.Builder edit =
        TopicEdit.builder(name, body.settingsVersion())
            .maxMessageBytes(body.maxMessageBytes())
            .segmentBytes(body.segmentBytes())
            .confirmReductions(Boolean.TRUE.equals(body.confirmReductions()));
    Long retentionMs = body.retentionMs();

    if (retentionMs != null) {
      if (retentionMs == AlterImpactReport.FOREVER) {
        edit.retainForever();
      } else {
        edit.retention(retention(retentionMs));
      }
    }

    return TopicAlterResponse.of(
        topics.alter(userId(), request.getSession().getId(), id, edit.build(), dryRun), dryRun);
  }

  @DeleteMapping("/api/clusters/{id}/topics/{name}")
  @Operation(
      summary = "Drop a topic",
      description =
          "Deletes every message: `?confirm=` names the topic again. `?dryRun=true` "
              + "previews the impact. `measured` false: the counts are unknown.")
  @ApiResponse(responseCode = "200", description = "Dropped, or the preview of a dry run.")
  @ApiResponse(responseCode = "400", description = "`invalid`: `confirm` does not name the topic.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster or topic.")
  @ApiResponse(
      responseCode = "409",
      description = "`noCertificate`, `certificateExpired`, `conflict`.")
  @ClusterCallResponses
  TopicDropResponse drop(
      @PathVariable long id,
      @PathVariable String name,
      @RequestParam(required = false) String confirm,
      @RequestParam(defaultValue = "false") boolean dryRun,
      HttpServletRequest request) {
    DropImpactReport d =
        topics.drop(userId(), request.getSession().getId(), id, name, confirm, dryRun);
    return new TopicDropResponse(
        dryRun,
        d.partitions(),
        d.messageCount(),
        d.bytes(),
        d.aclRules(),
        d.activeConsumers(),
        d.cursors(),
        d.stagedTransactions(),
        d.preparedTransactions(),
        d.droppedGroup().orElse(null),
        d.droppedGroupBytes(),
        d.measured());
  }

  @PutMapping("/api/clusters/{id}/topics/{name}/extensions")
  @Operation(
      summary = "Enable or disable a topic's extensions",
      description = "`?dryRun=true` previews the change.")
  @ApiResponse(responseCode = "200", description = "Changed, or the preview of a dry run.")
  @ApiResponse(
      responseCode = "400",
      description = "`invalid`: no `extensionVersion`, or an extension.")
  @ApiResponse(responseCode = "404", description = "`notFound`: no such cluster or topic.")
  @ApiResponse(
      responseCode = "409",
      description =
          "`noCertificate`, `certificateExpired`, `staleVersion` (with `version`), "
              + "`conflict`.")
  @ClusterCallResponses
  TopicExtensionResponse extensions(
      @PathVariable long id,
      @PathVariable String name,
      @RequestParam(defaultValue = "false") boolean dryRun,
      @RequestBody TopicExtensionRequest body,
      HttpServletRequest request) {
    if (body.extensionVersion() == null) {
      throw invalid("extensionVersion is the topic's extension version you read");
    }

    ExtensionEdit edit =
        new ExtensionEdit(
            name,
            body.extensionVersion(),
            body.enable() == null ? List.of() : body.enable(),
            body.disable() == null ? List.of() : body.disable());
    ExtensionImpactReport e =
        topics.changeExtensions(userId(), request.getSession().getId(), id, edit, dryRun);
    return new TopicExtensionResponse(
        dryRun, e.extensionVersion(), e.added(), e.removed(), e.enabledCount());
  }

  private static Duration retention(long ms) {
    if (ms < 1) {
      throw invalid("retentionMs is -1 for forever, or 1 or more");
    }

    return Duration.ofMillis(ms);
  }

  private static TopicSpec.Encryption encryption(String value) {
    if (value == null) {
      return TopicSpec.Encryption.SERVER_DEFAULT;
    }

    for (TopicSpec.Encryption e : TopicSpec.Encryption.values()) {
      if (ApiNames.of(e).equals(value)) {
        return e;
      }
    }

    throw invalid("encryption is serverDefault, on or off");
  }

  private static RefusedException invalid(String message) {
    return new RefusedException(RefusedException.Reason.INVALID, message);
  }

  private static long userId() {
    return SessionUser.current()
        .orElseThrow(() ->
            new RefusedException(
                RefusedException.Reason.NOT_SIGNED_IN, "a signed-in user is needed"))
        .id();
  }
}
