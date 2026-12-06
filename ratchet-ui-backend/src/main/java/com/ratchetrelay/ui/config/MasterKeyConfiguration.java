package com.ratchetrelay.ui.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code ratchet.ui.master-key.*}, apart from {@link RatchetUiConfiguration} because {@code
 * ratchet.ui.master-key} is a value there (the key itself).
 *
 * @param source {@code environment} or {@code file} (preset of wizard step 4)
 */
@ConfigurationProperties(RatchetUiConfiguration.PREFIX + ".master-key")
public record MasterKeyConfiguration(String source) {}
