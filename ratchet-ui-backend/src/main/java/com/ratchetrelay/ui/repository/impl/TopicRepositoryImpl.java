package com.ratchetrelay.ui.repository.impl;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.admin.AlterImpact;
import com.ratchetrelay.client.admin.DropImpact;
import com.ratchetrelay.client.admin.Encryption;
import com.ratchetrelay.client.admin.ExtensionChange;
import com.ratchetrelay.client.admin.ExtensionImpact;
import com.ratchetrelay.client.admin.Retention;
import com.ratchetrelay.client.admin.SampledMessage;
import com.ratchetrelay.client.admin.TopicChange;
import com.ratchetrelay.client.admin.TopicInfo;
import com.ratchetrelay.client.admin.TopicOptions;
import com.ratchetrelay.client.admin.TopicSetting;
import com.ratchetrelay.client.exception.StaleVersionException;
import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.topic.AlterImpactReport;
import com.ratchetrelay.ui.model.topic.DropImpactReport;
import com.ratchetrelay.ui.model.topic.ExtensionEdit;
import com.ratchetrelay.ui.model.topic.ExtensionImpactReport;
import com.ratchetrelay.ui.model.topic.Topic;
import com.ratchetrelay.ui.model.topic.TopicEdit;
import com.ratchetrelay.ui.model.topic.TopicSample;
import com.ratchetrelay.ui.model.topic.TopicSpec;
import com.ratchetrelay.ui.repository.TopicRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The {@link TopicRepository} over the SDK's {@code admin().topics()}. */
public final class TopicRepositoryImpl implements TopicRepository {

    @Override
    public List<Topic> topics(RatchetClient client, String pattern) {
        List<TopicInfo> infos =
                pattern == null
                        ? client.admin().topics().list()
                        : client.admin().topics().list(pattern);
        List<Topic> out = new ArrayList<>();

        for (TopicInfo t : infos) {
            out.add(view(t));
        }

        return out;
    }

    @Override
    public Optional<Topic> topic(RatchetClient client, String name) {
        return client.admin().topics().get(name).map(TopicRepositoryImpl::view);
    }

    @Override
    public Optional<TopicSample> sample(RatchetClient client, String name, int budgetBytes) {
        return client.admin().topics().sample(name, budgetBytes).map(TopicRepositoryImpl::view);
    }

    @Override
    public Topic create(RatchetClient client, TopicSpec spec) {
        TopicOptions.Builder o = TopicOptions.builder();
        spec.partitions().ifPresent(o::partitions);
        spec.maxMessageBytes().ifPresent(o::maxMessageBytes);
        spec.segmentBytes().ifPresent(o::segmentBytes);

        if (spec.retainForever()) {
            o.retention(Retention.forever());
        } else {
            spec.retention().ifPresent(d -> o.retention(Retention.of(d)));
        }

        o.encryption(Encryption.valueOf(spec.encryption().name()));
        spec.group().ifPresent(o::group);
        spec.createGroup().ifPresent(o::createGroup);

        if (!spec.extensions().isEmpty()) {
            o.extensions(spec.extensions().toArray(new String[0]));
        }

        return view(client.admin().topics().create(spec.name(), o.build()));
    }

    @Override
    public AlterImpactReport previewAlter(RatchetClient client, TopicEdit edit) {
        return view(client.admin().topics().previewAlter(change(client, edit)));
    }

    @Override
    public AlterImpactReport alter(RatchetClient client, TopicEdit edit) {
        return view(client.admin().topics().alter(change(client, edit)));
    }

    @Override
    public DropImpactReport previewDrop(RatchetClient client, String name) {
        return view(client.admin().topics().previewDrop(name));
    }

    @Override
    public DropImpactReport drop(RatchetClient client, String name) {
        return view(client.admin().topics().drop(name));
    }

    @Override
    public ExtensionImpactReport previewExtensions(RatchetClient client, ExtensionEdit edit) {
        return view(client.admin().topics().previewExtensions(change(client, edit)));
    }

    @Override
    public ExtensionImpactReport changeExtensions(RatchetClient client, ExtensionEdit edit) {
        return view(client.admin().topics().changeExtensions(change(client, edit)));
    }

    private static TopicInfo read(RatchetClient client, String name) {
        return client.admin()
                .topics()
                .get(name)
                .orElseThrow(() ->
                        new RefusedException(
                                RefusedException.Reason.NOT_FOUND,
                                "the cluster has no such topic, or you may not see it",
                                Map.of("retryable", false)));
    }

    private static TopicChange change(RatchetClient client, TopicEdit edit) {
        TopicInfo info = read(client, edit.name());

        if (info.settingsVersion() != edit.settingsVersion()) {
            throw new StaleVersionException(
                    "settings version "
                            + info.settingsVersion()
                            + ", not "
                            + edit.settingsVersion());
        }

        TopicChange change = TopicChange.from(info);

        if (edit.retainForever()) {
            change = change.retention(Retention.forever());
        } else if (edit.retention().isPresent()) {
            change = change.retention(Retention.of(edit.retention().get()));
        }

        if (edit.maxMessageBytes().isPresent()) {
            change = change.maxMessageBytes(edit.maxMessageBytes().get());
        }

        if (edit.segmentBytes().isPresent()) {
            change = change.segmentBytes(edit.segmentBytes().get());
        }

        return change;
    }

    private static ExtensionChange change(RatchetClient client, ExtensionEdit edit) {
        TopicInfo info = read(client, edit.name());

        if (info.extensionVersion() != edit.extensionVersion()) {
            throw new StaleVersionException(
                    "extension version "
                            + info.extensionVersion()
                            + ", not "
                            + edit.extensionVersion());
        }

        ExtensionChange change = ExtensionChange.from(info);

        if (!edit.enable().isEmpty()) {
            change = change.enable(edit.enable().toArray(new String[0]));
        }

        if (!edit.disable().isEmpty()) {
            change = change.disable(edit.disable().toArray(new String[0]));
        }

        return change;
    }

    private static AlterImpactReport view(AlterImpact a) {
        return AlterImpactReport.builder(a.topicId(), a.settingsVersion())
                .changed(names(a.changed()))
                .reductions(names(a.reductions()))
                .retentionMs(millis(a.oldRetention()), millis(a.newRetention()))
                .maxMessageBytes(a.oldMaxMessageBytes(), a.newMaxMessageBytes())
                .segmentBytes(a.oldSegmentBytes(), a.newSegmentBytes())
                .removed(a.removedFiles(), a.removedBytes(), a.removedMessages())
                .build();
    }

    private static DropImpactReport view(DropImpact d) {
        return DropImpactReport.builder(d.topicId())
                .partitions(d.partitions())
                .messageCount(d.messageCount())
                .bytes(d.bytes())
                .aclRules(d.aclRules())
                .activeConsumers(d.activeConsumers())
                .cursors(d.cursors())
                .transactions(d.stagedTransactions(), d.preparedTransactions())
                .droppedGroup(d.droppedGroup().orElse(null), d.droppedGroupBytes())
                .build();
    }

    private static ExtensionImpactReport view(ExtensionImpact e) {
        return new ExtensionImpactReport(
                e.topicId(), e.extensionVersion(), e.added(), e.removed(), e.enabledCount());
    }

    private static List<String> names(Set<TopicSetting> settings) {
        List<String> out = new ArrayList<>();

        for (TopicSetting s : TopicSetting.values()) {
            if (settings.contains(s)) {
                out.add(s.name());
            }
        }

        return out;
    }

    private static Long millis(Retention r) {
        if (r.isForever()) {
            return AlterImpactReport.FOREVER;
        }

        return r.duration().map(Duration::toMillis).orElse(null);
    }

    static Topic view(TopicInfo t) {
        Topic.Builder b =
                Topic.builder(t.name(), t.id(), t.group())
                        .partitions(t.partitions())
                        .maxMessageBytes(t.maxMessageBytes())
                        .segmentBytes(t.segmentBytes())
                        .messageCount(t.messageCount())
                        .encrypted(t.encrypted())
                        .settingsVersion(t.settingsVersion())
                        .extensionVersion(t.extensionVersion())
                        .extensions(t.extensions());
        Retention r = t.retention();

        if (r.isForever()) {
            b.retainForever();
        } else if (r.isServerDefault()) {
            b.retentionServerDefault();
        } else {
            r.duration().ifPresent(b::retention);
        }

        return b.build();
    }

    private static TopicSample view(SampledMessage m) {
        return TopicSample.builder(m.sequence(), m.commitTime(), m.messageId().toString())
                .valueSize(m.valueSize())
                .schemaVersion(m.schemaVersion())
                .value(m.value().orElse(null))
                .build();
    }
}
