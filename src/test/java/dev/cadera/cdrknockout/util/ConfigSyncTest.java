package dev.cadera.cdrknockout.util;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class ConfigSyncTest {
    @TempDir Path folder;
    private static final Logger LOG = Logger.getLogger("ConfigSyncTest");

    private static YamlConfiguration yaml(String source) throws InvalidConfigurationException {
        YamlConfiguration result = new YamlConfiguration();
        result.loadFromString(source);
        return result;
    }

    private Map<String, YamlConfiguration> defaults() throws InvalidConfigurationException {
        Map<String, YamlConfiguration> values = new LinkedHashMap<>();
        values.put("config.yml", yaml("""
                config-version: 2
                revive:
                  duration-seconds: 8
                  requirements:
                    item:
                      enabled: true
                  display:
                    actionbar:
                      simple: true
                      custom-hud:
                        java-enabled: false
                        allow-unknown-java: false
                knockout:
                  display:
                    chat-enabled: false
                  restrictions:
                    commands:
                      allowed: [msg, revive]
                gameplay:
                  self-revive:
                    enabled: true
                """));
        values.put("messages.yml", yaml("prefix: default\nreload: done\nreload-failed: failed\n"));
        return values;
    }

    private YamlConfiguration read(String name) throws Exception {
        YamlConfiguration result = new YamlConfiguration();
        result.load(folder.resolve(name).toFile());
        return result;
    }

    @Test void preservesCustomValuesAndExactBackupsAndIsIdempotent() throws Exception {
        String old = """
                # custom comment
                config-version: 1
                revive:
                  duration-seconds: 12
                  requirements:
                    item:
                      enabled: false
                  display:
                    actionbar:
                      simple: false
                knockout:
                  restrictions:
                    commands:
                      allowed: []
                gameplay:
                  self-revive:
                    enabled: false
                extension: custom
                """;
        String messages = "prefix: 'custom prefix'\nreload: ''\nextra: custom\n";
        Files.writeString(folder.resolve("config.yml"), old);
        Files.writeString(folder.resolve("messages.yml"), messages);
        Files.writeString(folder.resolve("statistics.yml"), "sentinel");
        ConfigSync.syncFiles(folder, defaults(), LOG);
        YamlConfiguration config = read("config.yml");
        assertEquals(2, config.getInt("config-version"));
        assertEquals(12, config.getInt("revive.duration-seconds"));
        assertFalse(config.getBoolean("revive.requirements.item.enabled"));
        assertFalse(config.getBoolean("revive.display.actionbar.simple"));
        assertTrue(config.contains("revive.display.actionbar.custom-hud.java-enabled"));
        assertFalse(config.getBoolean("revive.display.actionbar.custom-hud.java-enabled"));
        assertEquals(List.of(), config.getStringList("knockout.restrictions.commands.allowed"));
        assertFalse(config.getBoolean("gameplay.self-revive.enabled"));
        assertEquals("custom", config.getString("extension"));
        assertEquals("custom prefix", read("messages.yml").getString("prefix"));
        assertEquals("", read("messages.yml").getString("reload"));
        assertEquals("failed", read("messages.yml").getString("reload-failed"));
        assertEquals("sentinel", Files.readString(folder.resolve("statistics.yml")));
        Path backup;
        try (var paths = Files.list(folder.resolve("config-backups"))) {
            backup = paths.findFirst().orElseThrow();
        }
        assertEquals(old, Files.readString(backup.resolve("config.yml")));
        assertEquals(messages, Files.readString(backup.resolve("messages.yml")));
        byte[] first = Files.readAllBytes(folder.resolve("config.yml"));
        ConfigSync.syncFiles(folder, defaults(), LOG);
        assertArrayEquals(first, Files.readAllBytes(folder.resolve("config.yml")));
        try (var paths = Files.list(folder.resolve("config-backups"))) {
            assertEquals(1, paths.count());
        }
    }

    @Test void newInstallCreatesBothWithoutBackup() throws Exception {
        ConfigSync.syncFiles(folder, defaults(), LOG);
        assertEquals(2, read("config.yml").getInt("config-version"));
        assertEquals("default", read("messages.yml").getString("prefix"));
        assertFalse(Files.exists(folder.resolve("config-backups")));
    }

    @Test void malformedSecondFileDoesNotChangeFirst() throws Exception {
        String old = "config-version: 1\n";
        String broken = "prefix: [unclosed\n";
        Files.writeString(folder.resolve("config.yml"), old);
        Files.writeString(folder.resolve("messages.yml"), broken);
        assertThrows(InvalidConfigurationException.class, () -> ConfigSync.syncFiles(folder, defaults(), LOG));
        assertEquals(old, Files.readString(folder.resolve("config.yml")));
        assertEquals(broken, Files.readString(folder.resolve("messages.yml")));
        assertFalse(Files.exists(folder.resolve("config-backups")));
    }

    @Test void conflictingSectionFailsWithoutWrites() throws Exception {
        String old = "config-version: 1\nrevive: false\n";
        Files.writeString(folder.resolve("config.yml"), old);
        assertThrows(IOException.class, () -> ConfigSync.syncFiles(folder, defaults(), LOG));
        assertEquals(old, Files.readString(folder.resolve("config.yml")));
        assertFalse(Files.exists(folder.resolve("messages.yml")));
    }

    @Test void futureSchemaIsNotDowngraded() throws Exception {
        String old = "config-version: 99\n";
        Files.writeString(folder.resolve("config.yml"), old);
        assertThrows(IOException.class, () -> ConfigSync.syncFiles(folder, defaults(), LOG));
        assertEquals(old, Files.readString(folder.resolve("config.yml")));
    }

    @Test void backupFailurePreventsReplacement() throws Exception {
        String old = "config-version: 1\n";
        Files.writeString(folder.resolve("config.yml"), old);
        Files.writeString(folder.resolve("config-backups"), "not a directory");
        assertThrows(IOException.class, () -> ConfigSync.syncFiles(folder, defaults(), LOG));
        assertEquals(old, Files.readString(folder.resolve("config.yml")));
        assertFalse(Files.exists(folder.resolve("messages.yml")));
    }

    @Test void currentVersionStillReceivesMissingKeys() throws Exception {
        Files.writeString(folder.resolve("config.yml"), "config-version: 2\nrevive:\n  duration-seconds: 0\n");
        ConfigSync.syncFiles(folder, defaults(), LOG);
        assertEquals(0, read("config.yml").getInt("revive.duration-seconds"));
        assertTrue(read("config.yml").contains("revive.display.actionbar.custom-hud.java-enabled"));
    }
}
