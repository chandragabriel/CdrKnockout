package dev.cadera.cdrknockout.gameplay;

import dev.cadera.cdrknockout.CdrKnockoutPlugin;
import dev.cadera.cdrknockout.core.KnockoutManager;
import dev.cadera.cdrknockout.util.AtomicYamlStorage;
import java.io.File;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

/** Medical state is tied to the player. Hospital locations are keyed by world UUID. */
public final class MedicalService implements Listener, TabExecutor {
    private static final String ROOT = "gameplay.medical.";
    private static final String ADMIN = "cdrknockout.hospital.admin";
    private final CdrKnockoutPlugin plugin;
    private final KnockoutManager ko;
    private final NamespacedKey until, cause, pending;
    private final InjurySpeed speed;
    private final Set<UUID> injured = new HashSet<>();
    private final Set<UUID> bleedouts = new HashSet<>();
    private final File file;
    private YamlConfiguration hospitals;
    private BukkitTask timer;

    public MedicalService(CdrKnockoutPlugin plugin, KnockoutManager ko) {
        this(plugin, ko, new InjurySpeed(plugin));
    }

    MedicalService(CdrKnockoutPlugin plugin, KnockoutManager ko, InjurySpeed speed) {
        this.speed = speed;
        this.plugin = plugin;
        this.ko = ko;
        until = new NamespacedKey("cdrknockout", "injury_until");
        cause = new NamespacedKey("cdrknockout", "medical_cause");
        pending = new NamespacedKey("cdrknockout", "hospital_pending");
        file = new File(plugin.getDataFolder(), "hospitals.yml");
    }

    boolean enabled(String module) {
        return plugin.getConfig().getBoolean(ROOT + "enabled", true)
                && plugin.getConfig().getBoolean(ROOT + module + ".enabled", true);
    }

    private final Map<UUID, Treatment> treatments = new HashMap<>();
    private final Map<UUID, Long> hudAfter = new HashMap<>();
    private record Treatment(Player doctor, Player patient, long start, long duration) {}
    private int ticks;

    public boolean treating(Player p) {
        return p != null && treatments.containsKey(p.getUniqueId());
    }

    private boolean available(Player p) {
        return p.isOnline() && !p.isDead() && !ko.isKnocked(p) && !ko.isDeathInProgress(p)
                && !ko.hasPersistedKnockout(p) && !ko.otherChannel(p) && ko.authenticated(p);
    }

    private void tick() {
        if (!treatments.isEmpty()) advance(System.currentTimeMillis());
        if (++ticks >= 5) {
            ticks = 0;
            expire();
        }
    }

    private void release(Treatment t) {
        treatments.remove(t.doctor().getUniqueId(), t);
        treatments.remove(t.patient().getUniqueId(), t);
    }

    private void cancel(Player p) {
        Treatment t = treatments.get(p.getUniqueId());
        if (t == null) return;
        release(t);
        for (Player viewer : List.of(t.doctor(), t.patient())) {
            if (viewer.isOnline() && !viewer.isDead() && !ko.isKnocked(viewer) && !ko.otherChannel(viewer))
                viewer.sendActionBar(net.kyori.adventure.text.Component.text("Perawatan terhenti"));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void damaged(org.bukkit.event.entity.EntityDamageEvent event) {
        if (event.getEntity() instanceof Player p && treating(p) && event.getFinalDamage() > 0) cancel(p);
    }

    void advance(long now) {
        for (Treatment t : new HashSet<>(treatments.values())) {
            Player d = t.doctor(), p = t.patient();
            if (treatments.get(d.getUniqueId()) != t) continue;
            if (!available(d) || !available(p) || !enabled("injury") || !medic(d)
                    || !ko.isWorldEnabled(d.getWorld()) || !reachable(d,p) || remaining(p) == 0) {
                cancel(d);
                continue;
            }
            long elapsed = Math.max(0L, now-t.start());
            if (elapsed >= t.duration()) {
                release(t);
                finish(d,p);
                d.sendActionBar(VanillaHud.treatment(1));
                p.sendActionBar(VanillaHud.treatment(1));
            } else show(t, elapsed);
        }
    }

    private void show(Treatment t, long elapsed) {
        var bar = VanillaHud.treatment((double)elapsed/t.duration());
        t.doctor().sendActionBar(bar);
        t.patient().sendActionBar(bar);
    }

    private void finish(Player doctor, Player patient) {
        clear(patient);
        patient.sendMessage("§aCedera dirawat oleh " + doctor.getName() + ".");
        doctor.sendMessage("§aCedera " + patient.getName() + " sudah dirawat.");
    }

    public void start() {
        reload();
        timer = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 4L, 4L);
    }

    public void reload() {
        treatments.clear();
        hudAfter.clear();
        hospitals = new YamlConfiguration();
        if (file.exists()) {
            try {
                hospitals.load(file);
            } catch (Exception ex) {
                hospitals = null;
                plugin.getLogger().warning("Cannot read hospitals.yml, retaining original. Hospital disabled: " + ex);
            }
        }
        for (Player p : plugin.getServer().getOnlinePlayers()) refresh(p);
    }

    public void stop() {
        treatments.clear();
        hudAfter.clear();
        if (timer != null) timer.cancel();
        for (Player p : plugin.getServer().getOnlinePlayers()) speed.remove(p);
        injured.clear();
        bleedouts.clear();
    }

    long remaining(Player p) {
        Long end = p.getPersistentDataContainer().get(until, PersistentDataType.LONG);
        return end == null ? 0L : Math.max(0L, end - System.currentTimeMillis());
    }

    private void expire() {
        if (injured.isEmpty()) return;
        for (UUID id : new ArrayList<>(injured)) {
            Player p = plugin.getServer().getPlayer(id);
            if (p == null) {
                injured.remove(id);
                hudAfter.remove(id);
                continue;
            }
            long left = remaining(p);
            if (left == 0) clear(p);
            else if (plugin.getConfig().getBoolean(ROOT + "injury.actionbar", true)
                    && System.currentTimeMillis() >= hudAfter.getOrDefault(id, 0L)
                    && !treating(p) && available(p) && ko.isWorldEnabled(p.getWorld())) {
                p.sendActionBar(VanillaHud.injury(left));
            }
        }
    }

    private void clear(Player p) {
        hudAfter.remove(p.getUniqueId());
        injured.remove(p.getUniqueId());
        p.getPersistentDataContainer().remove(until);
        speed.remove(p);
    }

    static double penalty(double percent) {
        return Double.isFinite(percent) ? Math.clamp(percent, 0, 80) / 100.0 : 0.15;
    }

    private void refresh(Player p) {
        clearModifierOnly(p);
        if (!enabled("injury") || remaining(p) <= 0) {
            p.getPersistentDataContainer().remove(until);
            return;
        }
        if (p.isDead() || ko.isKnocked(p) || !ko.isWorldEnabled(p.getWorld())) return;
        injured.add(p.getUniqueId());
        double loss = penalty(plugin.getConfig().getDouble(ROOT + "injury.speed-reduction-percent", 15));
        if (loss > 0) speed.apply(p, loss);
    }

    private void clearModifierOnly(Player p) {
        hudAfter.remove(p.getUniqueId());
        injured.remove(p.getUniqueId());
        speed.remove(p);
    }

    public void knocked(Player p, DamageCause reason) {
        cancel(p);
        clear(p);
        var data = p.getPersistentDataContainer();
        data.remove(pending);
        data.remove(cause);
        if (enabled("examination")) data.set(cause, PersistentDataType.STRING,
                reason == null ? "UNKNOWN" : reason.name());
    }

    public void revived(Player p) {
        if (!enabled("injury") || !ko.isWorldEnabled(p.getWorld())) return;
        int seconds = Math.clamp(plugin.getConfig().getInt(ROOT + "injury.duration-seconds", 90), 1, 86400);
        p.getPersistentDataContainer().set(until, PersistentDataType.LONG,
                System.currentTimeMillis() + seconds * 1000L);
        refresh(p);
        hudAfter.put(p.getUniqueId(), System.currentTimeMillis()+2000L);
        p.sendMessage("§6Cedera §7• §f" + seconds + " detik. Minta bantuan dokter atau tunggu sampai pulih.");
    }

    @EventHandler public void join(PlayerJoinEvent e) { refresh(e.getPlayer()); }
    @EventHandler public void world(PlayerChangedWorldEvent e) { cancel(e.getPlayer()); refresh(e.getPlayer()); }
    @EventHandler public void quit(PlayerQuitEvent e) { cancel(e.getPlayer()); clearModifierOnly(e.getPlayer()); }

    static boolean eligibleDeath(String reason) {
        return "BLEEDOUT".equals(reason) || "RECOVERY_EXPIRED".equals(reason)
                || "DOWNED_DAMAGE_TIMEOUT".equals(reason);
    }

    public void beforeDeath(Player p, String reason) {
        if (eligibleDeath(reason)) bleedouts.add(p.getUniqueId());
    }

    public void afterDeath(Player p) { bleedouts.remove(p.getUniqueId()); }

    private String key(World w) { return "worlds." + w.getUID(); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void death(PlayerDeathEvent e) {
        Player p = e.getEntity();
        cancel(p);
        var data = p.getPersistentDataContainer();
        data.remove(pending);
        if (!ko.hasPersistedKnockout(p)) data.remove(cause);
        clear(p);
        World w = p.getWorld();
        if (bleedouts.contains(p.getUniqueId()) && enabled("hospital") && hospitals != null
                && hospitals.isConfigurationSection(key(w)) && ko.isWorldEnabled(w)) {
            data.set(pending, PersistentDataType.STRING, w.getUID().toString());
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void respawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        var data = p.getPersistentDataContainer();
        String origin = data.get(pending, PersistentDataType.STRING);
        if (origin == null) return;
        data.remove(pending);
        World w = p.getWorld();
        if (e.getRespawnReason() != PlayerRespawnEvent.RespawnReason.DEATH
                || !w.getUID().toString().equals(origin) || !enabled("hospital")
                || hospitals == null || !ko.isWorldEnabled(w) || !ko.authenticated(p)) return;
        var point = hospitals.getConfigurationSection(key(w));
        if (point == null || !point.isInt("x") || !point.isInt("y") || !point.isInt("z")) return;
        Location to = new Location(w, point.getInt("x") + .5, point.getInt("y"),
                point.getInt("z") + .5, (float) point.getDouble("yaw"), 0);
        if (safe(to)) e.setRespawnLocation(to);
        else plugin.getLogger().warning("Unsafe hospital in " + w.getName() + ", retaining normal respawn.");
    }

    boolean safe(Location at) {
        World w = at.getWorld();
        if (w == null || at.getBlockY() <= w.getMinHeight() || at.getBlockY() + 1 >= w.getMaxHeight()
                || !Float.isFinite(at.getYaw()) || !w.getWorldBorder().isInside(at)
                || !w.isChunkGenerated(at.getBlockX() >> 4, at.getBlockZ() >> 4)) return false;
        Block feet = at.getBlock();
        Material floor = feet.getRelative(0, -1, 0).getType();
        return floor.isOccluding() && floor != Material.MAGMA_BLOCK
                && feet.getType().isAir() && feet.getRelative(0, 1, 0).getType().isAir();
    }

    String hospitalInfo(World world) {
        if (hospitals == null) return "Periksa hospitals.yml";
        var point = hospitals.getConfigurationSection(key(world));
        if (point == null) return "Belum diatur";
        return point.getInt("x") + ", " + point.getInt("y") + ", " + point.getInt("z");
    }

    private String hospital(Player p, boolean remove) {
        if (!p.hasPermission(ADMIN)) return "Khusus admin rumah sakit.";
        if (hospitals == null) return "Perbaiki hospitals.yml lalu jalankan /cdrko reload.";
        World w = p.getWorld();
        String path = key(w);
        Location at = p.getLocation();
        if (!remove && (!ko.isWorldEnabled(w) || !safe(at)))
            return "Pilih world KO dan berdiri di lantai blok penuh dengan dua blok udara.";
        try {
            YamlConfiguration next = new YamlConfiguration();
            if (file.exists()) next.load(file);
            next.set(path, null);
            if (!remove) {
                next.set(path + ".name", w.getName());
                next.set(path + ".x", at.getBlockX());
                next.set(path + ".y", at.getBlockY());
                next.set(path + ".z", at.getBlockZ());
                next.set(path + ".yaw", (double) at.getYaw());
            }
            if (!AtomicYamlStorage.save(next, file, plugin.getLogger())) return "Gagal menyimpan hospitals.yml.";
            hospitals = next;
            return "Titik RS " + w.getName() + (remove ? " dihapus." : " disimpan.");
        } catch (Exception ex) {
            plugin.getLogger().warning("Hospital update failed: " + ex);
            return "Gagal memperbarui hospitals.yml.";
        }
    }

    boolean medic(Player p) {
        return !plugin.getConfig().getBoolean(ROOT + "require-role-permission", true)
                || p.hasPermission(plugin.getConfig().getString(ROOT + "role-permission", "cdrknockout.medic"));
    }

    boolean reachable(Player actor, Player patient) {
        if (patient == null || patient.isDead() || !actor.canSee(patient)
                || !actor.getWorld().equals(patient.getWorld()) || !ko.authenticated(patient)) return false;
        double range = plugin.getConfig().getDouble(ROOT + "examination.range", 4);
        range = Double.isFinite(range) ? Math.clamp(range, 1, 10) : 4;
        return actor.getLocation().distanceSquared(patient.getLocation()) <= range * range
                && actor.hasLineOfSight(patient);
    }

    String status(Player p) {
        String why = p.getPersistentDataContainer().getOrDefault(cause, PersistentDataType.STRING, "UNKNOWN");
        if (ko.isKnocked(p)) {
            long left = ko.getRemainingSeconds(p);
            return "KO • " + why + " • " + (left == Long.MAX_VALUE ? "tanpa batas" : left + " detik tersisa");
        }
        if (ko.hasPersistedKnockout(p)) return "Menunggu pemulihan KO.";
        long ms = remaining(p);
        if (enabled("injury") && ms > 0) return "Cedera • " + why + " • " + ((ms + 999) / 1000) + " detik tersisa";
        return "Tidak ada cedera KO.";
    }

    String handle(Player p, String[] args) {
        if (!ko.authenticated(p) || p.isDead() || ko.isDeathInProgress(p)) return "Selesaikan login atau respawn dulu.";
        String action = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        if ("status".equals(action)) return status(p);
        if (ko.isKnocked(p) || ko.hasPersistedKnockout(p) || ko.interactionBusy(p)) return "Kamu sedang tidak bisa bertindak.";
        if ("setrs".equals(action) || "hapusrs".equals(action)) return hospital(p, "hapusrs".equals(action));
        boolean treat = "rawat".equals(action);
        if (!treat && !"periksa".equals(action)) return "/medis status | periksa <nama> | rawat <nama>";
        if (!enabled(treat ? "injury" : "examination")) return "Fitur ini nonaktif.";
        if (!medic(p)) return "Khusus petugas medis.";
        if (!ko.isWorldEnabled(p.getWorld())) return "Layanan medis nonaktif di world ini.";
        if (args.length != 2) return "/medis " + action + " <nama>";
        Player patient = plugin.getServer().getPlayerExact(args[1]);
        if (p.equals(patient)) return "Gunakan /medis status. Perawatan perlu dokter lain.";
        if (!reachable(p, patient)) return "Dekati pasien dan pastikan tidak terhalang.";
        if (!treat) return patient.getName() + " • " + status(patient);
        if (ko.isKnocked(patient) || ko.hasPersistedKnockout(patient) || ko.isDeathInProgress(patient))
            return "Pasien harus di-revive dahulu.";
        if (remaining(patient) == 0) return "Pasien tidak mengalami cedera KO.";
        if (treating(p) || treating(patient) || !available(p) || !available(patient))
            return "Dokter atau pasien sedang sibuk.";
        int seconds = Math.clamp(plugin.getConfig().getInt(ROOT + "injury.treatment-seconds", 3), 0, 30);
        if (seconds == 0) {
            clear(patient);
            patient.sendMessage("§aCedera dirawat oleh " + p.getName() + ".");
            return "Cedera " + patient.getName() + " sudah dirawat.";
        }
        Treatment t = new Treatment(p, patient, System.currentTimeMillis(), seconds * 1000L);
        treatments.put(p.getUniqueId(),t);
        treatments.put(patient.getUniqueId(),t);
        show(t,0);
        return "Tetap dekat pasien selama " + seconds + " detik.";
    }

    @Override public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length == 0 && sender instanceof Player player && ko.authenticated(player)
                && medic(player) && !ko.isKnocked(player) && !ko.hasPersistedKnockout(player)) {
            plugin.menus().doctor(player);
            return true;
        }
        sender.sendMessage("§6Medis §7• §f" + (sender instanceof Player p ? handle(p, args) : "Gunakan di dalam game."));
        return true;
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p) || !ko.authenticated(p)) return List.of();
        if (args.length == 1) {
            List<String> actions = new ArrayList<>(List.of("status"));
            if (medic(p) && enabled("examination")) actions.add("periksa");
            if (medic(p) && enabled("injury")) actions.add("rawat");
            if (p.hasPermission(ADMIN)) actions.addAll(List.of("setrs", "hapusrs"));
            return actions.stream().filter(a -> a.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        if (args.length == 2 && medic(p) && ("rawat".equals(args[0]) || "periksa".equals(args[0]))) {
            return p.getNearbyEntities(10, 10, 10).stream().filter(Player.class::isInstance)
                    .map(Player.class::cast).filter(t -> reachable(p, t)).map(Player::getName)
                    .filter(n -> n.regionMatches(true, 0, args[1], 0, args[1].length())).toList();
        }
        return List.of();
    }
}
