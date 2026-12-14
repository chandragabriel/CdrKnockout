package dev.cadera.cdrknockout.gameplay;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class InteractionLocksTest {
    @Test void excludesConflictingActorsAndTargets() {
        var locks = new InteractionLocks();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        assertFalse(locks.acquire(a, a));
        assertTrue(locks.acquire(a, b));
        assertFalse(locks.acquire(c, b));
        assertFalse(locks.acquire(b, c));
        assertFalse(locks.acquire(a, c));
        assertTrue(locks.busy(a));
        assertTrue(locks.busy(b));
        locks.release(a, b);
        assertFalse(locks.busy(a));
        assertFalse(locks.busy(b));
        assertTrue(locks.acquire(c, b));
        locks.release(a, b);
        assertTrue(locks.busy(b));
        assertTrue(locks.busy(c));
    }
}
