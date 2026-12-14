package dev.cadera.cdrknockout.gameplay;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Main-thread exclusive two-party reservations. */
final class InteractionLocks {
    private final Map<UUID, UUID> partners = new HashMap<>();

    boolean acquire(UUID actor, UUID target) {
        if (actor.equals(target) || busy(actor) || busy(target)) return false;
        partners.put(actor, target);
        partners.put(target, actor);
        return true;
    }

    boolean busy(UUID player) {
        return partners.containsKey(player);
    }

    void release(UUID actor, UUID target) {
        partners.remove(actor, target);
        partners.remove(target, actor);
    }
}
