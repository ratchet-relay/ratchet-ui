package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.config.impl.ConfigFileImpl;
import com.ratchetrelay.ui.exception.ConfigFileException;
import com.ratchetrelay.ui.model.setup.PublicUrl;
import com.ratchetrelay.ui.model.setup.VariableSetting;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Checks the operator's {@link ConfigFile} at start, once Spring loaded it from {@code
 * SPRING_CONFIG_ADDITIONAL_LOCATION} and before anything binds. It must name one file holding the
 * public URL ({@code https://}, unless {@code RATCHET_UI_PLAIN_HTTP}) and, for each {@link
 * VariableSetting} (the TLS ones aside on plain HTTP), exactly a placeholder naming an environment
 * variable that holds something. Any problem stops the start ({@link ConfigFileException}). Sets
 * {@code ratchet.ui.config-file}, where the file is, above everything. Registered in {@code
 * META-INF/spring.factories}.
 */
public final class ConfigFileLoader implements EnvironmentPostProcessor, Ordered {

  /** The property this sets. */
  public static final String PATH_PROPERTY = RatchetUiConfiguration.PREFIX + ".config-file";

  private static final String ADDITIONAL_LOCATION = "spring.config.additional-location";
  private static final String PLAIN_HTTP = RatchetUiConfiguration.PREFIX + ".plain-http";
  private static final String PUBLIC_URL = RatchetUiConfiguration.PREFIX + ".public-url";

  @Override
  public int getOrder() {
    return ConfigDataEnvironmentPostProcessor.ORDER + 1;
  }

  @Override
  public void postProcessEnvironment(
      ConfigurableEnvironment environment, SpringApplication application) {
    Path path = ConfigFileImpl.locate(environment.getProperty(ADDITIONAL_LOCATION));
    Map<String, String> written = ConfigFileImpl.read(path);
    boolean plainHttp = Boolean.parseBoolean(environment.getProperty(PLAIN_HTTP));
    List<String> problems = new ArrayList<>();

    for (VariableSetting s : VariableSetting.values()) {
      if (!s.tls() || !plainHttp) {
        variableProblem(s, written.get(s.property()), environment).ifPresent(problems::add);
      }
    }

    publicUrlProblem(written.get(PUBLIC_URL), environment.getProperty(PUBLIC_URL), plainHttp)
        .ifPresent(problems::add);

    if (!problems.isEmpty()) {
      throw new ConfigFileException(
          "The config file " + path + " cannot be used: " + String.join("; ", problems));
    }

    environment
        .getPropertySources()
        .addFirst(
            new MapPropertySource(
                "ratchetUiConfigFilePath", Map.of(PATH_PROPERTY, path.toString())));
  }

  /** What is wrong with a variable setting: missing, not a placeholder, or its variable unset. */
  private static Optional<String> variableProblem(
      VariableSetting setting, String text, ConfigurableEnvironment environment) {
    String example = "${" + setting.defaultVariable() + "}";

    if (text == null) {
      return Optional.of(setting.property() + " is missing (such as " + example + ")");
    }

    Optional<String> variable = ConfigFileImpl.variable(text);

    if (variable.isEmpty()) {
      return Optional.of(
          setting.property()
              + " must name an environment variable, such as "
              + example
              + ", never hold a value");
    }

    String value = environment.getProperty(variable.get());

    if (value == null || value.isBlank()) {
      return Optional.of(
          "the variable " + variable.get() + " (" + setting.property() + ") holds nothing");
    }

    return Optional.empty();
  }

  /** What is wrong with the public URL: missing, not https, or not a URL. */
  private static Optional<String> publicUrlProblem(
      String written, String inForce, boolean plainHttp) {
    if (written == null || inForce == null || inForce.isBlank()) {
      return Optional.of(PUBLIC_URL + " is missing (such as https://ratchet.example.com)");
    }

    if (!plainHttp && !inForce.strip().startsWith("https://")) {
      return Optional.of(PUBLIC_URL + " must start with https://");
    }

    try {
      PublicUrl.parse(inForce);
      return Optional.empty();
    } catch (RuntimeException e) {
      return Optional.of(PUBLIC_URL + ": " + e.getMessage());
    }
  }
}
