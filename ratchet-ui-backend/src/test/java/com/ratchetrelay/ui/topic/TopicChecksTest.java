package com.ratchetrelay.ui.topic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ratchetrelay.ui.api.RefusedException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** The checks of topic options and changes before anything is sent (u4.md section 4.4). */
class TopicChecksTest {

    private static void refused(Executable check) {
        assertEquals(
                RefusedException.Reason.INVALID,
                assertThrows(RefusedException.class, check).reason());
    }

    @Test
    void createOptions() {
        DefaultTopics.check(TopicSpec.builder("orders").build());
        DefaultTopics.check(
                TopicSpec.builder("orders")
                        .partitions(4)
                        .maxMessageBytes(1L)
                        .segmentBytes(1L)
                        .retention(Duration.ofMillis(1))
                        .createGroup("eu")
                        .extensions(List.of("protobuf", "json"))
                        .build());
        refused(() -> DefaultTopics.check(TopicSpec.builder(" ").build()));
        refused(() -> DefaultTopics.check(TopicSpec.builder("o").partitions(0).build()));
        refused(() -> DefaultTopics.check(TopicSpec.builder("o").maxMessageBytes(0L).build()));
        refused(() -> DefaultTopics.check(TopicSpec.builder("o").segmentBytes(-5L).build()));
        refused(() -> DefaultTopics.check(TopicSpec.builder("o").retention(Duration.ZERO).build()));
        refused(() ->
                DefaultTopics.check(TopicSpec.builder("o").group("a").createGroup("b").build()));
        refused(() -> DefaultTopics.check(TopicSpec.builder("o").group(" ").build()));
        refused(() ->
                DefaultTopics.check(TopicSpec.builder("o").extensions(List.of("a", "a")).build()));
    }

    @Test
    void settingsChanges() {
        DefaultTopics.check(TopicEdit.builder("o", 3).retainForever().build());
        DefaultTopics.check(TopicEdit.builder("o", 3).segmentBytes(10L).build());
        refused(() -> DefaultTopics.check(TopicEdit.builder("o", 3).build()));
        refused(() ->
                DefaultTopics.check(TopicEdit.builder("o", 3).confirmReductions(true).build()));
        refused(() -> DefaultTopics.check(TopicEdit.builder("o", 3).maxMessageBytes(0L).build()));
        refused(() ->
                DefaultTopics.check(
                        TopicEdit.builder("o", 3).retention(Duration.ofSeconds(-1)).build()));
    }

    @Test
    void extensionChanges() {
        DefaultTopics.check(new ExtensionEdit("o", 1, List.of("a"), List.of("b")));
        refused(() -> DefaultTopics.check(new ExtensionEdit("o", 1, List.of(), List.of())));
        refused(() -> DefaultTopics.check(new ExtensionEdit("o", 1, List.of("a"), List.of("a"))));
        refused(() -> DefaultTopics.check(new ExtensionEdit("o", 1, List.of(""), List.of())));
    }
}
