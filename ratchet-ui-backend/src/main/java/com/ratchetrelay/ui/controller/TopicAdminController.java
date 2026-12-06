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
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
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
public class TopicAdminController {

    private final TopicService topics;
    private final RightsService rights;

    TopicAdminController(TopicService topics, RightsService rights) {
        this.topics = topics;
        this.rights = rights;
    }

    @PostMapping("/api/clusters/{id}/topics")
    @ResponseStatus(HttpStatus.CREATED)
    TopicResponse create(
            @PathVariable long id,
            @RequestBody TopicCreateRequest body,
            HttpServletRequest request) {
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
                topics.alter(userId(), request.getSession().getId(), id, edit.build(), dryRun),
                dryRun);
    }

    @DeleteMapping("/api/clusters/{id}/topics/{name}")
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
                d.droppedGroupBytes());
    }

    @PutMapping("/api/clusters/{id}/topics/{name}/extensions")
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

        try {
            return TopicSpec.Encryption.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw invalid("encryption is SERVER_DEFAULT, ON or OFF");
        }
    }

    private static RefusedException invalid(String message) {
        return new RefusedException(RefusedException.Reason.INVALID, message);
    }

    private static long userId() {
        return SessionUser.current()
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.STATE, "a signed-in user is needed"))
                .id();
    }
}
