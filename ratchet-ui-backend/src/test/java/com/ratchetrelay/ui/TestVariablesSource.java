package com.ratchetrelay.ui;

import com.ratchetrelay.ui.config.EnvironmentVariables;
import java.util.Optional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;

/**
 * The environment variables of a test run: its properties stand for them (a test cannot set the
 * process's environment), so {@code --ASBASDFASD=...} both resolves the config file's placeholder
 * {@code ${ASBASDFASD:}} at start and is what a step reads by name. Given to Spring as a source by
 * {@link RunningUi}; deliberately not a {@code @Configuration}, so component scanning skips it.
 */
public final class TestVariablesSource {

  @Bean
  @Primary
  EnvironmentVariables testEnvironmentVariables(Environment environment) {
    return name -> {
      String value = environment.getProperty(name);
      return value == null || value.isBlank() ? Optional.empty() : Optional.of(value);
    };
  }
}
