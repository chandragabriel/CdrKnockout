package dev.cadera.cdrknockout.revive;

import dev.cadera.cdrknockout.CdrKnockoutPlugin;
import dev.cadera.cdrknockout.platform.ClientPlatform;
import dev.cadera.cdrknockout.platform.ClientPlatformResolver;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.entity.Player;

import java.util.Locale;

/** Optional resource-pack rendering. The plugin never forces/replaces a server's pack. */
public final class ReviveHud {
    public static final int STAGES = 20;
    public static final int FIRST_GLYPH = 0xE600;
    private static final Key FONT = Key.key("cdrknockout", "revive");
    private static final String CONFIG = "revive.display.actionbar.custom-hud.";
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private final CdrKnockoutPlugin plugin;
    private final ClientPlatformResolver platforms;

    public ReviveHud(CdrKnockoutPlugin plugin, ClientPlatformResolver platforms) {
        this.plugin = plugin;
        this.platforms = platforms;
    }

    public static int stage(double progress) {
        if (!Double.isFinite(progress)) {
            return 0;
        }
        return (int) Math.floor(Math.max(0.0, Math.min(1.0, progress)) * STAGES);
    }

    public Component render(Player player, double progress, String fallbackBar) {
        boolean javaEnabled = plugin.getConfig().getBoolean(CONFIG + "java-enabled", false);
        boolean bedrockEnabled = plugin.getConfig().getBoolean(CONFIG + "bedrock-enabled", false);
        if (javaEnabled || bedrockEnabled) {
            ClientPlatform platform = platforms.resolve(player);
            int frame = stage(progress);
            if (platform == ClientPlatform.BEDROCK && bedrockEnabled) {
                return Component.text(String.format(Locale.ROOT, "CDRKO_REVIVE_%02d", frame));
            }
            if (javaEnabled && (platform == ClientPlatform.JAVA
                    || (platform == ClientPlatform.UNKNOWN
                    && plugin.getConfig().getBoolean(CONFIG + "allow-unknown-java", false)))) {
                return Component.text(Character.toString(FIRST_GLYPH + frame))
                        .font(FONT).color(NamedTextColor.WHITE);
            }
        }
        return LEGACY.deserialize("&a&lREVIVE &r" + fallbackBar);
    }
}
