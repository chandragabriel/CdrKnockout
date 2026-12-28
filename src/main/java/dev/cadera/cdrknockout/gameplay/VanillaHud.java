package dev.cadera.cdrknockout.gameplay;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

public final class VanillaHud {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    public static final String OLD_KO = "&c&lKNOCKED &8| &fBleedout: &c%time%s";

    private VanillaHud() {}

    public static String clock(long seconds) {
        if (seconds == Long.MAX_VALUE) return "∞";
        seconds = Math.max(0L, seconds);
        return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
    }

    public static int percent(double progress) {
        return Double.isFinite(progress) ? (int)Math.floor(Math.clamp(progress,0,1)*100) : 0;
    }

    public static String bar(double progress, int segments, String color) {
        int size = Math.clamp(segments,5,24);
        int filled = Double.isFinite(progress) ? (int)Math.floor(Math.clamp(progress,0,1)*size) : 0;
        return color + "▌".repeat(filled) + "&8" + "▌".repeat(size-filled);
    }

    public static Component knockout(long left, long critical, String template) {
        if (!OLD_KO.equals(template)) {
            return LEGACY.deserialize(template.replace("%clock%",clock(left))
                    .replace("%time%",left == Long.MAX_VALUE ? "∞" : Long.toString(left)));
        }
        return LEGACY.deserialize((left <= critical ? "&c♥ KRITIS" : "&6♥ KO") + " &8• &f" + clock(left));
    }

    public static long interval(long base, long left, long critical, boolean accelerate) {
        return Math.max(200L, accelerate && left <= critical / 2 ? base / 2 : base);
    }

    public static Component injury(long ms) {
        return LEGACY.deserialize("&6✚ Cedera &8• &f" + clock((ms+999L)/1000L));
    }

    public static Component treatment(double progress) {
        return LEGACY.deserialize("&6✚ Rawat &r" + bar(progress,10,"&6") + " &f" + percent(progress) + "%");
    }
}
