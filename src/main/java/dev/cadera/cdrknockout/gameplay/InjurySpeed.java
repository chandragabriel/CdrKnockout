package dev.cadera.cdrknockout.gameplay;

import java.util.ArrayList;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.plugin.Plugin;

/** Only touch this module's transient modifier, never a carry or skill bonus. */
final class InjurySpeed {
    private final NamespacedKey key;

    InjurySpeed(Plugin plugin) { key = new NamespacedKey(plugin, "injury_speed"); }

    void apply(Player p, double loss) {
        AttributeInstance a = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (a != null) a.addTransientModifier(new AttributeModifier(key, -loss,
                AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
    }

    void remove(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.MOVEMENT_SPEED);
        if (a == null) return;
        for (AttributeModifier modifier : new ArrayList<>(a.getModifiers())) {
            if (key.equals(modifier.getKey())) a.removeModifier(modifier);
        }
    }
}
