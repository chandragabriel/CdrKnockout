package dev.cadera.cdrknockout.util;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/** Additive, strict and idempotent configuration migration. Never touches player storage. */
public final class ConfigSync {
    private static final String VERSION_KEY = "config-version";

    private ConfigSync() {}

    public static final class SyncException extends IllegalStateException {
        public SyncException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private record Plan(Path file, YamlConfiguration yaml, boolean existed, int added, boolean versionChanged) {
        boolean changed() {
            return !existed || added > 0 || versionChanged;
        }
    }

    public static void sync(JavaPlugin plugin) {
        try {
            Map<String, YamlConfiguration> defaults = new LinkedHashMap<>();
            for (String name : List.of("config.yml", "messages.yml")) {
                try (InputStream input = plugin.getResource(name)) {
                    if (input == null) {
                        throw new IOException("Missing bundled " + name);
                    }
                    YamlConfiguration yaml = new YamlConfiguration();
                    yaml.load(new InputStreamReader(input, StandardCharsets.UTF_8));
                    defaults.put(name, yaml);
                }
            }
            syncFiles(plugin.getDataFolder().toPath(), defaults, plugin.getLogger());
        } catch (IOException | InvalidConfigurationException | RuntimeException exception) {
            plugin.getLogger().severe("CONFIG_SYNC FAILED: " + exception.getMessage());
            throw new SyncException("Configuration sync failed", exception);
        }
    }

    // Preflight BOTH documents before creating backups or writing either file.
    static void syncFiles(Path folder, Map<String, YamlConfiguration> defaults, Logger logger)
            throws IOException, InvalidConfigurationException {
        List<Plan> plans = new ArrayList<>();
        for (Map.Entry<String, YamlConfiguration> entry : defaults.entrySet()) {
            Path file = folder.resolve(entry.getKey());
            boolean existed = Files.exists(file);
            YamlConfiguration yaml = new YamlConfiguration();
            if (existed) {
                yaml.load(file.toFile()); // strict; do not use loadConfiguration (which swallows errors)
            }
            boolean advanceVersion = false;
            if (entry.getKey().equals("config.yml")) {
                int latest = entry.getValue().getInt(VERSION_KEY);
                if (latest <= 0) {
                    throw new IOException("Invalid bundled config-version");
                }
                Object previous = yaml.get(VERSION_KEY);
                if (previous != null && (!(previous instanceof Integer version)
                        || version < 1 || version > latest)) {
                    throw new IOException("Unsupported config-version: " + previous);
                }
                advanceVersion = previous instanceof Integer version && version < latest;
            }
            int added = merge(yaml, entry.getValue(), entry.getKey());
            if (advanceVersion) {
                yaml.set(VERSION_KEY, entry.getValue().getInt(VERSION_KEY));
            }
            plans.add(new Plan(file, yaml, existed, added, advanceVersion));
        }

        List<Plan> changed = plans.stream().filter(Plan::changed).toList();
        if (changed.isEmpty()) {
            logger.info("CONFIG_SYNC UP_TO_DATE");
            return;
        }

        // Preserve the exact original bytes of every changed existing file first.
        Path backup = null;
        if (changed.stream().anyMatch(Plan::existed)) {
            Path root = folder.resolve("config-backups");
            Files.createDirectories(root);
            backup = Files.createTempDirectory(root, "migration-");
            for (Plan plan : changed) {
                if (plan.existed()) {
                    Files.copy(plan.file(), backup.resolve(plan.file().getFileName()));
                }
            }
            logger.info("CONFIG_SYNC BACKUP: " + backup.toAbsolutePath());
        }

        Files.createDirectories(folder);
        for (Plan plan : changed) {
            if (!AtomicYamlStorage.save(plan.yaml(), plan.file().toFile(), logger)) {
                throw new IOException("Could not save " + plan.file().getFileName()
                        + "; backup=" + backup);
            }
            logger.info("CONFIG_SYNC " + (plan.existed() ? "MIGRATED" : "CREATED")
                    + " file=" + plan.file().getFileName() + " added=" + plan.added()
                    + " version-updated=" + plan.versionChanged());
        }
    }

    // Lists are leaf values; never merge individual list elements or replace a configured value.
    static int merge(ConfigurationSection current, ConfigurationSection defaults, String path)
            throws IOException {
        int added = 0;
        for (Map.Entry<String, Object> entry : defaults.getValues(false).entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            Object existing = current.get(key);
            if (value instanceof ConfigurationSection section) {
                ConfigurationSection target;
                if (existing == null) {
                    target = current.createSection(key);
                    copyComments(current, defaults, key);
                    added++;
                } else if (existing instanceof ConfigurationSection existingSection) {
                    target = existingSection;
                } else {
                    throw new IOException("Expected YAML section at " + path + "." + key);
                }
                added += merge(target, section, path + "." + key);
            } else if (existing == null) {
                current.set(key, value);
                copyComments(current, defaults, key);
                added++;
            } else if (existing instanceof ConfigurationSection) {
                throw new IOException("Expected YAML value at " + path + "." + key);
            }
        }
        return added;
    }

    private static void copyComments(ConfigurationSection current, ConfigurationSection defaults, String key) {
        current.setComments(key, defaults.getComments(key));
        current.setInlineComments(key, defaults.getInlineComments(key));
    }
}
