package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.ui.config.ConfigFile;
import com.ratchetrelay.ui.exception.ConfigFileException;
import com.ratchetrelay.ui.model.setup.VariableSetting;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

/** The {@link ConfigFile} on disk, read once at start. */
public final class ConfigFileImpl implements ConfigFile {

  /** A setting's value: exactly a placeholder naming a variable, no default. */
  private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_]*)}");

  private final Path path;
  private final Map<VariableSetting, String> variables = new EnumMap<>(VariableSetting.class);

  /**
   * @param path the file, checked at start
   */
  public ConfigFileImpl(Path path) {
    this.path = path;
    Map<String, String> raw = read(path);

    for (VariableSetting s : VariableSetting.values()) {
      variable(raw.get(s.property())).ifPresent(v -> variables.put(s, v));
    }
  }

  /**
   * The file {@code spring.config.additional-location} names: one location, a file (with or without
   * {@code file:} or {@code optional:}).
   *
   * @param additionalLocation the property's value, or null
   * @return the file's path
   * @throws ConfigFileException when it names none, a folder, or several locations
   */
  public static Path locate(String additionalLocation) {
    if (additionalLocation == null || additionalLocation.isBlank()) {
      throw new ConfigFileException(
          "SPRING_CONFIG_ADDITIONAL_LOCATION is not set: set it to the path of the config file"
              + " (ratchet-ui.yml, from the template ratchet-ui.example.yml)");
    }

    String entry = additionalLocation.strip();

    if (entry.contains(",")) {
      throw new ConfigFileException(
          "SPRING_CONFIG_ADDITIONAL_LOCATION names several locations: give the config file only");
    }

    entry = strip(strip(entry, "optional:"), "file:");

    if (entry.endsWith("/")) {
      throw new ConfigFileException(
          "SPRING_CONFIG_ADDITIONAL_LOCATION names a folder ("
              + entry
              + "): give the config file itself, such as "
              + entry
              + NAME);
    }

    return Path.of(entry).toAbsolutePath().normalize();
  }

  /**
   * The file's properties as written: placeholders not resolved.
   *
   * @param path the file
   * @return each property and its text
   * @throws ConfigFileException when it is missing or cannot be read
   */
  public static Map<String, String> read(Path path) {
    if (!Files.isRegularFile(path)) {
      throw new ConfigFileException(
          "the config file "
              + path
              + " (SPRING_CONFIG_ADDITIONAL_LOCATION) is not there: write it from the template"
              + " ratchet-ui.example.yml");
    }

    List<PropertySource<?>> sources;

    try {
      sources = new YamlPropertySourceLoader().load(NAME, new FileSystemResource(path));
    } catch (IOException | RuntimeException e) {
      throw new ConfigFileException(
          "the config file " + path + " cannot be read: " + e.getMessage(), e);
    }

    Map<String, String> found = new LinkedHashMap<>();

    for (PropertySource<?> source : sources) {
      if (source instanceof EnumerablePropertySource<?> e) {
        for (String name : e.getPropertyNames()) {
          Object value = e.getProperty(name);
          found.putIfAbsent(name, value == null ? null : value.toString());
        }
      }
    }

    return found;
  }

  /**
   * The variable a setting's text names.
   *
   * @param text the text, or null
   * @return the variable, empty when the text is not exactly a placeholder
   */
  public static Optional<String> variable(String text) {
    if (text == null) {
      return Optional.empty();
    }

    Matcher m = PLACEHOLDER.matcher(text.strip());
    return m.matches() ? Optional.of(m.group(1)) : Optional.empty();
  }

  @Override
  public Path path() {
    return path;
  }

  @Override
  public Optional<String> variable(VariableSetting setting) {
    return Optional.ofNullable(variables.get(setting));
  }

  private static String strip(String text, String prefix) {
    return text.startsWith(prefix) ? text.substring(prefix.length()) : text;
  }
}
