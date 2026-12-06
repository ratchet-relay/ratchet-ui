package com.ratchetrelay.ui.topic;

import com.ratchetrelay.client.RatchetClient;
import com.ratchetrelay.client.admin.Retention;
import com.ratchetrelay.client.admin.SampledMessage;
import com.ratchetrelay.client.admin.TopicInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** The {@link TopicGateway} over the SDK's {@code admin().topics()}. */
public final class SdkTopicGateway implements TopicGateway {

    @Override
    public List<TopicView> topics(RatchetClient client, String pattern) {
        List<TopicInfo> infos =
                pattern == null
                        ? client.admin().topics().list()
                        : client.admin().topics().list(pattern);
        List<TopicView> out = new ArrayList<>();

        for (TopicInfo t : infos) {
            out.add(view(t));
        }

        return out;
    }

    @Override
    public Optional<TopicView> topic(RatchetClient client, String name) {
        return client.admin().topics().get(name).map(SdkTopicGateway::view);
    }

    @Override
    public Optional<SampleView> sample(RatchetClient client, String name, int budgetBytes) {
        return client.admin().topics().sample(name, budgetBytes).map(SdkTopicGateway::view);
    }

    static TopicView view(TopicInfo t) {
        TopicView.Builder b =
                TopicView.builder(t.name(), t.id(), t.group())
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

    private static SampleView view(SampledMessage m) {
        return SampleView.builder(m.sequence(), m.commitTime(), m.messageId().toString())
                .valueSize(m.valueSize())
                .schemaVersion(m.schemaVersion())
                .value(m.value().orElse(null))
                .build();
    }
}
