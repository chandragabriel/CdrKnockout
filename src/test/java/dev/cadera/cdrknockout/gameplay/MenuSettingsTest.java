package dev.cadera.cdrknockout.gameplay;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MenuSettingsTest {
    private final YamlConfiguration config = new YamlConfiguration();
    private static final String WORLDS = "knockout.worlds.";

    @Test void allPreservesOtherExclusions() {
        config.set(WORLDS+"excluded",List.of("lobby","hub"));
        MenuSettings.world(config,"LOBBY",true);
        assertEquals(List.of("hub"),config.getStringList(WORLDS+"excluded"));
        MenuSettings.world(config,"lobby",false);
        assertEquals(List.of("hub","lobby"),config.getStringList(WORLDS+"excluded"));
    }

    @Test void whitelistHonoursExplicitExclusions() {
        config.set(WORLDS+"mode","whitelist");
        config.set(WORLDS+"list",List.of("WorldRP","arena"));
        config.set(WORLDS+"excluded",List.of("worldrp","hub"));
        MenuSettings.world(config,"worldrp",true);
        assertEquals(List.of("arena","worldrp"),config.getStringList(WORLDS+"list"));
        assertEquals(List.of("hub"),config.getStringList(WORLDS+"excluded"));
        MenuSettings.world(config,"worldrp",false);
        assertEquals(List.of("arena"),config.getStringList(WORLDS+"list"));
    }

    @Test void blacklistDoesNotDuplicateCaseVariants() {
        config.set(WORLDS+"mode","BLACKLIST");
        config.set(WORLDS+"list",List.of("hub","Lobby"));
        MenuSettings.world(config,"lobby",false);
        assertEquals(List.of("hub","lobby"),config.getStringList(WORLDS+"list"));
        MenuSettings.world(config,"lobby",true);
        assertEquals(List.of("hub"),config.getStringList(WORLDS+"list"));
    }

    @Test void rejectsInvalidMode() {
        config.set(WORLDS+"mode","invalid");
        assertThrows(IllegalArgumentException.class, () -> MenuSettings.world(config,"hub",true));
    }

    @Test void durationClamped() {
        config.set(MenuSettings.DURATION,5);
        MenuSettings.duration(config,-30);
        assertEquals(1,config.getInt(MenuSettings.DURATION));
        config.set(MenuSettings.DURATION,86400);
        MenuSettings.duration(config,30);
        assertEquals(86400,config.getInt(MenuSettings.DURATION));
    }

    @Test void paginationKeepsBorderFree() {
        Set<Integer> used = new HashSet<>();
        for (int i=0;i<28;i++) {
            int slot = MenuSettings.slot(i);
            assertTrue(slot>=10 && slot<=43 && slot%9!=0 && slot%9!=8 && used.add(slot));
        }
        assertEquals(0,MenuSettings.lastPage(0));
        assertEquals(0,MenuSettings.lastPage(28));
        assertEquals(1,MenuSettings.lastPage(29));
        assertEquals(3,MenuSettings.lastPage(100));
    }

    @Test void ignoresBottomInventoryRepeatedAndForeignClicks() {
        assertTrue(MenuSettings.validClick(true,false,true,22));
        assertFalse(MenuSettings.validClick(true,true,true,22));
        assertFalse(MenuSettings.validClick(false,false,true,22));
        assertFalse(MenuSettings.validClick(true,false,false,22));
        assertFalse(MenuSettings.validClick(true,false,true,-999));
        assertFalse(MenuSettings.validClick(true,false,true,54));
    }

    private YamlConfiguration defaults() throws Exception {
        var yaml = new YamlConfiguration();
        try (var in = getClass().getResourceAsStream("/config.yml")) {
            yaml.load(new InputStreamReader(Objects.requireNonNull(in),StandardCharsets.UTF_8));
        }
        return yaml;
    }

    @Test void switchesAreBundledBooleans() throws Exception {
        var yaml = defaults();
        for (var f : MenuSettings.FEATURES) assertTrue(yaml.isBoolean(f.path()),f.path());
    }

    @Test void staleSettingsRejected() throws Exception {
        var disk = defaults();
        var live = defaults();
        assertTrue(MenuSettings.matches(disk,live));
        disk.set("carry.enabled",false);
        assertFalse(MenuSettings.matches(disk,live));
        disk = defaults();
        disk.set(WORLDS+"excluded",List.of("hub"));
        assertFalse(MenuSettings.matches(disk,live));
    }
}
