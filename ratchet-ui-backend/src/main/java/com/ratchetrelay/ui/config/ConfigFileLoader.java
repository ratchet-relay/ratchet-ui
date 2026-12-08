package com.ratchetrelay.ui.config;

import com.ratchetrelay.ui.RatchetUiApplication;
import com.ratchetrelay.ui.config.impl.ConfigFileImpl;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.system.ApplicationHome;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

/**
 * Reads the {@link ConfigFile} at start, before anything binds: its properties rank below the
 * environment, flags and system properties (a default variable such as {@code RATCHET_UI_DB_URL}
 * still wins) and above {@code application.properties}. Also sets, above everything (not an
 * operator's properties), {@code ratchet.ui.config-file}, where the file is, and {@code
 * ratchet.ui.port-preset}, whether {@code server.port} is set above it. Registered in {@code
 * META-INF/spring.factories}.
 */
public final class ConfigFileLoader implements EnvironmentPostProcessor, Ordered {

  /** The property this sets. */
  public static final String PATH_PROPERTY = RatchetUiConfiguration.PREFIX + ".config-file";

  /**
   * The property this sets: whether {@code server.port} is set above the file, so the TLS step
   * cannot change it.
   */
  public static final String PORT_PRESET_PROPERTY = RatchetUiConfiguration.PREFIX + ".port-preset";

  private static final String ADDITIONAL_LOCATION = "spring.config.additional-location";
  private static final String PORT = "server.port";

  @Override
  public int getOrder() {
    return ConfigDataEnvironmentPostProcessor.ORDER + 1;
  }

  @Override
  public void postProcessEnvironment(
      ConfigurableEnvironment environment, SpringApplication application) {
    Path jarFolder = new ApplicationHome(RatchetUiApplication.class).getDir().toPath();
    Path path = ConfigFileImpl.locate(environment.getProperty(ADDITIONAL_LOCATION), jarFolder);
    MutablePropertySources sources = environment.getPropertySources();
    List<PropertySource<?>> loaded = load(path);
    String below = firstConfigResource(sources);

    for (PropertySource<?> source : loaded) {
      if (below == null) {
        sources.addLast(source);
      } else {
        sources.addBefore(below, source);
      }
    }

    Map<String, Object> set = new HashMap<>();
    set.put(PATH_PROPERTY, path.toString());
    set.put(PORT_PRESET_PROPERTY, Boolean.toString(portSetAbove(sources, loaded)));
    sources.addFirst(new MapPropertySource("ratchetUiConfigFilePath", set));
  }

  private static List<PropertySource<?>> load(Path path) {
    if (!Files.isRegularFile(path)) {
      return List.of();
    }

    try {
      return new YamlPropertySourceLoader()
          .load("ratchetUiConfigFile", new FileSystemResource(path));
    } catch (IOException e) {
      throw new UncheckedIOException(
          "Cannot start: the config file " + path + " cannot be read", e);
    }
  }

  /**
   * Whether {@code server.port} comes from a source above the config file: an environment variable
   * ({@code SERVER_PORT}), a flag or a system property. Then the file's port has no effect.
   */
  private static boolean portSetAbove(
      MutablePropertySources sources, List<PropertySource<?>> file) {
    for (PropertySource<?> source : sources) {
      // Spring's view over every other source, attached on top.
      if (source.getName().equals("configurationProperties")) {
        continue;
      }

      if (file.contains(source) || source.getName().startsWith("Config resource")) {
        return false;
      }

      if (source.containsProperty(PORT)) {
        return true;
      }
    }

    return false;
  }

  private static String firstConfigResource(MutablePropertySources sources) {
    for (PropertySource<?> source : sources) {
      if (source.getName().startsWith("Config resource")) {
        return source.getName();
      }
    }

    return null;
  }
}
