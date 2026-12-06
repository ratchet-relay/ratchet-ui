package com.ratchetrelay.ui.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.ratchetrelay.ui.exception.RefusedException;
import com.ratchetrelay.ui.model.topic.ExtensionEdit;
import com.ratchetrelay.ui.model.topic.TopicEdit;
import com.ratchetrelay.ui.model.topic.TopicSpec;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** The checks of topic options and changes before anything is sent (u4.md section 4.4). */
public class TopicChecksTest {

    private static void refused(Executable check) {
        assertEquals(
                RefusedException.Reason.INVALID,
                assertThrows(RefusedException.class, check).reason());
    }

    @Test
    void createOptions() {
        TopicServiceImpl.check(TopicSpec.builder("orders").build());
        TopicServiceImpl.check(
                TopicSpec.builder("orders")
                        .partitions(4)
                        .maxMessageBytes(1L)
                        .segmentBytes(1L)
                        .retention(Duration.ofMillis(1))
                        .createGroup("eu")
                        .extensions(List.of("protobuf", "json"))
                        .build());
        refused(() -> TopicServiceImpl.check(TopicSpec.builder(" ").build()));
        refused(() -> TopicServiceImpl.check(TopicSpec.builder("o").partitions(0).build()));
        refused(() -> TopicServiceImpl.check(TopicSpec.builder("o").maxMessageBytes(0L).build()));
        refused(() -> TopicServiceImpl.check(TopicSpec.builder("o").segmentBytes(-5L).build()));
        refused(() ->
                TopicServiceImpl.check(TopicSpec.builder("o").retention(Duration.ZERO).build()));
        refused(() ->
                TopicServiceImpl.check(TopicSpec.builder("o").group("a").createGroup("b").build()));
        refused(() -> TopicServiceImpl.check(TopicSpec.builder("o").group(" ").build()));
        refused(() ->
                TopicServiceImpl.check(
                        TopicSpec.builder("o").extensions(List.of("a", "a")).build()));
    }

    @Test
    void settingsChanges() {
        TopicServiceImpl.check(TopicEdit.builder("o", 3).retainForever().build());
        TopicServiceImpl.check(TopicEdit.builder("o", 3).segmentBytes(10L).build());
        refused(() -> TopicServiceImpl.check(TopicEdit.builder("o", 3).build()));
        refused(() ->
                TopicServiceImpl.check(TopicEdit.builder("o", 3).confirmReductions(true).build()));
        refused(() ->
                TopicServiceImpl.check(TopicEdit.builder("o", 3).maxMessageBytes(0L).build()));
        refused(() ->
                TopicServiceImpl.check(
                        TopicEdit.builder("o", 3).retention(Duration.ofSeconds(-1)).build()));
    }

    @Test
    void extensionChanges() {
        TopicServiceImpl.check(new ExtensionEdit("o", 1, List.of("a"), List.of("b")));
        refused(() -> TopicServiceImpl.check(new ExtensionEdit("o", 1, List.of(), List.of())));
        refused(() ->
                TopicServiceImpl.check(new ExtensionEdit("o", 1, List.of("a"), List.of("a"))));
        refused(() -> TopicServiceImpl.check(new ExtensionEdit("o", 1, List.of(""), List.of())));
    }
}
