package com.ratchetrelay.ui.config.impl;

import com.ratchetrelay.ui.config.ConfigFile;
import com.ratchetrelay.ui.model.setup.NotWritten;
import com.ratchetrelay.ui.model.setup.PlainSetting;
import com.ratchetrelay.ui.model.setup.VariableSetting;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.FileSystemResource;

/** The {@link ConfigFile} on disk, its names also in memory. */
public final class ConfigFileImpl implements ConfigFile {

  private static final Logger LOG = LoggerFactory.getLogger(ConfigFileImpl.class);

  /** A placeholder the wizard writes: the variable, an empty default. */
  private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_]*):}");

  private static final String HEADER =
      """
      # Written by Ratchet UI's setup wizard, which rewrites it whole. It holds the names of the
      # environment variables that hold the TLS certificate and key, the database and the master
      # key, never their values: set those variables before the UI starts. Beside them, two plain
      # settings: whether this app serves HTTPS itself, and its port. Keep this file beside the jar,
      # or in the folder SPRING_CONFIG_ADDITIONAL_LOCATION names (a Kubernetes ConfigMap mounted
      # there).
      """;

  private final Path path;
  private final ReentrantLock lock = new ReentrantLock();
  private final Map<VariableSetting, String> variables = new EnumMap<>(VariableSetting.class);
  private final Map<PlainSetting, String> values = new EnumMap<>(PlainSetting.class);

  private volatile NotWritten notWritten;

  /**
   * Reads the file when it exists.
   *
   * @param path where it is read and written
   * @throws IllegalStateException when it exists but cannot be read
   */
  public ConfigFileImpl(Path path) {
    this.path = path;
    Contents contents = read(path);
    variables.putAll(contents.variables());
    values.putAll(contents.values());
  }

  /**
   * Where the file is: the first folder in {@code spring.config.additional-location} (a location
   * that names a file gives its folder), else the jar's folder.
   *
   * @param additionalLocation the property's value, or null
   * @param jarFolder the jar's folder
   * @return the file's path
   */
  public static Path locate(String additionalLocation, Path jarFolder) {
    if (additionalLocation != null) {
      for (String entry : additionalLocation.split(",")) {
        Path folder = folder(entry.strip());

        if (folder != null) {
          return folder.resolve(NAME).toAbsolutePath().normalize();
        }
      }
    }

    return jarFolder.resolve(NAME).toAbsolutePath().normalize();
  }

  @Override
  public Path path() {
    return path;
  }

  @Override
  public Optional<String> variable(VariableSetting setting) {
    lock.lock();

    try {
      return Optional.ofNullable(variables.get(setting));
    } finally {
      lock.unlock();
    }
  }

  @Override
  public Optional<String> value(PlainSetting setting) {
    lock.lock();

    try {
      return Optional.ofNullable(values.get(setting));
    } finally {
      lock.unlock();
    }
  }

  @Override
  public Optional<NotWritten> update(
      Map<VariableSetting, String> named, Map<PlainSetting, String> plain) {
    lock.lock();

    try {
      variables.putAll(named);
      values.putAll(plain);
      notWritten = write();
      return Optional.ofNullable(notWritten);
    } finally {
      lock.unlock();
    }
  }

  @Override
  public boolean deployed() {
    lock.lock();

    try {
      Contents onDisk = read(path);
      return onDisk.variables().equals(variables) && onDisk.values().equals(values);
    } catch (UncheckedIOException | IllegalStateException e) {
      LOG.warn("The config file {} cannot be read back: {}", path, e.getMessage());
      return false;
    } finally {
      lock.unlock();
    }
  }

  @Override
  public Optional<NotWritten> notWritten() {
    return Optional.ofNullable(notWritten);
  }

  @Override
  public String text() {
    lock.lock();

    try {
      return render(variables, values);
    } finally {
      lock.unlock();
    }
  }

  /**
   * The file's text: nested YAML, the variables in their settings' order, then the plain values.
   *
   * @param variables the settings and their variables
   * @param values the plain settings and their values
   * @return the text
   */
  static String render(Map<VariableSetting, String> variables, Map<PlainSetting, String> values) {
    Map<String, Object> tree = new LinkedHashMap<>();

    for (Map.Entry<VariableSetting, String> e : new EnumMap<>(variables).entrySet()) {
      put(tree, e.getKey().property(), "\"${" + e.getValue() + ":}\"");
    }

    for (Map.Entry<PlainSetting, String> e : new EnumMap<>(values).entrySet()) {
      put(tree, e.getKey().property(), e.getValue());
    }

    StringBuilder out = new StringBuilder(HEADER);
    append(out, tree, 0);
    return out.toString();
  }

  @SuppressWarnings("unchecked")
  private static void put(Map<String, Object> tree, String property, String value) {
    String[] parts = property.split("\\.");
    Map<String, Object> node = tree;

    for (int i = 0; i < parts.length - 1; i++) {
      node = (Map<String, Object>) node.computeIfAbsent(parts[i], k -> new LinkedHashMap<>());
    }

    node.put(parts[parts.length - 1], value);
  }

  @SuppressWarnings("unchecked")
  private static void append(StringBuilder out, Map<String, Object> node, int depth) {
    for (Map.Entry<String, Object> e : node.entrySet()) {
      out.append("  ".repeat(depth)).append(e.getKey()).append(':');

      if (e.getValue() instanceof Map<?, ?> child) {
        out.append('\n');
        append(out, (Map<String, Object>) child, depth + 1);
      } else {
        out.append(' ').append(e.getValue()).append('\n');
      }
    }
  }

  private NotWritten write() {
    Path folder = path.getParent();

    if (folder == null || !Files.isDirectory(folder)) {
      LOG.warn("The config file cannot be written: the folder {} does not exist", folder);
      return NotWritten.NO_FOLDER;
    }

    try {
      Path temporary = Files.createTempFile(folder, ".ratchet-ui-", ".yml");

      try {
        permissions(temporary);
        Files.writeString(temporary, render(variables, values), StandardCharsets.UTF_8);
        Files.move(
            temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } finally {
        Files.deleteIfExists(temporary);
      }

      LOG.info("Config file written: {}", path);
      return null;
    } catch (IOException e) {
      String why = e instanceof FileSystemException fs ? fs.getReason() : e.getMessage();
      LOG.warn(
          "The config file {} cannot be written ({}): the wizard shows it to deploy", path, why);
      return NotWritten.READ_ONLY;
    }
  }

  private static void permissions(Path file) throws IOException {
    try {
      Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r-----"));
    } catch (UnsupportedOperationException e) {
      // Not a POSIX file system: its own defaults stand.
    }
  }

  private static Contents read(Path path) {
    Map<VariableSetting, String> found = new EnumMap<>(VariableSetting.class);
    Map<PlainSetting, String> plain = new EnumMap<>(PlainSetting.class);

    if (!Files.isRegularFile(path)) {
      return new Contents(found, plain);
    }

    List<PropertySource<?>> sources;

    try {
      sources = new YamlPropertySourceLoader().load(NAME, new FileSystemResource(path));
    } catch (IOException e) {
      throw new UncheckedIOException("cannot read the config file " + path, e);
    }

    for (PropertySource<?> source : sources) {
      for (VariableSetting setting : VariableSetting.values()) {
        Object value = source.getProperty(setting.property());
        Matcher m = PLACEHOLDER.matcher(value == null ? "" : value.toString().strip());

        if (m.matches()) {
          found.put(setting, m.group(1));
        }
      }

      for (PlainSetting setting : PlainSetting.values()) {
        Object value = source.getProperty(setting.property());

        if (value != null) {
          plain.put(setting, value.toString().strip());
        }
      }
    }

    return new Contents(found, plain);
  }

  private static Path folder(String entry) {
    String location = entry.startsWith("optional:") ? entry.substring("optional:".length()) : entry;

    if (location.startsWith("file:")) {
      location = location.substring("file:".length());
    } else if (location.contains(":") && !location.matches("([A-Za-z]:)?[/\\\\].*")) {
      // classpath:, configtree: and the like hold no folder to write to.
      return null;
    }

    if (location.isEmpty()) {
      return null;
    }

    Path p = Path.of(location);
    return location.endsWith("/") || Files.isDirectory(p) ? p : p.getParent();
  }

  /** What a file holds. */
  private static final class Contents {

    private final Map<VariableSetting, String> variables;
    private final Map<PlainSetting, String> values;

    Contents(Map<VariableSetting, String> variables, Map<PlainSetting, String> values) {
      this.variables = variables;
      this.values = values;
    }

    Map<VariableSetting, String> variables() {
      return variables;
    }

    Map<PlainSetting, String> values() {
      return values;
    }
  }
}
