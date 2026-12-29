package dev.cadera.cdrknockout.core;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static dev.cadera.cdrknockout.core.RecoveryPolicy.*;

final class RecoveryPolicyTest {
    private static final List<String> RP = List.of("worldrp");

    @Test void lobbyNeverRestores() {
        assertEquals(WAIT, decide(false, true, "lobby", "world", RP, true));
    }

    @Test void pendingLoginWaits() {
        assertEquals(WAIT, decide(true, false, "worldrp", "worldrp", RP, true));
    }

    @Test void rpKeepsGatewayDestination() {
        assertEquals(CURRENT, decide(true, true, "WorldRP", "worldrp", RP, true));
    }

    @Test void noCrossGatewayRecovery() {
        assertEquals(WAIT, decide(true, true, "world", "worldrp", RP, false));
        assertEquals(WAIT, decide(true, true, "worldrp", "world", RP, true));
    }

    @Test void ordinaryWorldRestores() {
        assertEquals(RESTORE, decide(true, true, "world", "nether", RP, true));
    }

    @Test void ordinaryWorldCanOptOut() {
        assertEquals(CURRENT, decide(true, true, "world", "nether", RP, false));
    }
}
