package dev.cadera.cdrknockout.gameplay;

import dev.cadera.cdrknockout.CdrKnockoutPlugin;
import dev.cadera.cdrknockout.core.KnockoutManager;
import dev.cadera.cdrknockout.util.AtomicYamlStorage;
import java.io.File;
import java.util.*;
import java.util.function.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;

public final class KnockoutMenus implements Listener {
    private static final String SETTINGS = "cdrknockout.admin.settings";
    private static final String HOSPITAL = "cdrknockout.hospital.admin";
    private static final String CMD = "cdrknockout.command.";
    private final CdrKnockoutPlugin plugin;
    private final KnockoutManager ko;
    private final MedicalService medical;
    private final MedicalKitItems kits;
    private int revision;

    public KnockoutMenus(CdrKnockoutPlugin plugin, KnockoutManager ko, MedicalService medical, MedicalKitItems kits) {
        this.plugin = plugin;
        this.ko = ko;
        this.medical = medical;
        this.kits = kits;
    }

    private static Component label(String value, int color) {
        return Component.text(value, TextColor.color(color)).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack icon(Material type, String name, String... lore) {
        ItemStack item = new ItemStack(type);
        var meta = item.getItemMeta();
        meta.displayName(label(name, 0xDBC08A));
        if (lore.length > 0) meta.lore(Arrays.stream(lore).map(s -> label(s, 0xE8E2D6)).toList());
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
        return item;
    }

    private final class Menu implements InventoryHolder {
        final Player viewer;
        final boolean admin;
        final int version = revision;
        final Inventory inventory;
        final Map<Integer, Runnable> actions = new HashMap<>();
        boolean busy;

        Menu(Player viewer, boolean admin, String title) {
            this.viewer = viewer;
            this.admin = admin;
            inventory = Bukkit.createInventory(this, 54, label("✦  " + title, 0x453724));
            ItemStack border = icon(Material.GRAY_STAINED_GLASS_PANE, " ");
            for (int i = 0; i < 54; i++) {
                if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) inventory.setItem(i, border);
            }
            button(53, Material.BARRIER, "Tutup", viewer::closeInventory);
        }
        @Override public Inventory getInventory() { return inventory; }
        void button(int slot, Material mat, String title, Runnable action, String... lore) {
            inventory.setItem(slot, icon(mat, title, lore));
            if (action != null) actions.put(slot, action);
        }
        void show() {
            if (allowed(viewer, admin)) viewer.openInventory(inventory);
            else reject(viewer);
        }
    }

    private boolean allowed(Player p, boolean admin) {
        if (!p.isOnline() || p.isDead() || !ko.authenticated(p) || ko.isKnocked(p)
                || ko.hasPersistedKnockout(p) || ko.isDeathInProgress(p) || ko.interactionBusy(p)) return false;
        if (admin) return p.hasPermission("cdrknockout.command") && p.hasPermission(CMD + "admin");
        return medical.medic(p) && ko.isWorldEnabled(p.getWorld())
                && plugin.getConfig().getBoolean(MenuSettings.MED + "enabled", true);
    }

    private void reject(Player p) {
        p.closeInventory();
        p.sendMessage("§7Menu tidak tersedia. Periksa izin, status dan world.");
    }

    public void closeAll() {
        revision++;
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void drag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void click(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        boolean cancelled = e.isCancelled();
        e.setCancelled(true);
        int slot = e.getRawSlot();
        Player p = menu.viewer;
        if (cancelled || !MenuSettings.validClick(p == e.getWhoClicked(), menu.busy,
                e.getClick() == ClickType.LEFT, slot)) return;
        Runnable action = menu.actions.get(slot);
        if (action == null) return;
        menu.busy = true;
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder() != menu) return;
            try {
                if (menu.version != revision || !allowed(p, menu.admin)) reject(p);
                else action.run();
            } finally {
                menu.busy = false;
            }
        });
    }

    public void doctor(Player p) { patients(p, false, false, 0); }

    public void admin(Player p) {
        if (!allowed(p, true)) { reject(p); return; }
        Menu m = new Menu(p, true, "CdrKnockout  •  Admin");
        m.button(4, Material.CLOCK, "Durasi KO", null,
                plugin.getConfig().getLong(MenuSettings.DURATION, 60) + " detik");
        m.button(20, Material.RED_BED, "KO dan cedera", () -> patients(p,true,false,0), "Lihat pasien online");
        m.button(22, Material.PLAYER_HEAD, "Semua pemain", () -> patients(p,true,true,0), "Pilih pemain untuk tindakan");
        m.button(24, Material.BEACON, "Rumah sakit", () -> hospital(p),
                p.getWorld().getName(), medical.hospitalInfo(p.getWorld()));
        if (p.hasPermission(SETTINGS)) {
            m.button(30, Material.REPEATER, "Fitur dan durasi", () -> settings(p));
            m.button(32, Material.GRASS_BLOCK, "World aktif", () -> worlds(p, 0));
        }
        if (p.hasPermission(CMD + "reload")) m.button(49, Material.COMPASS, "Muat ulang konfigurasi",
                () -> confirm(p,true,"Muat ulang konfigurasi",() -> admin(p),() -> {
                    p.closeInventory();
                    p.performCommand("cdrko reload");
                }), "Mengakhiri interaksi carry dan pencarian");
        m.show();
    }

    private void paging(Menu m, int page, int last, IntConsumer open, Runnable back) {
        if (back != null) m.button(45, Material.OAK_DOOR, "Kembali", back);
        if (page > 0) m.button(47, Material.ARROW, "Sebelumnya", () -> open.accept(page-1));
        m.button(49, Material.COMPASS, "Perbarui  •  " + (page+1) + "/" + (last+1), () -> open.accept(page));
        if (page < last) m.button(51, Material.ARROW, "Berikutnya", () -> open.accept(page+1));
    }

    private boolean visible(Player p, Player t, boolean admin) {
        return t != null && t.isOnline() && !t.isDead() && p.canSee(t) && ko.authenticated(t)
                && (admin || (!p.equals(t) && medical.reachable(p,t)));
    }

    private void patients(Player p, boolean admin, boolean all, int requested) {
        if (!allowed(p,admin)) { reject(p); return; }
        Menu m = new Menu(p,admin,admin ? (all ? "Semua pemain" : "KO dan cedera") : "Medis  •  Pasien sekitar");
        var source = admin ? plugin.getServer().getOnlinePlayers().stream()
                : p.getNearbyEntities(10,10,10).stream().filter(Player.class::isInstance).map(Player.class::cast);
        var players = source.filter(t -> visible(p,t,admin))
                .filter(t -> all || ko.isKnocked(t) || medical.remaining(t) > 0)
                .sorted(Comparator.comparing((Player t) -> !ko.isKnocked(t))
                        .thenComparingDouble(t -> admin ? 0 : t.getLocation().distanceSquared(p.getLocation()))
                        .thenComparing(Player::getName)).toList();
        int last = MenuSettings.lastPage(players.size()), page = Math.min(last,requested);
        Runnable refresh = () -> patients(p,admin,all,page);
        if (!admin) {
            int count = 0;
            for (ItemStack item : p.getInventory().getContents()) if (kits.isMedicalKit(item)) count += item.getAmount();
            m.button(4,Material.BUNDLE,"Medical Kit  •  " + count, null,
                    !medical.enabled("medkit") ? "Kit nonaktif" : kits.isEligibleMedic(p) ? "Siap di tangan utama" : "Pegang kit untuk revive",
                    "Rawat cedera tidak memakai kit");
        }
        if (players.isEmpty()) m.button(22,Material.PAPER,"Tidak ada pasien",refresh,
                admin ? "Klik untuk memperbarui" : "Dekati pasien yang terlihat lalu klik");
        for (int i = 0; i < 28 && page*28+i < players.size(); i++) {
            Player t = players.get(page*28+i);
            UUID id = t.getUniqueId();
            String info = admin || medical.enabled("examination") ? medical.status(t) : "Pemeriksaan nonaktif";
            m.button(MenuSettings.slot(i),ko.isKnocked(t) ? Material.RED_BED :
                    medical.remaining(t)>0 ? Material.HONEY_BOTTLE : Material.PLAYER_HEAD, t.getName(),
                    () -> detail(p,id,admin,refresh), info, admin ? t.getWorld().getName() :
                    String.format(Locale.ROOT,"Jarak %.1f blok",p.getLocation().distance(t.getLocation())), "Klik untuk membuka");
        }
        paging(m,page,last,n -> patients(p,admin,all,n),admin ? () -> admin(p) : null);
        m.show();
    }

    private void detail(Player p, UUID id, boolean admin, Runnable back) {
        Player t = plugin.getServer().getPlayer(id);
        if (!visible(p,t,admin)) { back.run(); return; }
        Menu m = new Menu(p,admin,"Pasien  •  "+t.getName());
        Runnable refresh = () -> detail(p,id,admin,back);
        m.button(4,Material.WRITABLE_BOOK,"Kondisi pasien",refresh,
                admin || medical.enabled("examination") ? medical.status(t) : "Pemeriksaan nonaktif",
                "Klik untuk memperbarui");
        if (!admin && medical.enabled("injury") && medical.remaining(t)>0 && !ko.isKnocked(t)) {
            m.button(22,Material.HONEY_BOTTLE,"Rawat cedera",() -> {
                if (plugin.getServer().getPlayer(id) != t || !visible(p,t,false)) { back.run(); return; }
                p.sendMessage("§6Medis §7• §f"+medical.handle(p,new String[]{"rawat", t.getName()}));
                if (medical.treating(p)) p.closeInventory();
                else back.run();
            }, "Tanpa konsumsi kit");
        } else if (!admin && ko.isKnocked(t)) {
            m.button(22,Material.TOTEM_OF_UNDYING,"Revive di dekat pasien",p::closeInventory,"Tutup menu dan ikuti aturan revive");
        } else if (admin) {
            boolean down = ko.isKnocked(t);
            String sub = down ? "revive" : "knockout";
            String title = (down ? "Revive " : "Paksa KO ") + t.getName();
            var expected = ko.getSession(t);
            if (p.hasPermission(CMD+sub)) m.button(22,down ? Material.TOTEM_OF_UNDYING : Material.IRON_SWORD,
                    title,() -> confirm(p,true,title,refresh,() -> {
                        if (plugin.getServer().getPlayer(id) != t || !visible(p,t,true)
                                || expected != ko.getSession(t) || !p.hasPermission(CMD+sub)) { back.run(); return; }
                        p.closeInventory();
                        p.performCommand("cdrko "+sub+" "+t.getName());
                    }), down ? "Pasien akan mengalami cedera sesuai config" : "Tindakan admin melewati filter world");
        }
        m.button(45,Material.OAK_DOOR,"Kembali",back);
        m.show();
    }

    private void confirm(Player p, boolean admin, String title, Runnable back, Runnable action) {
        Menu m = new Menu(p,admin,"Konfirmasi");
        m.button(13,Material.PAPER,title,null);
        m.button(30,Material.LIME_TERRACOTTA,"Ya, lanjutkan",action);
        m.button(32,Material.RED_TERRACOTTA,"Batal",back);
        m.show();
    }

    private void hospital(Player p) {
        World world = p.getWorld();
        Menu m = new Menu(p,true,"Rumah sakit");
        m.button(4,Material.BEACON,world.getName(),null,medical.hospitalInfo(world));
        if (p.hasPermission(HOSPITAL)) {
            for (boolean remove : new boolean[]{false,true}) {
                String title = remove ? "Hapus titik RS" : "Simpan posisi sekarang";
                m.button(remove ? 24 : 20,remove ? Material.LAVA_BUCKET : Material.COMPASS,title,
                        () -> confirm(p,true,title+" • "+world.getName(),() -> hospital(p),() -> {
                            if (!world.equals(p.getWorld()) || !p.hasPermission(HOSPITAL)) { reject(p); return; }
                            p.sendMessage("§6Medis §7• §f"+medical.handle(p,new String[]{remove ? "hapusrs" : "setrs"}));
                            hospital(p);
                        }), world.getName());
            }
        }
        m.button(45,Material.OAK_DOOR,"Kembali",() -> admin(p));
        m.show();
    }

    private void settings(Player p) {
        if (!p.hasPermission(SETTINGS)) { reject(p); return; }
        Menu m = new Menu(p,true,"Fitur dan durasi");
        var config = plugin.getConfig();
        int i = 0;
        for (var feature : MenuSettings.FEATURES) {
            boolean active = config.getBoolean(feature.path(),true);
            String title = feature.label();
            m.button(MenuSettings.slot(i++),active ? Material.LIME_DYE : Material.GRAY_DYE,title,
                    () -> edit(p,(active ? "Matikan " : "Aktifkan ")+title,() -> settings(p),
                            yaml -> yaml.set(feature.path(),!active)),
                    active ? "Aktif" : "Nonaktif", "Klik untuk mengubah");
        }
        long duration = config.getLong(MenuSettings.DURATION,60);
        m.button(31,Material.CLOCK,"Durasi KO",null,duration+" detik","Berlaku untuk KO berikutnya");
        for (int delta : new int[]{-30,-5,5,30}) {
            m.button(switch(delta) { case -30 -> 29; case -5 -> 30; case 5 -> 32; default -> 33; },
                    Material.ARROW,(delta>0 ? "+" : "") + delta + " detik",
                    () -> edit(p,"Durasi KO • "+Math.clamp(duration+delta,1,86400)+" detik",
                            () -> settings(p),yaml -> MenuSettings.duration(yaml,delta)));
        }
        m.button(45,Material.OAK_DOOR,"Kembali",() -> admin(p));
        m.button(49,Material.BOOK,"Perubahan memuat ulang config",null,"Carry dan pencarian akan dihentikan",
                "Modul turunan memerlukan fitur induk aktif");
        m.show();
    }

    private void worlds(Player p, int requested) {
        if (!p.hasPermission(SETTINGS)) { reject(p); return; }
        Menu m = new Menu(p,true,"World knockout");
        List<World> worlds = plugin.getServer().getWorlds();
        int last = MenuSettings.lastPage(worlds.size()), page = Math.min(last,requested);
        m.button(4,Material.MAP,plugin.getConfig().getString("knockout.worlds.mode","ALL"),null,
                "Hanya world yang sedang dimuat", "Pengaturan RTP tetap terpisah");
        for (int i=0; i<28 && page*28+i<worlds.size(); i++) {
            World w = worlds.get(page*28+i);
            boolean active = ko.isWorldEnabled(w);
            String name = w.getName();
            m.button(MenuSettings.slot(i),active ? Material.GRASS_BLOCK : Material.DIRT,name,
                    () -> edit(p,(active ? "Nonaktifkan KO di " : "Aktifkan KO di ")+name,
                            () -> worlds(p,page),yaml -> MenuSettings.world(yaml,name,!active)),
                    active ? "KO aktif" : "KO nonaktif", "Tidak membatalkan sesi berjalan");
        }
        paging(m,page,last,n -> worlds(p,n),() -> admin(p));
        m.show();
    }

    private void edit(Player p, String title, Runnable back, Consumer<YamlConfiguration> change) {
        confirm(p,true,title,back,() -> {
            if (!p.hasPermission(SETTINGS)) { reject(p); return; }
            File file = new File(plugin.getDataFolder(),"config.yml");
            boolean saved = false;
            try {
                YamlConfiguration next = new YamlConfiguration();
                next.load(file);
                if (!MenuSettings.matches(next,plugin.getConfig())) {
                    p.sendMessage("§eConfig berubah. Jalankan /cdrko reload dahulu.");
                    p.closeInventory();
                    return;
                }
                change.accept(next);
                saved = AtomicYamlStorage.save(next,file,plugin.getLogger());
                if (!saved) { p.sendMessage("§cGagal menyimpan config."); return; }
                plugin.reloadRuntimeConfig();
                p.sendMessage("§6CdrKnockout §7• §f"+title);
                back.run();
            } catch (Exception ex) {
                plugin.getLogger().warning("Menu config: "+ex);
                p.sendMessage(saved ? "§cFile tersimpan, tetapi reload gagal. Periksa log." : "§cPerubahan dibatalkan. Periksa config.");
                p.closeInventory();
            }
        });
    }
}
