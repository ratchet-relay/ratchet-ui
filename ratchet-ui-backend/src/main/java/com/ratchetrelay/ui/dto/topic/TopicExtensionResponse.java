package com.ratchetrelay.ui.dto.topic;

/**
 * What an extension change does or did.
 *
 * @param dryRun whether nothing changed
 * @param extensionVersion the version after the change
 * @param added how many it enables
 * @param removed how many it disables
 * @param enabledCount how many are enabled after it
 */
public record TopicExtensionResponse(
        boolean dryRun, long extensionVersion, long added, long removed, long enabledCount) {}
