package com.ratchetrelay.ui.dto.topic;

import java.util.List;

/**
 * An extension change.
 *
 * @param extensionVersion the topic's extension version the user read
 * @param enable extensions to enable
 * @param disable extensions to disable
 */
public record TopicExtensionRequest(
        Long extensionVersion, List<String> enable, List<String> disable) {}
