package com.ratchetrelay.ui.dto.topic;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * An extension change.
 *
 * @param extensionVersion the topic's extension version the user read
 * @param enable extensions to enable
 * @param disable extensions to disable
 */
public record TopicExtensionRequest(
    Long extensionVersion, @Nullable List<String> enable, @Nullable List<String> disable) {}
