package dev.cadera.cdrknockout.core;

import dev.cadera.cdrknockout.CdrKnockoutPlugin;
import dev.cadera.cdrknockout.platform.PoseEngine;
import dev.cadera.cdrknockout.util.Messages;
import java.util.*;
import dev.cadera.cdrknockout.listener.KnockoutListener;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.scheduler.BukkitScheduler;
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

    private BukkitScheduler scheduler(Deque<Runnable> tasks) {
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(plugin.getServer().getScheduler()).thenReturn(scheduler);
        when(plugin.getServer().getPlayer(id)).thenReturn(player);
        when(scheduler.runTask(eq(plugin), any(Runnable.class))).thenAnswer(call -> {
            tasks.addLast(call.getArgument(1));
            return null;
        });
        return scheduler;
    }

    private void enableAuthFixture() {
        Plugin auth = mock(Plugin.class);
        when(auth.isEnabled()).thenReturn(true);
        when(plugins.getPlugin("AuthMe")).thenReturn(auth);
    }

    @Test void loginInLobbyThenRtpRecoversOnceAtFinalDestination() {
        Deque<Runnable> tasks = new ArrayDeque<>();
        scheduler(tasks);
        enableAuthFixture();
        persisted();
        when(world.getName()).thenReturn("lobby");
        assertFalse(manager.recoverPlayer(player));
        when(player.hasPermission("fixture.authenticated")).thenReturn(true);
        assertFalse(manager.recoverPlayer(player));
        when(world.getName()).thenReturn("worldrp");
        manager.handleUnexpectedWorldChange(player);
        manager.handleUnexpectedWorldChange(player);
        when(player.getLocation()).thenReturn(new Location(world, 81, 75, -42));
        assertEquals(2, tasks.size());
        tasks.removeFirst().run();
        tasks.removeFirst().run();
        assertEquals(-42d, manager.getSession(player).anchor().getZ());
        verify(store, times(1)).flushNow();
        verify(player, never()).teleport(any(Location.class));
    }

    @Test void pendingAuthRetriesAfterTwentyTicksWithoutWorldSwitch() {
        BukkitScheduler scheduler = scheduler(new ArrayDeque<>());
        var ticker = org.mockito.ArgumentCaptor.forClass(Runnable.class);
        enableAuthFixture();
        persisted();
        when(player.getLocation()).thenReturn(new Location(world, 13, 71, -3));
        manager.start();
        verify(scheduler).runTaskTimer(eq(plugin), ticker.capture(), eq(1L), eq(5L));
        assertFalse(manager.recoverPlayer(player));
        when(player.hasPermission("fixture.authenticated")).thenReturn(true);
        for (int i = 0; i < 3; i++) ticker.getValue().run();
        assertFalse(manager.isKnocked(player));
        ticker.getValue().run();
        assertTrue(manager.isKnocked(player));
    }

    @Test void expiredKoOnlyKillsAfterRpEntryAndOnlyOnce() {
        Deque<Runnable> tasks = new ArrayDeque<>();
        scheduler(tasks);
        persisted();
        when(store.get(id)).thenReturn(new KnockoutPersistence.StoredSession(id, 1L, 2L,
                "worldrp", 9, 70, 21, 0f, 0f, false, false, Map.of(), Set.of(), 0L));
        when(world.getName()).thenReturn("lobby");
        assertFalse(manager.recoverPlayer(player));
        assertTrue(tasks.isEmpty());
        verify(player, never()).setHealth(0d);
        when(world.getName()).thenReturn("worldrp");
        when(player.getLocation()).thenReturn(new Location(world, 13, 71, -3));
        assertTrue(manager.recoverPlayer(player));
        tasks.removeFirst().run();
        assertFalse(manager.giveUp(player));
        tasks.removeFirst().run();
        verify(player, times(1)).setHealth(0d);
        verify(store, times(1)).remove(id);
        assertTrue(tasks.isEmpty());
    }

    @Test void oldDeathCallbackCannotKillReconnectedPlayer() {
        Deque<Runnable> tasks = new ArrayDeque<>();
        scheduler(tasks);
        persisted();
        when(player.getLocation()).thenReturn(new Location(world, 13, 71, -3));
        assertTrue(manager.recoverPlayer(player));
        assertTrue(manager.forceDeath(player));
        manager.cleanupQuit(player);
        assertTrue(manager.recoverPlayer(player));
        tasks.removeFirst().run();
        assertTrue(manager.isKnocked(player));
        assertFalse(manager.isDeathInProgress(player));
        verify(player, never()).setHealth(0d);
    }

    @Test void reviveClearsStoredSessionOnceAndAllowsCarryAgain() {
        persisted();
        when(player.getLocation()).thenReturn(new Location(world, 13, 71, -3));
        assertTrue(manager.recoverPlayer(player));
        assertTrue(manager.revive(player, 6, 0));
        verify(store).remove(id);
        when(store.has(id)).thenReturn(false);
        assertFalse(manager.revive(player, 6, 0));
        verify(player, times(1)).setHealth(6d);
        assertTrue(manager.isExternalCarryAllowed(player));
    }

    @Test void externalMountRequiresBothParticipantsHealthyAndLoggedIn() {
        enableAuthFixture();
        Player other = mock(Player.class);
        when(other.isOnline()).thenReturn(true);
        when(other.getUniqueId()).thenReturn(UUID.randomUUID());
        when(other.hasPermission("fixture.authenticated")).thenReturn(true);
        KnockoutListener listener = new KnockoutListener(plugin, manager, null, null, null);
        EntityMountEvent event = mock(EntityMountEvent.class);
        when(event.getMount()).thenReturn(other);
        when(event.getEntity()).thenReturn(player);
        listener.onPlayerMount(event);
        verify(event).setCancelled(true);
        when(player.hasPermission("fixture.authenticated")).thenReturn(true);
        listener.onPlayerMount(event);
        verify(event, times(1)).setCancelled(true);
        persisted();
        listener.onPlayerMount(event);
        when(event.getMount()).thenReturn(player);
        when(event.getEntity()).thenReturn(other);
        listener.onPlayerMount(event);
        verify(event, times(3)).setCancelled(true);
    }
}
