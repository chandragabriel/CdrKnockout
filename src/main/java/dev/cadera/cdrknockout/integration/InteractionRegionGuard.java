package dev.cadera.cdrknockout.integration;

import dev.cadera.cdrknockout.CdrKnockoutPlugin;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;
import java.lang.reflect.Method;

/** Conservative optional adapters; never grant bypass or infer region trust. */
public final class InteractionRegionGuard {
    private final CdrKnockoutPlugin plugin;
    private Plugin wgPlugin, gpPlugin;
    private Query wg, gp;
    private boolean wgFailed, gpFailed;

    @FunctionalInterface private interface Query { boolean clear(Location loc) throws ReflectiveOperationException; }

    public InteractionRegionGuard(CdrKnockoutPlugin plugin) { this.plugin = plugin; }

    private boolean enabled(String name) { return plugin.getConfig().getBoolean("interaction-protection." + name, true); }
    private Plugin lookup(String name) { return plugin.getServer().getPluginManager().getPlugin(name); }
    private boolean required() { return plugin.getConfig().getBoolean("interaction-protection.require-provider", false); }

    private void bind() {
        Plugin w = enabled("worldguard") ? lookup("WorldGuard") : null;
        Plugin g = enabled("griefprevention") ? lookup("GriefPrevention") : null;
        if (w != wgPlugin) {
            wgPlugin = w; wg = null; wgFailed = false;
            if (w != null) try { wg = worldGuard(w); } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                wgFailed = true; plugin.getLogger().warning("WorldGuard interaction hook failed: " + e);
            }
        }
        if (g != gpPlugin) {
            gpPlugin = g; gp = null; gpFailed = false;
            if (g != null) try { gp = griefPrevention(g); } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                gpFailed = true; plugin.getLogger().warning("GriefPrevention interaction hook failed: " + e);
            }
        }
    }

    public boolean allowed(Location loc) {
        bind();
        if (loc == null || loc.getWorld() == null || wgFailed || gpFailed) return false;
        if (required() && wgPlugin == null && gpPlugin == null) return false;
        if (wgPlugin != null) {
            if (!wgPlugin.isEnabled() || wg == null) return false;
            try { if (!wg.clear(loc)) return false; }
            catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                wgFailed = true; plugin.getLogger().warning("WorldGuard interaction query failed: " + e); return false;
            }
        }
        if (gpPlugin != null) {
            if (!gpPlugin.isEnabled() || gp == null) return false;
            try { if (!gp.clear(loc)) return false; }
            catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                gpFailed = true; plugin.getLogger().warning("GriefPrevention interaction query failed: " + e); return false;
            }
        }
        return true;
    }

    public String status() {
        bind();
        return "WG=" + state(wgPlugin, wg, wgFailed) + ", GP=" + state(gpPlugin, gp, gpFailed)
                + (required() && wgPlugin == null && gpPlugin == null ? ", MISSING_REQUIRED" : "");
    }

    private String state(Plugin p, Query query, boolean failed) {
        return p == null ? "ABSENT_OR_DISABLED_BY_CONFIG" : failed || !p.isEnabled() || query == null ? "FAILED" : "BOUND_UNQUALIFIED";
    }

    private static Query worldGuard(Plugin p) throws ReflectiveOperationException {
        ClassLoader cl = p.getClass().getClassLoader();
        Class<?> wgClass = cl.loadClass("com.sk89q.worldguard.WorldGuard");
        Class<?> platform = cl.loadClass("com.sk89q.worldguard.internal.platform.WorldGuardPlatform");
        Class<?> container = cl.loadClass("com.sk89q.worldguard.protection.regions.RegionContainer");
        Class<?> queryClass = cl.loadClass("com.sk89q.worldguard.protection.regions.RegionQuery");
        Class<?> set = cl.loadClass("com.sk89q.worldguard.protection.ApplicableRegionSet");
        Class<?> weLocation = cl.loadClass("com.sk89q.worldedit.util.Location");
        Method adapt = cl.loadClass("com.sk89q.worldedit.bukkit.BukkitAdapter").getMethod("adapt", Location.class);
        Object instance = wgClass.getMethod("getInstance").invoke(null);
        Object plat = wgClass.getMethod("getPlatform").invoke(instance);
        Object regions = platform.getMethod("getRegionContainer").invoke(plat);
        Object query = container.getMethod("createQuery").invoke(regions);
        Method applicable = queryClass.getMethod("getApplicableRegions", weLocation);
        Method virtual = set.getMethod("isVirtual");
        Method size = set.getMethod("size");
        return loc -> {
            Object result = applicable.invoke(query, adapt.invoke(null, loc));
            return !Boolean.TRUE.equals(virtual.invoke(result)) && ((Number) size.invoke(result)).intValue() == 0;
        };
    }

    private static Query griefPrevention(Plugin p) throws ReflectiveOperationException {
        ClassLoader cl = p.getClass().getClassLoader();
        Class<?> claim = cl.loadClass("me.ryanhamshire.GriefPrevention.Claim");
        Class<?> storeClass = cl.loadClass("me.ryanhamshire.GriefPrevention.DataStore");
        Object store = p.getClass().getField("dataStore").get(p);
        if (store == null) throw new IllegalStateException("claim datastore not ready");
        Method getClaim = storeClass.getMethod("getClaimAt", Location.class, boolean.class, claim);
        return loc -> getClaim.invoke(store, loc, true, null) == null;
    }
}
