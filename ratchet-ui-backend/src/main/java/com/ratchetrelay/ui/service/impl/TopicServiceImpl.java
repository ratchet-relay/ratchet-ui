package com.ratchetrelay.ui.service.impl;

import com.ratchetrelay.ui.config.ClusterCalls;
import com.ratchetrelay.ui.config.ClusterWrites;
import com.ratchetrelay.ui.dto.topic.TopicAlterResponse;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.exception.RefusedException.Reason;
import com.ratchetrelay.ui.model.topic.AlterImpactReport;
import com.ratchetrelay.ui.model.topic.DropImpactReport;
import com.ratchetrelay.ui.model.topic.ExtensionEdit;
import com.ratchetrelay.ui.model.topic.ExtensionImpactReport;
import com.ratchetrelay.ui.model.topic.Topic;
import com.ratchetrelay.ui.model.topic.TopicEdit;
import com.ratchetrelay.ui.model.topic.TopicSample;
import com.ratchetrelay.ui.model.topic.TopicSpec;
import com.ratchetrelay.ui.repository.TopicRepository;
import com.ratchetrelay.ui.service.TopicService;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The {@link TopicService} over {@link ClusterCalls}, {@link ClusterWrites} and a {@link
 * TopicRepository}.
 */
public final class TopicServiceImpl implements TopicService {

    private final ClusterCalls calls;
    private final ClusterWrites writes;
    private final TopicRepository gateway;

    /**
     * @param calls calls to the clusters
     * @param writes audited writes to the clusters
     * @param gateway the topic calls
     */
    public TopicServiceImpl(ClusterCalls calls, ClusterWrites writes, TopicRepository gateway) {
        this.calls = calls;
        this.writes = writes;
        this.gateway = gateway;
    }

    @Override
    public List<Topic> list(long userId, String sessionId, long clusterId, String pattern) {
        if (pattern != null) {
            int star = pattern.indexOf('*');

            if (pattern.isEmpty() || (star >= 0 && star != pattern.length() - 1)) {
                throw new RefusedException(
                        RefusedException.Reason.INVALID,
                        "a pattern is an exact name, or a prefix that ends in *");
            }
        }

        return calls.call(userId, sessionId, clusterId, client -> gateway.topics(client, pattern));
    }

    @Override
    public Topic get(long userId, String sessionId, long clusterId, String name) {
        return calls.call(userId, sessionId, clusterId, client -> gateway.topic(client, name))
                .orElseThrow(TopicServiceImpl::notFound);
    }

    @Override
    public Optional<TopicSample> sample(
            long userId, String sessionId, long clusterId, String name, int budgetBytes) {
        if (budgetBytes < MIN_SAMPLE_BYTES || budgetBytes > MAX_SAMPLE_BYTES) {
            throw new RefusedException(
                    RefusedException.Reason.INVALID,
                    "budgetBytes must be from " + MIN_SAMPLE_BYTES + " to " + MAX_SAMPLE_BYTES);
        }

        return calls.call(
                userId, sessionId, clusterId, client -> gateway.sample(client, name, budgetBytes));
    }

    @Override
    public Topic create(long userId, String sessionId, long clusterId, TopicSpec spec) {
        check(spec);
        return writes.write(
                userId,
                sessionId,
                clusterId,
                "topic.create",
                spec.name(),
                (client, details) -> {
                    details.put("partitions", spec.partitions().orElse(null))
                            .put("max-message-bytes", spec.maxMessageBytes().orElse(null))
                            .put("segment-bytes", spec.segmentBytes().orElse(null))
                            .put("retention-ms", retentionMs(spec))
                            .put("encryption", spec.encryption().name())
                            .put("group", spec.group().orElse(null))
                            .put("create-group", spec.createGroup().orElse(null))
                            .put(
                                    "extensions",
                                    spec.extensions().isEmpty()
                                            ? null
                                            : String.join(",", spec.extensions()));
                    Topic t = gateway.create(client, spec);
                    details.put("topic-id", t.id());
                    return t;
                });
    }

    @Override
    public AlterImpactReport alter(
            long userId, String sessionId, long clusterId, TopicEdit edit, boolean dryRun) {
        check(edit);
        AlterImpactReport preview =
                calls.call(
                        userId,
                        sessionId,
                        clusterId,
                        client -> {
                            Topic t =
                                    gateway.topic(client, edit.name())
                                            .orElseThrow(TopicServiceImpl::notFound);

                            if (t.settingsVersion() != edit.settingsVersion()) {
                                throw stale("settings", t.settingsVersion());
                            }

                            return gateway.previewAlter(client, edit);
                        });

        if (dryRun) {
            return preview;
        }

        if (!preview.reductions().isEmpty() && !edit.confirmReductions()) {
            throw new RefusedException(
                    Reason.CONFIRM_REDUCTION,
                    "the change reduces "
                            + String.join(", ", preview.reductions())
                            + ", which can remove data: look at the impact and send"
                            + " confirmReductions true",
                    Map.of("retryable", false, "impact", TopicAlterResponse.of(preview, true)));
        }

        return writes.write(
                userId,
                sessionId,
                clusterId,
                "topic.alter",
                edit.name(),
                (client, details) -> {
                    details.put("settings-version-before", edit.settingsVersion())
                            .put("confirmed-reductions", edit.confirmReductions());
                    AlterImpactReport done = gateway.alter(client, edit);
                    details.put("settings-version-after", done.settingsVersion())
                            .put("changed", String.join(",", done.changed()))
                            .put("reductions", String.join(",", done.reductions()))
                            .put("retention-ms-old", done.oldRetentionMs().orElse(null))
                            .put("retention-ms-new", done.newRetentionMs().orElse(null))
                            .put("max-message-bytes-old", done.oldMaxMessageBytes())
                            .put("max-message-bytes-new", done.newMaxMessageBytes())
                            .put("segment-bytes-old", done.oldSegmentBytes())
                            .put("segment-bytes-new", done.newSegmentBytes())
                            .put("removed-files", done.removedFiles())
                            .put("removed-bytes", done.removedBytes())
                            .put("removed-messages", done.removedMessages());
                    return done;
                });
    }

    @Override
    public DropImpactReport drop(
            long userId,
            String sessionId,
            long clusterId,
            String name,
            String confirm,
            boolean dryRun) {
        if (dryRun) {
            return calls.call(
                    userId, sessionId, clusterId, client -> gateway.previewDrop(client, name));
        }

        if (!name.equals(confirm)) {
            throw new RefusedException(
                    Reason.INVALID,
                    "a drop deletes every message: name the topic again in ?confirm=");
        }

        return writes.write(
                userId,
                sessionId,
                clusterId,
                "topic.drop",
                name,
                (client, details) -> {
                    DropImpactReport d = gateway.drop(client, name);
                    details.put("topic-id", d.topicId())
                            .put("partitions", d.partitions())
                            .put("message-count", d.messageCount())
                            .put("bytes", d.bytes())
                            .put("acl-rules", d.aclRules())
                            .put("active-consumers", d.activeConsumers())
                            .put("cursors", d.cursors())
                            .put("staged-transactions", d.stagedTransactions())
                            .put("prepared-transactions", d.preparedTransactions())
                            .put("dropped-group", d.droppedGroup().orElse(null));
                    return d;
                });
    }

    @Override
    public ExtensionImpactReport changeExtensions(
            long userId, String sessionId, long clusterId, ExtensionEdit edit, boolean dryRun) {
        check(edit);
        ExtensionImpactReport preview =
                calls.call(
                        userId,
                        sessionId,
                        clusterId,
                        client -> {
                            Topic t =
                                    gateway.topic(client, edit.name())
                                            .orElseThrow(TopicServiceImpl::notFound);

                            if (t.extensionVersion() != edit.extensionVersion()) {
                                throw stale("extensions", t.extensionVersion());
                            }

                            return dryRun ? gateway.previewExtensions(client, edit) : null;
                        });

        if (dryRun) {
            return preview;
        }

        return writes.write(
                userId,
                sessionId,
                clusterId,
                "topic.extensions",
                edit.name(),
                (client, details) -> {
                    details.put("enable", String.join(",", edit.enable()))
                            .put("disable", String.join(",", edit.disable()))
                            .put("extension-version-before", edit.extensionVersion());
                    ExtensionImpactReport done = gateway.changeExtensions(client, edit);
                    details.put("extension-version-after", done.extensionVersion());
                    return done;
                });
    }

    private static RefusedException notFound() {
        return new RefusedException(
                Reason.NOT_FOUND,
                "the cluster has no such topic, or you may not see it",
                Map.of("retryable", false));
    }

    private static RefusedException stale(String what, long version) {
        return new RefusedException(
                Reason.STALE_VERSION,
                "the topic's " + what + " changed since you read them: read it again and retry",
                Map.of("retryable", false, "version", version));
    }

    private static Long retentionMs(TopicSpec spec) {
        if (spec.retainForever()) {
            return AlterImpactReport.FOREVER;
        }

        return spec.retention().map(Duration::toMillis).orElse(null);
    }

    static void check(TopicSpec spec) {
        if (spec.name().isBlank()) {
            throw invalid("name the topic");
        }

        positive(spec.partitions().map(Integer::longValue).orElse(null), "partitions");
        positive(spec.maxMessageBytes().orElse(null), "maxMessageBytes");
        positive(spec.segmentBytes().orElse(null), "segmentBytes");
        positive(spec.retention().orElse(null));

        if (spec.group().isPresent() && spec.createGroup().isPresent()) {
            throw invalid("give group or createGroup, not both");
        }

        if (spec.group().map(String::isBlank).orElse(false)
                || spec.createGroup().map(String::isBlank).orElse(false)) {
            throw invalid("a group's name must not be empty");
        }

        names(spec.extensions(), new HashSet<>());
    }

    static void check(TopicEdit edit) {
        if (!edit.changesSomething()) {
            throw invalid("change at least one of retentionMs, maxMessageBytes, segmentBytes");
        }

        positive(edit.maxMessageBytes().orElse(null), "maxMessageBytes");
        positive(edit.segmentBytes().orElse(null), "segmentBytes");
        positive(edit.retention().orElse(null));
    }

    static void check(ExtensionEdit edit) {
        if (edit.enable().isEmpty() && edit.disable().isEmpty()) {
            throw invalid("name at least one extension to enable or disable");
        }

        Set<String> seen = new HashSet<>();
        names(edit.enable(), seen);
        names(edit.disable(), seen);
    }

    private static void names(List<String> extensions, Set<String> seen) {
        for (String e : extensions) {
            if (e == null || e.isBlank()) {
                throw invalid("an extension's name must not be empty");
            }

            if (!seen.add(e)) {
                throw invalid("extension " + e + " is named twice");
            }
        }
    }

    private static void positive(Long value, String name) {
        if (value != null && value < 1) {
            throw invalid(name + " must be 1 or more");
        }
    }

    private static void positive(Duration retention) {
        if (retention != null && (retention.isNegative() || retention.isZero())) {
            throw invalid("retentionMs is -1 for forever, or 1 or more");
        }
    }

    private static RefusedException invalid(String message) {
        return new RefusedException(Reason.INVALID, message);
    }
}
