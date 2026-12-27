package dev.cadera.cdrknockout.core;

import dev.cadera.cdrknockout.CdrKnockoutPlugin;
import dev.cadera.cdrknockout.platform.PoseEngine;
import dev.cadera.cdrknockout.util.Messages;
import java.util.*;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real manager and YAML, mocked Paper/plugin boundaries. No live server required. */
class KnockoutIntegrationTest {
    private final YamlConfiguration config = new YamlConfiguration();
    private final Player player = mock(Player.class);
    private final World world = mock(World.class);
    private final KnockoutPersistence store = mock(KnockoutPersistence.class);
    private final CdrKnockoutPlugin plugin = mock(CdrKnockoutPlugin.class);
    private final PluginManager plugins = mock(PluginManager.class);
    private final UUID id = UUID.randomUUID();
    private KnockoutManager manager;

    @BeforeEach void setUp() {
        config.set("knockout.worlds.excluded", List.of("lobby"));
        config.set("stability.persistence.gateway-worlds", List.of("worldrp"));
        config.set("knockout.respect-totem-of-undying", false);
        when(plugin.getConfig()).thenReturn(config);
        Server server = mock(Server.class);
        when(plugin.getServer()).thenReturn(server);
        when(server.getPluginManager()).thenReturn(plugins);
        when(player.getUniqueId()).thenReturn(id);
        when(player.isOnline()).thenReturn(true);
        when(player.getGameMode()).thenReturn(GameMode.SURVIVAL);
        when(player.getWorld()).thenReturn(world);
        when(world.getName()).thenReturn("worldrp");
        when(player.getHealth()).thenReturn(20d);
        when(player.getMaxHealth()).thenReturn(20d);
        when(store.enabled()).thenReturn(true);
        manager = new KnockoutManager(plugin, mock(Messages.class), store, mock(PoseEngine.class));
    }

    private void persisted() {
        when(store.has(id)).thenReturn(true);
        when(store.get(id)).thenReturn(new KnockoutPersistence.StoredSession(id, 1L, Long.MAX_VALUE,
                "worldrp", 9, 70, 21, 0f, 0f, false, false, Map.of(), Set.of(), 0L));
    }

    @Test void whitelistAndExclusionReloadTogether() {
        config.set("knockout.worlds.mode", "whitelist");
        config.set("knockout.worlds.list", List.of("WorldRP", "Lobby"));
        when(world.getName()).thenReturn("arena");
        assertTrue(manager.isWorldEnabled(world));
        manager.onReload();
        assertFalse(manager.isWorldEnabled(world));
        when(world.getName()).thenReturn("worldrp");
        assertTrue(manager.isWorldEnabled(world));
        when(world.getName()).thenReturn("LOBBY");
        assertFalse(manager.isWorldEnabled(world));
    }

    @Test void blacklistAndAllCanBeSwitched() {
        config.set("knockout.worlds.mode", "BLACKLIST");
        config.set("knockout.worlds.list", List.of("WORLDRP"));
        manager.onReload();
        assertFalse(manager.isWorldEnabled(world));
        config.set("knockout.worlds.mode", "ALL");
        manager.onReload();
        assertTrue(manager.isWorldEnabled(world));
        assertFalse(manager.isWorldEnabled(null));
    }

    @Test void lobbyDeathDoesNotConsumeRpSession() {
        persisted();
        when(world.getName()).thenReturn("lobby");
        assertFalse(manager.recoverPlayer(player));
        manager.cleanupExternalDeath(player);
        verify(store, never()).remove(id);
        assertFalse(manager.isExternalCarryAllowed(player));
        verifyNoInteractions(plugins);
    }

    @Test void authUnavailableBlocksCarryAndRecovery() {
        Plugin auth = mock(Plugin.class);
        when(plugins.getPlugin("AuthMe")).thenReturn(auth);
        assertFalse(manager.isExternalCarryAllowed(player));
        persisted();
        assertFalse(manager.recoverPlayer(player));
        verify(store, never()).remove(id);
    }

    @Test void gatewayRestoresAtActualLocationExactlyOnce() {
        assertTrue(manager.isExternalCarryAllowed(player));
        persisted();
        when(player.getLocation()).thenReturn(new Location(world, 45, 80, 33));
        assertTrue(manager.recoverPlayer(player));
        assertFalse(manager.recoverPlayer(player));
        assertEquals(45d, manager.getSession(player).anchor().getX());
        assertFalse(manager.isExternalCarryAllowed(player));
        verify(store, times(1)).flushNow();
        verify(player, never()).teleport(any(Location.class));
    }

    private EntityDamageEvent damage(double value) {
        EntityDamageEvent event = mock(EntityDamageEvent.class);
        when(event.getCause()).thenReturn(EntityDamageEvent.DamageCause.FALL);
        when(event.getFinalDamage()).thenReturn(value);
        return event;
    }

    @Test void absorptionThenLethalThreshold() {
        when(player.getAbsorptionAmount()).thenReturn(4d);
        assertFalse(manager.shouldInterceptLethalDamage(player, damage(23)));
        assertTrue(manager.shouldInterceptLethalDamage(player, damage(24)));
        verify(plugins, times(1)).getPlugin("AuthMe");
    }

    @Test void ignoredCauseAndModeSkipAuth() {
        config.set("knockout.ignored-damage-causes", List.of("fall"));
        manager.onReload();
        assertFalse(manager.shouldInterceptLethalDamage(player, damage(25)));
        config.set("knockout.ignored-damage-causes", List.of());
        config.set("knockout.ignored-gamemodes", List.of("survival"));
        manager.onReload();
        assertFalse(manager.shouldInterceptLethalDamage(player, damage(25)));
        verifyNoInteractions(plugins);
    }

    @Test void hundredPlayersNonlethalHitsSkipHeavyChecks() {
        EntityDamageEvent hit = damage(2);
        for (int i = 0; i < 100; i++) {
            Player target = mock(Player.class);
            when(target.getUniqueId()).thenReturn(UUID.randomUUID());
            when(target.getHealth()).thenReturn(20d);
            for (int n = 0; n < 20; n++) assertFalse(manager.shouldInterceptLethalDamage(target, hit));
            verify(target, never()).getInventory();
            verify(target, never()).getWorld();
        }
        verifyNoInteractions(plugins);
        verify(store, never()).has(any(UUID.class));
    }
}
