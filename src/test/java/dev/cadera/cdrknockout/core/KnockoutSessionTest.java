package dev.cadera.cdrknockout.core;

import org.bukkit.Location;
import org.junit.jupiter.api.Test;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class KnockoutSessionTest {
    private KnockoutSession session(long expires) {
        return new KnockoutSession(UUID.randomUUID(), 1000, expires,
                new Location(null, 1, 64, 2), false, false, Map.of(), Set.of());
    }

    @Test void carryingChangesAnchorWithoutResettingBleedout() {
        var s = session(61000);
        Location moved = new Location(null, 8, 64, 9);
        s.updateAnchor(moved);
        moved.setX(99);
        assertEquals(8.0, s.anchor().getX());
        assertEquals(61000, s.expiresAtMillis());
        assertEquals(50, s.remainingSeconds(11000));
    }

    @Test void offlineTimeCountsWhenConfigured() {
        var s = session(61000);
        s.markOffline(11000);
        s.resume(31000, true);
        assertEquals(30, s.remainingSeconds(31000));
        assertEquals(0, s.offlineSinceMillis());
    }

    @Test void offlinePauseDoesNotResetRemainingTime() {
        var s = session(61000);
        s.markOffline(11000);
        s.markOffline(12000);
        s.resume(31000, false);
        assertEquals(50, s.remainingSeconds(31000));
        s.resume(41000, false);
        assertEquals(40, s.remainingSeconds(41000));
    }

    @Test void infiniteBleedoutStaysInfinite() {
        var s = session(Long.MAX_VALUE);
        s.markOffline(11000);
        s.resume(31000, false);
        assertEquals(Long.MAX_VALUE, s.reduceRemainingMillis(999999, 31000));
    }

    @Test void damageNeverMakesRemainingNegative() {
        var s = session(61000);
        assertEquals(0, s.reduceRemainingMillis(100000, 11000));
        assertEquals(0, s.remainingSeconds(12000));
    }

    @Test void displayResumesAfterChannel() {
        var s = session(61000);
        assertTrue(s.shouldRefreshDisplay(60));
        assertFalse(s.shouldRefreshDisplay(60));
        s.invalidateDisplay();
        assertTrue(s.shouldRefreshDisplay(60));
    }
}
