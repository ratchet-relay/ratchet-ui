package com.ratchetrelay.ui.dto.topic;

import com.ratchetrelay.ui.model.acl.TopicCan;
import com.ratchetrelay.ui.model.topic.Topic;
import java.util.List;

/**
 * One topic.
 *
 * @param name its name
 * @param id its id
 * @param group its data group
 * @param partitions how many partitions
 * @param maxMessageBytes the largest message
 * @param segmentBytes the segment size
 * @param retentionMs the retention in milliseconds; null for the server's default, -1 for forever
 * @param messageCount how many messages it holds
 * @param encrypted whether it is encrypted at rest
 * @param settingsVersion the settings' version
 * @param extensionVersion the extensions' version
 * @param extensions the extensions enabled
 * @param can what the user's rules allow on it
 */
public record TopicResponse(
        String name,
        long id,
        String group,
        int partitions,
        long maxMessageBytes,
        long segmentBytes,
        Long retentionMs,
        long messageCount,
        boolean encrypted,
        long settingsVersion,
        long extensionVersion,
        List<String> extensions,
        TopicCanResponse can) {

    public static TopicResponse of(Topic t, TopicCan can) {
        Long retentionMs;

        if (t.retainForever()) {
            retentionMs = -1L;
        } else {
            retentionMs = t.retention().map(d -> d.toMillis()).orElse(null);
        }

        return new TopicResponse(
                t.name(),
                t.id(),
                t.group(),
                t.partitions(),
                t.maxMessageBytes(),
                t.segmentBytes(),
                retentionMs,
                t.messageCount(),
                t.encrypted(),
                t.settingsVersion(),
                t.extensionVersion(),
                t.extensions(),
                new TopicCanResponse(can.admin(), can.publish(), can.consume()));
    }
}
