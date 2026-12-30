/*
 * Sonar Extended additions, licensed under GPL-3.0-or-later.
 */
package xyz.jonesdev.sonar.velocity.extended;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;
import org.simpleyaml.configuration.implementation.snakeyaml.lib.LoaderOptions;
import org.simpleyaml.configuration.implementation.snakeyaml.lib.Yaml;
import org.simpleyaml.configuration.implementation.snakeyaml.lib.constructor.SafeConstructor;
import org.simpleyaml.configuration.implementation.snakeyaml.lib.nodes.MappingNode;
import org.simpleyaml.configuration.implementation.snakeyaml.lib.nodes.Node;
import org.simpleyaml.configuration.implementation.snakeyaml.lib.nodes.ScalarNode;
import org.simpleyaml.configuration.implementation.snakeyaml.lib.nodes.SequenceNode;

public record ExtendedSettings(boolean whitelistEnabled, boolean allowOfflineMode,
                               Set<String> names, List<String> defaultBackends,
                               Map<String, List<String>> hostBackends) {
  public static final String DEFAULT_FILE = """
    # Sonar Extended / Velocity. Reload with /sonarext reload.
    # List of trusted Java nicknames is in whitelist.yml.
    whitelist.enabled=true
    # Unsafe: offline-mode names can be impersonated. Only enable on a trusted network.
    whitelist.allow-offline-mode=false

    # Optional initial backend routing after normal Velocity authentication.
    # Empty means use velocity.toml (forced-hosts / try).
    route.default=
    # Example: route.host.play.example.org=lobby,survival
    # Lists are ordered; unregistered servers are skipped.
    # Put fallback servers in velocity.toml try / forced-hosts for connection failures.
    """;

  public static ExtendedSettings empty() {
    return new ExtendedSettings(false, false, Set.of(), List.of(), Map.of());
  }

  public static ExtendedSettings load(Path file) throws IOException {
    Files.createDirectories(file.getParent());
    if (Files.notExists(file)) {
      try {
        Files.writeString(file, DEFAULT_FILE, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
      } catch (java.nio.file.FileAlreadyExistsException ignored) {
        // Another initializer created the same file.
      }
    }
    Properties props = new Properties();
    try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
      props.load(reader);
    }
    final Path whitelist = file.resolveSibling("whitelist.yml");
    final Path migrated = file.resolveSibling(".whitelist-yaml-initialized");
    if (Files.notExists(whitelist)) {
      // Migrate old extended.1 values exactly once. Never resurrect removed names
      // when a separate whitelist already exists, including an explicit empty list.
      List<String> legacy = Files.notExists(migrated)
        ? csv(props.getProperty("whitelist.names", "")) : List.of();
      for (String name : legacy) validateName(name);
      StringBuilder yaml = new StringBuilder("# Sonar Extended: exact Java nicknames, case-insensitive.\n");
      if (legacy.isEmpty()) yaml.append("names: []\n");
      else {
        yaml.append("names:\n");
        for (String name : legacy) yaml.append("  - '").append(name).append("'\n");
      }
      try {
        Files.writeString(whitelist, yaml, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
      } catch (java.nio.file.FileAlreadyExistsException ignored) {
        // Another initializer created the same file.
      }
    }
    ExtendedSettings settings = parse(props, loadWhitelist(whitelist));
    if (Files.notExists(migrated)) {
      try {
        Files.writeString(migrated, "initialized\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
      } catch (java.nio.file.FileAlreadyExistsException ignored) {
        // Already initialized.
      }
    }
    return settings;
  }

  // Parse YAML as a node tree, not constructed objects; nickname scalars retain
  // their literal spelling even for names like 123, On, and True.
  static List<String> loadWhitelist(Path file) throws IOException {
    LoaderOptions options = new LoaderOptions();
    options.setAllowDuplicateKeys(false);
    options.setMaxAliasesForCollections(0);
    options.setNestingDepthLimit(8);
    options.setCodePointLimit(1_000_000);
    // Explicit loading options must reach the composer as well as constructor.
    var dumper = new org.simpleyaml.configuration.implementation.snakeyaml.lib.DumperOptions();
    var representer = new org.simpleyaml.configuration.implementation.snakeyaml.lib.representer.Representer(dumper);
    Yaml yaml = new Yaml(new SafeConstructor(options), representer, dumper, options);
    Node root;
    try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
      root = yaml.compose(reader);
    }
    if (!(root instanceof MappingNode mapping) || mapping.getValue().size() != 1
      || !(mapping.getValue().get(0).getKeyNode() instanceof ScalarNode key)
      || !key.getValue().equals("names")
      || !(mapping.getValue().get(0).getValueNode() instanceof SequenceNode list)) {
      throw new IllegalArgumentException("whitelist.yml must contain a names: YAML list (names: [] for empty).");
    }
    List<String> names = new ArrayList<>();
    for (Node node : list.getValue()) {
      if (!(node instanceof ScalarNode scalar)) {
        throw new IllegalArgumentException("whitelist.yml: every nickname must be a scalar.");
      }
      String name = scalar.getValue();
      validateName(name);
      names.add(name);
    }
    return List.copyOf(names);
  }

  private static void validateName(String name) {
    if (!name.matches("[A-Za-z0-9_]{1,16}")) {
      throw new IllegalArgumentException("Invalid whitelist nickname: " + name);
    }
  }

  public static ExtendedSettings parse(Properties p, Collection<String> whitelist) {
    Set<String> names = new HashSet<>();
    for (String name : whitelist) {
      validateName(name);
      names.add(name.toLowerCase(Locale.ROOT));
    }
    Map<String, List<String>> hosts = new HashMap<>();
    for (String k : p.stringPropertyNames()) {
      if (k.startsWith("route.host.")) {
        String host = normalizeHost(k.substring("route.host.".length()));
        if (host.isEmpty()) throw new IllegalArgumentException("Empty route host");
        if (hosts.putIfAbsent(host, csv(p.getProperty(k))) != null) {
          throw new IllegalArgumentException("Duplicate normalized route host: " + host);
        }
      }
    }
    return new ExtendedSettings(bool(p, "whitelist.enabled", true),
      bool(p, "whitelist.allow-offline-mode", false), Set.copyOf(names),
      csv(p.getProperty("route.default", "")), Map.copyOf(hosts));
  }

  private static boolean bool(Properties p, String key, boolean def) {
    String value = p.getProperty(key, String.valueOf(def)).trim();
    if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
      throw new IllegalArgumentException("Expected true/false: " + key);
    }
    return Boolean.parseBoolean(value);
  }

  private static List<String> csv(String value) {
    return Arrays.stream(value.split(",")).map(String::trim).filter(s -> !s.isEmpty()).distinct().toList();
  }

  public boolean bypass(String username, boolean onlineMode) {
    return whitelistEnabled && (onlineMode || allowOfflineMode) &&
      username != null && names.contains(username.toLowerCase(Locale.ROOT));
  }

  public List<String> backends(String hostname) {
    if (hostname == null) return defaultBackends;
    return hostBackends.getOrDefault(normalizeHost(hostname), defaultBackends);
  }

  static String normalizeHost(String hostname) {
    String normalized = hostname.trim().toLowerCase(Locale.ROOT);
    return normalized.endsWith(".") ? normalized.substring(0, normalized.length() - 1) : normalized;
  }
}
