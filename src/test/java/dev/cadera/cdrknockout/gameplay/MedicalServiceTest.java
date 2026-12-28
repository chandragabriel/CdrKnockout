package dev.cadera.cdrknockout.gameplay;

import dev.cadera.cdrknockout.CdrKnockoutPlugin;
import dev.cadera.cdrknockout.core.KnockoutManager;
import java.nio.file.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.persistence.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MedicalServiceTest {
    @TempDir Path dir;
    final CdrKnockoutPlugin plugin = mock(CdrKnockoutPlugin.class);
    final KnockoutManager ko = mock(KnockoutManager.class);
    final InjurySpeed speed = mock(InjurySpeed.class);
    final YamlConfiguration config = new YamlConfiguration();
    final Player patient = mock(Player.class), doctor = mock(Player.class);
    final World world = mock(World.class);
    final PersistentDataContainer data = mock(PersistentDataContainer.class);
    final Map<NamespacedKey,Object> values = new HashMap<>();
    final Server server = mock(Server.class);
    MedicalService service;

    @BeforeEach void setup() {
        when(plugin.getName()).thenReturn("CdrKnockout");
        when(plugin.getDataFolder()).thenReturn(dir.toFile());
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
        when(world.getUID()).thenReturn(UUID.randomUUID());
        when(patient.getUniqueId()).thenReturn(UUID.randomUUID());
        when(doctor.getUniqueId()).thenReturn(UUID.randomUUID());
        when(doctor.isOnline()).thenReturn(true);
        when(patient.isOnline()).thenReturn(true);
        when(patient.getPersistentDataContainer()).thenReturn(data);
        doAnswer(i -> values.put(i.getArgument(0),i.getArgument(2))).when(data).set(any(),any(),any());
        doAnswer(i -> values.remove((Object)i.getArgument(0))).when(data).remove(any());
        when(data.get(any(),any())).thenAnswer(i -> values.get((Object)i.getArgument(0)));
        when(patient.getWorld()).thenReturn(world);
        when(doctor.getWorld()).thenReturn(world);
        when(doctor.getLocation()).thenReturn(new Location(world,1,64,2));
        when(patient.getLocation()).thenReturn(new Location(world,2,64,2));
        when(doctor.canSee(patient)).thenReturn(true);
        when(doctor.hasLineOfSight(patient)).thenReturn(true);
        when(doctor.hasPermission("cdrknockout.medic")).thenReturn(true);
        when(server.getPlayerExact("patient")).thenReturn(patient);
        when(ko.isWorldEnabled(world)).thenReturn(true);
        when(ko.authenticated(any(Player.class))).thenReturn(true);
        service = spy(new MedicalService(plugin,ko,speed));
        service.reload();
    }

    void treat() { service.onCommand(doctor,null,"medis",new String[]{"rawat","patient"}); }

    @Test void reviveAndTreatWithoutChangingHp() {
        config.set("gameplay.medical.injury.treatment-seconds",0);
        service.revived(patient);
        verify(speed).apply(patient,.15);
        assertFalse(values.isEmpty());
        treat();
        assertTrue(values.isEmpty());
        verify(patient,never()).setHealth(anyDouble());
    }

    @Test void disabledInjuryNoPenalty() {
        config.set("gameplay.medical.injury.enabled",false);
        service.revived(patient);
        verifyNoInteractions(speed);
        assertTrue(values.isEmpty());
    }

    @Test void treatmentRequiresPermission() {
        service.revived(patient);
        when(doctor.hasPermission("cdrknockout.medic")).thenReturn(false);
        treat();
        assertFalse(values.isEmpty());
    }

    @Test void treatmentRequiresSightAndRange() {
        service.revived(patient);
        when(doctor.hasLineOfSight(patient)).thenReturn(false);
        treat();
        assertFalse(values.isEmpty());
        when(doctor.hasLineOfSight(patient)).thenReturn(true);
        when(doctor.getLocation()).thenReturn(new Location(world,25,64,2));
        treat();
        assertFalse(values.isEmpty());
    }

    @Test void cannotTreatSelfOrReviveWithTreatment() {
        service.revived(patient);
        when(patient.hasPermission("cdrknockout.medic")).thenReturn(true);
        service.onCommand(patient,null,"medis",new String[]{"rawat","patient"});
        assertFalse(values.isEmpty());
        when(ko.isKnocked(patient)).thenReturn(true);
        treat();
        assertFalse(values.isEmpty());
    }

    @Test void examinationShowsCauseAndCountdown() {
        when(ko.isKnocked(patient)).thenReturn(true);
        when(ko.getRemainingSeconds(patient)).thenReturn(23L);
        when(data.getOrDefault(any(),eq(PersistentDataType.STRING),anyString())).thenReturn("FALL");
        service.onCommand(doctor,null,"medis",new String[]{"periksa","patient"});
        verify(doctor).sendMessage(contains("FALL • 23 detik"));
    }

    @Test void speedBounds() {
        assertEquals(.8,MedicalService.penalty(120));
        assertEquals(.15,MedicalService.penalty(Double.NaN));
        assertEquals(0,MedicalService.penalty(-1));
    }

    @Test void onlyTimeoutsEligible() {
        for (String r : List.of("GIVEUP","ADMIN_FORCE_DEATH","EXECUTION","DOWNED_LAVA"))
            assertFalse(MedicalService.eligibleDeath(r));
        for (String r : List.of("BLEEDOUT","RECOVERY_EXPIRED","DOWNED_DAMAGE_TIMEOUT"))
            assertTrue(MedicalService.eligibleDeath(r));
    }

    PlayerRespawnEvent prepareHospital() throws Exception {
        Files.writeString(dir.resolve("hospitals.yml"),"worlds:\n  "+world.getUID()+":\n    x: 1\n    y: 64\n    z: 2\n");
        service.reload();
        PlayerDeathEvent death = mock(PlayerDeathEvent.class);
        when(death.getEntity()).thenReturn(patient);
        service.beforeDeath(patient,"BLEEDOUT");
        service.death(death);
        service.afterDeath(patient);
        PlayerRespawnEvent event = mock(PlayerRespawnEvent.class);
        when(event.getPlayer()).thenReturn(patient);
        when(event.getRespawnReason()).thenReturn(PlayerRespawnEvent.RespawnReason.DEATH);
        return event;
    }

    @Test void hospitalConsumedOnce() throws Exception {
        PlayerRespawnEvent event = prepareHospital();
        doReturn(true).when(service).safe(any());
        service.respawn(event);
        service.respawn(event);
        verify(event,times(1)).setRespawnLocation(new Location(world,1.5,64,2.5));
    }

    @Test void unsafeHospitalFallsBack() throws Exception {
        PlayerRespawnEvent event = prepareHospital();
        doReturn(false).when(service).safe(any());
        service.respawn(event);
        verify(event,never()).setRespawnLocation(any());
    }

    @Test void changedWorldNeverRedirected() throws Exception {
        PlayerRespawnEvent event = prepareHospital();
        when(world.getUID()).thenReturn(UUID.randomUUID());
        service.respawn(event);
        verify(event,never()).setRespawnLocation(any());
        assertTrue(values.isEmpty());
    }

    @Test void durationLocksBothUntilSuccessfulFinish() {
        service.revived(patient);
        treat();
        assertTrue(service.treating(doctor));
        assertTrue(service.treating(patient));
        assertFalse(values.isEmpty());
        service.advance(System.currentTimeMillis()+3100);
        assertFalse(service.treating(doctor));
        assertFalse(service.treating(patient));
        assertTrue(values.isEmpty());
        service.advance(System.currentTimeMillis()+5000);
        verify(patient,times(1)).sendMessage(contains("Cedera dirawat"));
    }

    @Test void distanceBreaksTreatment() {
        service.revived(patient);
        treat();
        when(doctor.getLocation()).thenReturn(new Location(world,55,64,2));
        service.advance(System.currentTimeMillis()+4000);
        assertFalse(service.treating(patient));
        assertFalse(values.isEmpty());
    }

    @Test void lostPermissionCannotComplete() {
        service.revived(patient);
        treat();
        when(doctor.hasPermission("cdrknockout.medic")).thenReturn(false);
        service.advance(System.currentTimeMillis()+4000);
        assertFalse(service.treating(doctor));
        assertFalse(values.isEmpty());
    }

    @Test void damageInterruptsOnlyWhenPositive() {
        service.revived(patient);
        treat();
        var damage = mock(org.bukkit.event.entity.EntityDamageEvent.class);
        when(damage.getEntity()).thenReturn(patient);
        service.damaged(damage);
        assertTrue(service.treating(patient));
        when(damage.getFinalDamage()).thenReturn(1d);
        service.damaged(damage);
        assertFalse(service.treating(doctor));
        assertFalse(values.isEmpty());
    }

    @Test void blockedSightAndReloadReleaseBoth() {
        service.revived(patient);
        treat();
        when(doctor.hasLineOfSight(patient)).thenReturn(false);
        service.advance(System.currentTimeMillis()+4000);
        assertFalse(service.treating(patient));
        when(doctor.hasLineOfSight(patient)).thenReturn(true);
        treat();
        assertTrue(service.treating(doctor));
        service.reload();
        assertFalse(service.treating(patient));
        assertFalse(service.treating(doctor));
        assertFalse(values.isEmpty());
    }
}
