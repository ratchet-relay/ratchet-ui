package com.ratchetrelay.ui.topic;

import com.ratchetrelay.ui.api.RefusedException;
import com.ratchetrelay.ui.auth.SessionUser;
import com.ratchetrelay.ui.rights.RightsService;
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

    private final Topics topics;
    private final RightsService rights;

    TopicAdminController(Topics topics, RightsService rights) {
        this.topics = topics;
        this.rights = rights;
    }

    @PostMapping("/api/clusters/{id}/topics")
    @ResponseStatus(HttpStatus.CREATED)
    TopicController.TopicResponse create(
            @PathVariable long id, @RequestBody CreateRequest body, HttpServletRequest request) {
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
            if (retentionMs == AlterImpactView.FOREVER) {
                spec.retainForever();
            } else {
                spec.retention(retention(retentionMs));
            }
        }

        TopicView t = topics.create(userId, sessionId, id, spec.build());
        return TopicController.TopicResponse.of(
                t, rights.me(userId, sessionId, id, false).canOn(t.name()));
    }

    @PatchMapping("/api/clusters/{id}/topics/{name}")
    AlterResponse alter(
            @PathVariable long id,
            @PathVariable String name,
            @RequestParam(defaultValue = "false") boolean dryRun,
            @RequestBody AlterRequest body,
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
            if (retentionMs == AlterImpactView.FOREVER) {
                edit.retainForever();
            } else {
                edit.retention(retention(retentionMs));
            }
        }

        return AlterResponse.of(
                topics.alter(userId(), request.getSession().getId(), id, edit.build(), dryRun),
                dryRun);
    }

    @DeleteMapping("/api/clusters/{id}/topics/{name}")
    DropResponse drop(
            @PathVariable long id,
            @PathVariable String name,
            @RequestParam(required = false) String confirm,
            @RequestParam(defaultValue = "false") boolean dryRun,
            HttpServletRequest request) {
        DropImpactView d =
                topics.drop(userId(), request.getSession().getId(), id, name, confirm, dryRun);
        return new DropResponse(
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
    ExtensionsResponse extensions(
            @PathVariable long id,
            @PathVariable String name,
            @RequestParam(defaultValue = "false") boolean dryRun,
            @RequestBody ExtensionsRequest body,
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
        ExtensionImpactView e =
                topics.changeExtensions(userId(), request.getSession().getId(), id, edit, dryRun);
        return new ExtensionsResponse(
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

    /**
     * A topic to create; an option left out takes the server's default.
     *
     * @param name its name
     * @param partitions how many partitions
     * @param maxMessageBytes the largest message
     * @param segmentBytes the segment size
     * @param retentionMs -1 for forever, else 1 or more
     * @param encryption SERVER_DEFAULT, ON or OFF
     * @param group an existing data group
     * @param createGroup a new data group (not with group)
     * @param extensions extensions to enable
     */
    record CreateRequest(
            String name,
            Integer partitions,
            Long maxMessageBytes,
            Long segmentBytes,
            Long retentionMs,
            String encryption,
            String group,
            String createGroup,
            List<String> extensions) {}

    /**
     * A settings change; a setting left out stays.
     *
     * @param settingsVersion the topic's settings version the user read
     * @param retentionMs -1 for forever, else 1 or more
     * @param maxMessageBytes the largest message
     * @param segmentBytes the segment size
     * @param confirmReductions true to go on with a change that removes data
     */
    record AlterRequest(
            Long settingsVersion,
            Long retentionMs,
            Long maxMessageBytes,
            Long segmentBytes,
            Boolean confirmReductions) {}

    /**
     * What a drop removes or removed.
     *
     * @param dryRun whether nothing changed
     * @param partitions how many partitions
     * @param messageCount how many messages
     * @param bytes how many bytes
     * @param aclRules ACL rules naming the topic exactly
     * @param activeConsumers consumers attached
     * @param cursors subscription cursors
     * @param stagedTransactions open transactions holding its messages
     * @param preparedTransactions prepared transactions holding its messages
     * @param droppedGroup the data group dropped with it, null for none
     * @param droppedGroupBytes that group's transaction log bytes
     */
    record DropResponse(
            boolean dryRun,
            int partitions,
            long messageCount,
            long bytes,
            long aclRules,
            long activeConsumers,
            long cursors,
            long stagedTransactions,
            long preparedTransactions,
            String droppedGroup,
            long droppedGroupBytes) {}

    /**
     * An extension change.
     *
     * @param extensionVersion the topic's extension version the user read
     * @param enable extensions to enable
     * @param disable extensions to disable
     */
    record ExtensionsRequest(Long extensionVersion, List<String> enable, List<String> disable) {}

    /**
     * What an extension change does or did.
     *
     * @param dryRun whether nothing changed
     * @param extensionVersion the version after the change
     * @param added how many it enables
     * @param removed how many it disables
     * @param enabledCount how many are enabled after it
     */
    record ExtensionsResponse(
            boolean dryRun, long extensionVersion, long added, long removed, long enabledCount) {}
}
