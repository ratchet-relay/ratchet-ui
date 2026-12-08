package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.exception.ConfigFileException;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/**
 * Prints why the start stopped on the config file or the TLS certificate, without a stack trace.
 * Registered in {@code META-INF/spring.factories}.
 */
public final class ConfigFileFailureAnalyzer extends AbstractFailureAnalyzer<ConfigFileException> {

  @Override
  protected FailureAnalysis analyze(Throwable rootFailure, ConfigFileException cause) {
    return new FailureAnalysis(
        cause.getMessage(),
        "Fix the config file or the environment variables it names, then start again.",
        cause);
  }
}
