package dev.cadera.cdrknockout.core;

import java.util.List;

enum RecoveryPolicy {
    WAIT, CURRENT, RESTORE;

    static RecoveryPolicy decide(boolean enabled, boolean authenticated, String current,
                                 String stored, List<String> gateways, boolean restore) {
        if (!enabled || !authenticated) return WAIT;
        // The RP gateway owns the spawn point, including the one-hour resume limit.
        for (String gateway : gateways) {
            if (gateway.equalsIgnoreCase(stored) || gateway.equalsIgnoreCase(current)) {
                return current.equalsIgnoreCase(stored) ? CURRENT : WAIT;
            }
        }
        return restore ? RESTORE : CURRENT;
    }
}
