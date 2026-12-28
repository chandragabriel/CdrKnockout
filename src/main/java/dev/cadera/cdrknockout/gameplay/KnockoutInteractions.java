package dev.cadera.cdrknockout.gameplay;

import dev.cadera.cdrknockout.CdrKnockoutPlugin;
import dev.cadera.cdrknockout.core.KnockoutManager;
import dev.cadera.cdrknockout.core.KnockoutSession;
import dev.cadera.cdrknockout.execution.ExecutionManager;
import dev.cadera.cdrknockout.platform.PoseEngine;
import dev.cadera.cdrknockout.integration.InteractionRegionGuard;
import dev.cadera.cdrknockout.revive.ReviveManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class KnockoutInteractions implements Listener {
    private final CdrKnockoutPlugin plugin;
    private final KnockoutManager knockout;
    private final ReviveManager revive;
    private final ExecutionManager execution;
    private final SelfReviveManager selfRevive;
    private final PoseEngine pose;
    private final NamespacedKey speedKey;
    private final InteractionLocks locks = new InteractionLocks();
    private final Map<UUID, Carry> carries = new HashMap<>();
    private final Map<UUID, Search> searches = new HashMap<>();
    private BukkitTask ticker;
    private final InteractionRegionGuard regions;
    private final LootRecoveryJournal journal;
    private boolean lootFault;
    private long ticks;
    private Carry mountIntent;

    private record Carry(UUID actor, UUID target) {}
    private static final class Search {
        final UUID actor;
        final UUID target;
        final Location origin;
        final long start;
        final long duration;
        LootView view;
        boolean pending;

        Search(Player actor, Player target, long duration) {
            this.actor = actor.getUniqueId();
            this.target = target.getUniqueId();
            this.origin = actor.getLocation();
            this.start = System.currentTimeMillis();
            this.duration = duration;
        }
    }
    private static final class LootView implements InventoryHolder {
        Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    public KnockoutInteractions(CdrKnockoutPlugin plugin, KnockoutManager knockout,
                               ReviveManager revive, ExecutionManager execution,
                               SelfReviveManager selfRevive, PoseEngine pose) {
        this.plugin = plugin;
        this.knockout = knockout;
        this.revive = revive;
        this.execution = execution;
        this.selfRevive = selfRevive;
        this.pose = pose;
        this.speedKey = new NamespacedKey(plugin, "carry_speed");
        this.regions = new InteractionRegionGuard(plugin);
        this.journal = new LootRecoveryJournal(plugin.getDataFolder().toPath().resolve("loot-recovery"));
    }

    public String regionStatus() { return regions.status(); }
    public boolean lootFault() { return lootFault || journal.hasPending(); }
    public String journalStatus() { return journal.hasPending() ? "PENDING_REVIEW" : "CLEAR"; }
    public boolean tickerActive() { return ticker != null; }
    public int carryCount() { return carries.size(); }
    public int searchCount() { return searches.size(); }

    public void start() {
        if (journal.hasPending()) {
            lootFault = true;
            plugin.getLogger().severe("LOOT_RECOVERY PENDING_REVIEW: stop and reconcile loot-recovery/pending.properties before enabling looting");
        }
    }

    private void ensureTicker() {
        if (ticker == null) ticker = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    private void stopTicker() {
        if (ticker != null) ticker.cancel();
        ticker = null;
    }

    public void shutdown() {
        stopTicker();
        clear();
    }

    public void clear() {
        for (Carry carry : new ArrayList<>(carries.values())) release(carry);
        for (Search search : new ArrayList<>(searches.values())) endSearch(search, true);
        stopTicker();
    }

    public boolean busy(Player player) {
        return player != null && locks.busy(player.getUniqueId());
    }

    /** Only the synchronous, validated internal addPassenger call may mount a KO. */
    public boolean permitsMount(Player carrier, Player target) {
        return mountIntent != null && mountIntent.actor().equals(carrier.getUniqueId())
                && mountIntent.target().equals(target.getUniqueId())
                && carries.get(mountIntent.actor()) == mountIntent;
    }

    private boolean attach(Carry carry, Player actor, Player target) {
        mountIntent = carry;
        try {
            return actor.addPassenger(target);
        } finally {
            mountIntent = null;
        }
    }

    public boolean isCarried(Player player) {
        if (player == null || !(player.getVehicle() instanceof Player carrier)) return false;
        Carry carry = carries.get(carrier.getUniqueId());
        return carry != null && carry.target().equals(player.getUniqueId());
    }

    public void finishFor(Player player) {
        if (player == null) return;
        UUID id = player.getUniqueId();
        for (Carry carry : new ArrayList<>(carries.values())) {
            if (carry.actor().equals(id) || carry.target().equals(id)) release(carry);
        }
        for (Search search : new ArrayList<>(searches.values())) {
            if (search.actor.equals(id) || search.target.equals(id)) endSearch(search, true);
        }
    }

    private Player player(UUID id) { return plugin.getServer().getPlayer(id); }
    private boolean enabled(String feature) { return plugin.getConfig().getBoolean(feature + ".enabled", true); }
    private boolean flag(String path, boolean fallback) { return plugin.getConfig().getBoolean(path, fallback); }
    private boolean permission(Player player, String feature) {
        return !flag(feature + ".require-permission", false)
                || player.hasPermission(plugin.getConfig().getString(feature + ".permission", "cdrknockout." + feature));
    }

    private double distance(String feature) {
        double value = plugin.getConfig().getDouble(feature + ".max-distance", 2.0);
        return Double.isFinite(value) ? Math.max(0.5, Math.min(4, value)) : 2.0;
    }

    private boolean live(Player p) { return p != null && p.isOnline() && !p.isDead(); }
    private boolean actorValid(Player p) {
        return live(p) && !knockout.isKnocked(p) && !knockout.hasPersistedKnockout(p)
                && knockout.authenticated(p)
                && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)
                && !p.isInsideVehicle() && !p.isFlying() && !p.isGliding();
    }

    private boolean targetValid(Player p) {
        if (!live(p) || !knockout.isKnocked(p) || knockout.isDeathInProgress(p)) return false;
        KnockoutSession session = knockout.getSession(p);
        return session != null && session.expiresAtMillis() > System.currentTimeMillis();
    }

    private boolean nearby(Player actor, Player target, String feature) {
        return actor.getWorld().equals(target.getWorld())
                && actor.getLocation().distanceSquared(target.getLocation()) <= Math.pow(distance(feature), 2)
                && actor.hasLineOfSight(target);
    }

    private boolean emptyHand(Player p) { return p.getInventory().getItemInMainHand().getType().isAir(); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void interact(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !(event.getRightClicked() instanceof Player target)) return;
        Player actor = event.getPlayer();
        if (!targetValid(target) || !actorValid(actor)) return;
        boolean search = actor.isSneaking();
        String feature = search ? "looting" : "carry";
        if (!enabled(feature) || !permission(actor, feature) || (search && lootFault())
                || !regions.allowed(actor.getLocation()) || !regions.allowed(target.getLocation())) return;
        if ((search || flag("carry.require-empty-hand", true)) && !emptyHand(actor)) return;
        if (!nearby(actor, target, feature) || knockout.interactionBusy(actor) || knockout.interactionBusy(target)
                || target.isInsideVehicle() || !target.getPassengers().isEmpty()
                || !actor.getPassengers().isEmpty() || selfRevive.isSelfReviving(target)) return;

        // The explicit click can supersede only this actor's own automatic channel.
        if (revive.isTargetBeingRevived(target) && !revive.isRevivingTarget(actor, target)) return;
        if (execution.isTargetBeingExecuted(target) && !execution.isExecutingTarget(actor, target)) return;
        if (revive.isReviver(actor) && !revive.isRevivingTarget(actor, target)) return;
        if (execution.isExecutor(actor) && !execution.isExecutingTarget(actor, target)) return;
        event.setCancelled(true);
        if (!locks.acquire(actor.getUniqueId(), target.getUniqueId())) return;
        revive.cancelTarget(target, false);
        execution.cancelTarget(target, false);

        if (search) {
            double seconds = plugin.getConfig().getDouble("looting.search-duration-seconds", 3.0);
            if (!Double.isFinite(seconds)) seconds = 3.0;
            Search session = new Search(actor, target, Math.round(Math.max(0.5, Math.min(60.0, seconds)) * 1000));
            searches.put(session.actor, session);
            ensureTicker();
        } else {
            Carry carry = new Carry(actor.getUniqueId(), target.getUniqueId());
            carries.put(carry.actor(), carry);
            if (!safeGround(actor.getLocation()) || !attach(carry, actor, target)) {
                carries.remove(carry.actor(), carry);
                locks.release(carry.actor(), carry.target());
                return;
            }
            ensureTicker();
            pose.applyCarried(target);
            knockout.updateCarryAnchor(target, actor.getLocation());
            applySpeed(actor);
            actor.setSprinting(false);
            actor.sendActionBar(Component.text("CARRY | SHIFT TO DROP", NamedTextColor.GREEN));
        }
    }

    private void applySpeed(Player actor) {
        AttributeInstance attribute = actor.getAttribute(Attribute.MOVEMENT_SPEED);
        if (attribute == null) return;
        removeSpeed(actor);
        double percent = plugin.getConfig().getDouble("carry.speed-reduction-percent", 25.0);
        if (!Double.isFinite(percent)) percent = 25.0;
        double reduction = Math.max(0, Math.min(90, percent)) / 100.0;
        attribute.addTransientModifier(new AttributeModifier(speedKey, -reduction,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }

    private void removeSpeed(Player actor) {
        if (actor == null) return;
        AttributeInstance attribute = actor.getAttribute(Attribute.MOVEMENT_SPEED);
        if (attribute == null) return;
        for (AttributeModifier modifier : new ArrayList<>(attribute.getModifiers())) {
            if (modifier.getKey().equals(speedKey)) attribute.removeModifier(modifier);
        }
    }

    private boolean safeGround(Location at) {
        if (at.getWorld() == null || !at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)
                || !at.getWorld().getWorldBorder().isInside(at)) return false;
        return at.getBlock().isPassable() && at.clone().add(0, 1, 0).getBlock().isPassable()
                && at.clone().add(0, -0.1, 0).getBlock().getType().isSolid()
                && !at.getBlock().isLiquid();
    }

    private void release(Carry carry) {
        if (!carries.remove(carry.actor(), carry)) return;
        locks.release(carry.actor(), carry.target());
        Player actor = player(carry.actor());
        Player target = player(carry.target());
        removeSpeed(actor);
        if (target != null && actor != null && actor.equals(target.getVehicle())) actor.removePassenger(target);
        if (target != null && knockout.isKnocked(target)) {
            KnockoutSession session = knockout.getSession(target);
            if (session != null && target.isOnline() && !target.isDead()) {
                Location anchor = session.anchor();
                // Do not cross worlds or bypass a cancelled protection-plugin teleport.
                if (safeGround(anchor) && anchor.getWorld().equals(target.getWorld())) {
                    knockout.releaseCarriedPlayer(target, anchor);
                }
                pose.apply(target, session);
            }
        }
        if (live(actor)) actor.sendActionBar(Component.empty());
    }

    private boolean searchValid(Search search, Player actor, Player target) {
        return !lootFault() && enabled("looting") && actorValid(actor) && targetValid(target)
                && regions.allowed(actor.getLocation()) && regions.allowed(target.getLocation())
                && permission(actor, "looting") && nearby(actor, target, "looting")
                && !target.isInsideVehicle() && (!flag("looting.cancel-on-move", true)
                || (actor.getWorld().equals(search.origin.getWorld())
                && actor.getLocation().distanceSquared(search.origin) <= 0.04));
    }

    private void tick() {
        if (carries.isEmpty() && searches.isEmpty()) {
            stopTicker();
            return;
        }
        ticks++;
        for (Carry carry : new ArrayList<>(carries.values())) {
            Player actor = player(carry.actor());
            Player target = player(carry.target());
            if (!enabled("carry") || !actorValid(actor) || !targetValid(target)
                    || !permission(actor, "carry") || actor.isSneaking()
                    || !actor.getWorld().equals(target.getWorld()) || !actor.equals(target.getVehicle())
                    || !regions.allowed(actor.getLocation()) || !regions.allowed(target.getLocation())
                    || actor.getPassengers().size() != 1) {
                release(carry);
                continue;
            }
            actor.setSprinting(false);
            Location current = actor.getLocation();
            if (safeGround(current) && regions.allowed(current)) knockout.updateCarryAnchor(target, current);
        }
        for (Search search : new ArrayList<>(searches.values())) {
            Player actor = player(search.actor);
            Player target = player(search.target);
            if (!searchValid(search, actor, target)) {
                endSearch(search, true);
                continue;
            }
            if (search.view != null) {
                if (actor.getOpenInventory().getTopInventory().getHolder() != search.view) endSearch(search, false);
                else if (ticks % 5 == 0) refresh(search, target);
                continue;
            }
            long elapsed = System.currentTimeMillis() - search.start;
            if (elapsed >= search.duration) {
                LootView view = new LootView();
                view.inventory = plugin.getServer().createInventory(view, 45, Component.text("Search Inventory — " + target.getName()));
                search.view = view;
                refresh(search, target);
                actor.sendActionBar(Component.empty());
                actor.openInventory(view.inventory);
            } else {
                int filled = (int) Math.max(0, Math.min(10, elapsed * 10 / search.duration));
                actor.sendActionBar(Component.text("SEARCH ", NamedTextColor.GREEN)
                        .append(Component.text("█".repeat(filled), NamedTextColor.GREEN))
                        .append(Component.text("█".repeat(10 - filled), NamedTextColor.GRAY)));
            }
        }
    }

    private boolean canTake(int slot) {
        if (slot < 0 || slot > 40) return false;
        if (slot < 36) return flag("looting.allow-take-items", true);
        if (slot < 40) return flag("looting.allow-take-armor", true);
        return flag("looting.allow-take-offhand", true);
    }

    private boolean protectedItem(ItemStack item) {
        if (item == null || item.getType().isAir()) return true;
        for (String material : plugin.getConfig().getStringList("looting.protected-materials")) {
            if (material.equalsIgnoreCase(item.getType().name()) || material.equalsIgnoreCase(item.getType().getKey().toString())) return true;
        }
        if (item.hasItemMeta()) {
            var keys = item.getItemMeta().getPersistentDataContainer().getKeys();
            if (flag("looting.protect-custom-items", true) && !keys.isEmpty()) return true;
            for (var key : keys) {
                if (plugin.getConfig().getStringList("looting.protected-pdc-keys").contains(key.toString())) return true;
            }
        }
        return false;
    }

    private void refresh(Search search, Player target) {
        for (int slot = 0; slot <= 40; slot++) {
            ItemStack item = target.getInventory().getItem(slot);
            ItemStack desired = canTake(slot) && !protectedItem(item) ? item : null;
            if (!java.util.Objects.equals(search.view.inventory.getItem(slot), desired)) {
                search.view.inventory.setItem(slot, desired == null ? null : desired.clone());
            }
        }
    }

    private void endSearch(Search search, boolean close) {
        if (!searches.remove(search.actor, search)) return;
        locks.release(search.actor, search.target);
        Player actor = player(search.actor);
        if (live(actor)) {
            actor.sendActionBar(Component.empty());
            if (close && search.view != null && actor.getOpenInventory().getTopInventory().getHolder() == search.view) {
                actor.closeInventory();
            }
        }
    }

    // Cancel every vanilla transfer route, including clicks in the bottom inventory.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof LootView view)) return;
        boolean blocked = event.isCancelled();
        event.setCancelled(true);
        if (blocked || !(event.getWhoClicked() instanceof Player actor)
                || event.getClick() != org.bukkit.event.inventory.ClickType.LEFT) return;
        Search search = searches.get(actor.getUniqueId());
        if (search == null || search.view != view) return;
        Player target = player(search.target);
        if (!searchValid(search, actor, target)) return; // tick closes invalid GUI
        int slot = event.getRawSlot();
        if (!canTake(slot)) return;
        ItemStack actual = target.getInventory().getItem(slot);
        ItemStack shown = event.getCurrentItem();
        if (actual == null || actual.getType().isAir() || shown == null || !actual.equals(shown)) {
            refresh(search, target);
            return;
        }
        if (search.pending || protectedItem(actual) || !event.getCursor().getType().isAir()) return;
        search.pending = true;
        ItemStack expected = actual.clone();
        // Perform inventory mutations outside InventoryClickEvent, then revalidate all state.
        plugin.getServer().getScheduler().runTask(plugin, () -> transfer(search, slot, expected));
    }

    private void transfer(Search search, int slot, ItemStack expected) {
        search.pending = false;
        if (searches.get(search.actor) != search || search.view == null) return;
        Player actor = player(search.actor);
        Player target = player(search.target);
        if (!searchValid(search, actor, target) || actor.getOpenInventory().getTopInventory().getHolder() != search.view
                || !actor.getItemOnCursor().getType().isAir() || !canTake(slot)) return;
        ItemStack actual = target.getInventory().getItem(slot);
        if (!expected.equals(actual) || protectedItem(actual)) {
            refresh(search, target);
            return;
        }
        ItemStack[] before = copyStorage(actor.getInventory().getStorageContents());
        ItemStack[] after = copyStorage(before);
        int[] capacities = new int[after.length];
        int limit = Math.min(actual.getMaxStackSize(), actor.getInventory().getMaxStackSize());
        // Prefer existing compatible stacks, then empty slots. Use a deterministic capacity plan.
        for (int i = 0; i < after.length; i++) {
            ItemStack item = after[i];
            if (item != null && !item.getType().isAir() && actual.isSimilar(item))
                capacities[i] = Math.max(0, Math.min(limit, item.getMaxStackSize()) - item.getAmount());
        }
        int[] first = LootAllocation.allocate(actual.getAmount(), capacities);
        int remaining = actual.getAmount() - java.util.Arrays.stream(first).sum();
        for (int i = 0; i < after.length; i++) capacities[i] = after[i] == null || after[i].getType().isAir() ? limit : 0;
        int[] second = LootAllocation.allocate(remaining, capacities);
        int moved = actual.getAmount() - remaining + java.util.Arrays.stream(second).sum();
        if (moved <= 0) return;
        for (int i = 0; i < after.length; i++) {
            if (first[i] > 0) after[i].setAmount(after[i].getAmount() + first[i]);
            if (second[i] > 0) {
                after[i] = actual.clone();
                after[i].setAmount(second[i]);
            }
        }
        final ItemStack remainder = moved == actual.getAmount() ? null : actual.clone();
        if (remainder != null) remainder.setAmount(actual.getAmount() - moved);
        LootTransaction.Result result = LootTransaction.run(new LootTransaction.Steps() {
            @Override public void prepare() throws java.io.IOException {
                journal.prepare(evidence(search, slot, expected, remainder, before, after));
            }
            @Override public void debit() {
                target.getInventory().setItem(slot, remainder);
                if (!sameItem(target.getInventory().getItem(slot), remainder)) throw new IllegalStateException("source debit mismatch");
            }
            @Override public void credit() {
                actor.getInventory().setStorageContents(after);
                if (!sameStorage(actor.getInventory().getStorageContents(), after)
                        || !sameItem(target.getInventory().getItem(slot), remainder)) throw new IllegalStateException("transfer readback mismatch");
            }
            @Override public void rollbackCredit() {
                actor.getInventory().setStorageContents(before);
                if (!sameStorage(actor.getInventory().getStorageContents(), before)) throw new IllegalStateException("rollback destination mismatch");
            }
            @Override public void rollbackDebit() {
                target.getInventory().setItem(slot, expected.clone());
                if (!sameItem(target.getInventory().getItem(slot), expected)) throw new IllegalStateException("rollback source mismatch");
            }
            @Override public void saveSource() { target.saveData(); }
            @Override public void saveDestination() { actor.saveData(); }
            @Override public void complete() throws java.io.IOException { journal.complete(); }
        });
        if (!result.success()) {
            plugin.getLogger().severe("LOOT_PHASE_FAILURE " + result.phase());
            latchFault(search, slot, result.failure());
            return;
        }
        if (flag("looting.audit-log", true)) {
            plugin.getLogger().info("LOOT actor=" + actor.getUniqueId() + " target=" + target.getUniqueId()
                    + " slot=" + slot + " item=" + actual.getType() + " amount=" + moved);
        }
        refresh(search, target);
    }

    private void latchFault(Search search, int slot, Exception failure) {
        lootFault = true;
        plugin.getLogger().log(java.util.logging.Level.SEVERE,
                "LOOT_FAULT: review journal before restart; actor=" + search.actor + " target=" + search.target + " slot=" + slot, failure);
        for (Search active : new ArrayList<>(searches.values())) endSearch(active, true);
    }

    private static java.util.Properties evidence(Search search, int slot, ItemStack expected, ItemStack remainder,
                                                  ItemStack[] before, ItemStack[] after) {
        java.util.Properties record = new java.util.Properties();
        record.setProperty("id", UUID.randomUUID().toString());
        record.setProperty("created-at", java.time.Instant.now().toString());
        record.setProperty("actor", search.actor.toString());
        record.setProperty("target", search.target.toString());
        record.setProperty("source.slot", Integer.toString(slot));
        record.setProperty("source.before", encode(expected));
        record.setProperty("source.after", encode(remainder));
        for (int i = 0; i < before.length; i++) {
            if (!sameItem(before[i], after[i])) {
                record.setProperty("destination." + i + ".before", encode(before[i]));
                record.setProperty("destination." + i + ".after", encode(after[i]));
            }
        }
        return record;
    }

    private static String encode(ItemStack item) {
        return item == null || item.getType().isAir() ? "EMPTY"
                : java.util.Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    private static ItemStack[] copyStorage(ItemStack[] items) {
        return java.util.Arrays.stream(items).map(i -> i == null ? null : i.clone()).toArray(ItemStack[]::new);
    }

    private static boolean sameItem(ItemStack a, ItemStack b) {
        if (a == null || a.getType().isAir()) return b == null || b.getType().isAir();
        return a.equals(b);
    }

    private static boolean sameStorage(ItemStack[] a, ItemStack[] b) {
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) if (!sameItem(a[i], b[i])) return false;
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void dismount(EntityDismountEvent event) {
        if (event.isCancellable() && event.getEntity() instanceof Player target && isCarried(target)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void move(PlayerMoveEvent event) {
        if (!carries.containsKey(event.getPlayer().getUniqueId()) || event.getTo() == null) return;
        Location from = event.getFrom(), to = event.getTo();
        if (from.getBlockX() == to.getBlockX() && from.getBlockY() == to.getBlockY() && from.getBlockZ() == to.getBlockZ()
                && from.getWorld().equals(to.getWorld())) return;
        if (to.getWorld() == null || !to.getWorld().equals(from.getWorld())
                || !regions.allowed(to) || !regions.allowed(to.clone().add(0, 1, 0))
                || !to.getWorld().getWorldBorder().isInside(to)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof LootView) event.setCancelled(true);
    }

    @EventHandler
    public void close(InventoryCloseEvent event) {
        Search search = searches.get(event.getPlayer().getUniqueId());
        if (search != null && search.view != null && event.getInventory().getHolder() == search.view) endSearch(search, false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void damage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player p) onDamage(p);
    }

    // Called directly for KO damage intercepted and cancelled by the core.
    public void onDamage(Player p) {
        if (flag("carry.drop-on-damage", true)) {
            for (Carry carry : new ArrayList<>(carries.values())) {
                if (carry.actor().equals(p.getUniqueId()) || carry.target().equals(p.getUniqueId())) release(carry);
            }
        }
        if (flag("looting.cancel-on-damage", true)) {
            for (Search search : new ArrayList<>(searches.values())) {
                if (search.actor.equals(p.getUniqueId()) || search.target.equals(p.getUniqueId())) endSearch(search, true);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void sneak(PlayerToggleSneakEvent event) {
        Carry carry = carries.get(event.getPlayer().getUniqueId());
        if (carry != null && event.isSneaking()) release(carry);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void teleport(PlayerTeleportEvent event) {
        if (carries.containsKey(event.getPlayer().getUniqueId()) || isCarried(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void sprint(PlayerToggleSprintEvent event) {
        if (event.isSprinting() && carries.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void glide(EntityToggleGlideEvent event) {
        if (event.isGliding() && event.getEntity() instanceof Player p && carries.containsKey(p.getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void flight(PlayerToggleFlightEvent event) {
        if (event.isFlying() && carries.containsKey(event.getPlayer().getUniqueId())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void quit(PlayerQuitEvent event) { finishFor(event.getPlayer()); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void world(PlayerChangedWorldEvent event) { finishFor(event.getPlayer()); }
}
