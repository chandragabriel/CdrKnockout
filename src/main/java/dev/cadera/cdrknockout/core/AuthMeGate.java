package dev.cadera.cdrknockout.core;

import java.lang.reflect.Method;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Optional integration. Only accessed on the main server thread. */
final class AuthMeGate {
    private final Plugin owner;
    private Plugin provider;
    private Method instance;
    private Method check;
    private boolean warned;

    AuthMeGate(Plugin owner) {
        this.owner = owner;
    }

    boolean ready(Player player) {
        if (!owner.getConfig().getBoolean("stability.persistence.wait-for-authme", true)) return true;
        Plugin auth = owner.getServer().getPluginManager().getPlugin("AuthMe");
        if (auth == null) return true;
        if (!auth.isEnabled()) return false;
        try {
            if (provider != auth) {
                Class<?> api = Class.forName("fr.xephi.authme.api.v3.AuthMeApi", true,
                        auth.getClass().getClassLoader());
                instance = api.getMethod("getInstance");
                check = api.getMethod("isAuthenticated", Player.class);
                provider = auth;
            }
            boolean ready = Boolean.TRUE.equals(check.invoke(instance.invoke(null), player));
            warned = false;
            return ready;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (!warned) owner.getLogger().warning("AuthMe unavailable, delaying KO and carry. " + failure);
            warned = true;
            return false;
        }
    }
}
