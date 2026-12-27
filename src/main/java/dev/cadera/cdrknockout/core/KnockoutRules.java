package dev.cadera.cdrknockout.core;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import org.bukkit.configuration.ConfigurationSection;

/** Immutable snapshot, replaced on runtime reload. */
record KnockoutRules(String mode, Set<String> worlds, Set<String> excluded,
                     Set<String> ignoredModes, Set<String> ignoredCauses,
                     List<String> gateways, List<Integer> thresholds) {
    static KnockoutRules read(ConfigurationSection config) {
        List<Integer> warnings = config.getIntegerList("knockout.bleedout.warnings.thresholds-seconds");
        return new KnockoutRules(
                config.getString("knockout.worlds.mode", "ALL").trim().toUpperCase(Locale.ROOT),
                names(config, "knockout.worlds.list"), names(config, "knockout.worlds.excluded"),
                names(config, "knockout.ignored-gamemodes"), names(config, "knockout.ignored-damage-causes"),
                List.copyOf(config.getStringList("stability.persistence.gateway-worlds")),
                warnings.isEmpty() ? List.of(30, 10, 5) : List.copyOf(warnings));
    }

    boolean allows(String world) {
        if (excluded.contains(world)) return false;
        return switch (mode) {
            case "WHITELIST" -> worlds.contains(world);
            case "BLACKLIST" -> !worlds.contains(world);
            default -> true;
        };
    }

    private static Set<String> names(ConfigurationSection config, String path) {
        var result = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        result.addAll(config.getStringList(path));
        return Collections.unmodifiableSet(result);
    }
}
