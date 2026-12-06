package com.ratchetrelay.ui.dto.node;

/**
 * After a setting change.
 *
 * @param restartRequired whether the nodes need a restart to use it
 */
public record ClusterSettingResponse(boolean restartRequired) {}
