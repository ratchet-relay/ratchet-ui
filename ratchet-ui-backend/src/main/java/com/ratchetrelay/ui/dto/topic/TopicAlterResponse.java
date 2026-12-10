package com.ratchetrelay.ui.dto.topic;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ratchetrelay.ui.model.topic.AlterImpactReport;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What a settings change does or did, as JSON: the answer of {@code PATCH /topics/{name}}, and the
 * {@code impact} of a 409 {@code confirmReduction}. Retention in milliseconds: null for the
 * server's default, -1 for forever. Settings are named {@code retention}, {@code maxMessageBytes}
 * and {@code segmentBytes}.
 *
 * @param dryRun whether nothing changed
 * @param settingsVersion the settings' version after the change
 * @param changed the settings it changes
 * @param reductions the settings whose change removes data or may refuse messages
 * @param old the settings before
 * @param updated the settings after (JSON {@code new})
 * @param removedFiles segment files deleted
 * @param removedBytes bytes deleted
 * @param removedMessages messages deleted
 * @param measured false when the node that served the change does not run the topic's group, so the
 *     removed counts are 0 meaning unknown; always true for a dry run
 */
public record TopicAlterResponse(
    boolean dryRun,
    long settingsVersion,
    List<String> changed,
    List<String> reductions,
    Settings old,
    @JsonProperty("new") Settings updated,
    long removedFiles,
    long removedBytes,
    long removedMessages,
    boolean measured) {

  /**
   * A topic's settings that a change touches.
   *
   * @param retentionMs null for the server's default, -1 for forever
   * @param maxMessageBytes the largest message
   * @param segmentBytes the segment size
   */
  public record Settings(@Nullable Long retentionMs, long maxMessageBytes, long segmentBytes) {}

  /**
   * @param impact the impact
   * @param dryRun whether nothing changed
   * @return the answer
   */
  public static TopicAlterResponse of(AlterImpactReport impact, boolean dryRun) {
    return new TopicAlterResponse(
        dryRun,
        impact.settingsVersion(),
        impact.changed(),
        impact.reductions(),
        new Settings(
            impact.oldRetentionMs().orElse(null),
            impact.oldMaxMessageBytes(),
            impact.oldSegmentBytes()),
        new Settings(
            impact.newRetentionMs().orElse(null),
            impact.newMaxMessageBytes(),
            impact.newSegmentBytes()),
        impact.removedFiles(),
        impact.removedBytes(),
        impact.removedMessages(),
        impact.measured());
  }
}
