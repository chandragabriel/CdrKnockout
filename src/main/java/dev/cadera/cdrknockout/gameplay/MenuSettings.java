package dev.cadera.cdrknockout.gameplay;

import java.util.*;
import org.bukkit.configuration.ConfigurationSection;

final class MenuSettings {
    private static final String ROOT = "knockout.worlds.";
    static final String DURATION = "knockout.duration-seconds";
    static final String MED = "gameplay.medical.";
    record Feature(String path, String label) {}
    static final List<Feature> FEATURES = List.of(
        new Feature("knockout.enabled", "Knockout"),
        new Feature("knockout.bleedout.enabled", "Batas waktu KO"),
        new Feature("knockout.bleedout.giveup.enabled", "Menyerah"),
        new Feature("revive.enabled", "Revive"),
        new Feature("gameplay.self-revive.enabled", "Self revive"),
        new Feature("execution.enabled", "Eksekusi"),
        new Feature("carry.enabled", "Gendong korban"),
        new Feature("looting.enabled", "Penjarahan"),
        new Feature("gameplay.distress.enabled", "Sinyal bantuan"),
        new Feature(MED + "enabled", "Sistem medis"),
        new Feature(MED + "injury.enabled", "Cedera"),
        new Feature(MED + "examination.enabled", "Pemeriksaan"),
        new Feature(MED + "medkit.enabled", "Medical Kit"),
        new Feature(MED + "hospital.enabled", "Rumah sakit")
    );

    static int slot(int index) { return 10 + index / 7 * 9 + index % 7; }
    static int lastPage(int count) { return Math.max(0, (count - 1) / 28); }

    static void duration(ConfigurationSection c, int delta) {
        long current = c.getLong(DURATION, 60);
        if (current < 1 || current > 86400) throw new IllegalArgumentException("Durasi di luar batas menu.");
        c.set(DURATION, Math.clamp(current + delta, 1, 86400));
    }

    static void world(ConfigurationSection c, String name, boolean enable) {
        String mode = c.getString(ROOT + "mode", "ALL").trim().toUpperCase(Locale.ROOT);
        List<String> excluded = new ArrayList<>(c.getStringList(ROOT + "excluded"));
        List<String> list = new ArrayList<>(c.getStringList(ROOT + "list"));
        excluded.removeIf(name::equalsIgnoreCase);
        switch (mode) {
            case "ALL" -> { if (!enable) excluded.add(name); }
            case "WHITELIST", "BLACKLIST" -> {
                list.removeIf(name::equalsIgnoreCase);
                if (enable == mode.equals("WHITELIST")) list.add(name);
                c.set(ROOT + "list", list);
            }
            default -> throw new IllegalArgumentException("Mode world tidak dikenal.");
        }
        c.set(ROOT + "excluded", excluded);
    }

    static boolean matches(ConfigurationSection disk, ConfigurationSection live) {
        for (String key : List.of(DURATION, ROOT+"mode", ROOT+"list", ROOT+"excluded", "config-version")) {
            if (!Objects.equals(disk.get(key),live.get(key))) return false;
        }
        for (Feature f : FEATURES) if (!Objects.equals(disk.get(f.path()), live.get(f.path()))) return false;
        return true;
    }

    static boolean validClick(boolean owner, boolean busy, boolean left, int slot) {
        return owner && !busy && left && slot >= 0 && slot < 54;
    }
}
