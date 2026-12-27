package fr.xephi.authme.api.v3;

import org.bukkit.entity.Player;

/** Test double exercised through the production reflection path, never bundled. */
public final class AuthMeApi {
    private static final AuthMeApi INSTANCE = new AuthMeApi();
    public static AuthMeApi getInstance() { return INSTANCE; }
    public boolean isAuthenticated(Player player) {
        return player.hasPermission("fixture.authenticated");
    }
}
