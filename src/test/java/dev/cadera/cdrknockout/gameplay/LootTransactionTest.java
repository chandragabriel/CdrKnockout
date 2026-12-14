package dev.cadera.cdrknockout.gameplay;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import static org.junit.jupiter.api.Assertions.*;

class LootTransactionTest {
    @TempDir Path dir;
    class Fixture implements LootTransaction.Steps {
        final LootRecoveryJournal journal = new LootRecoveryJournal(dir);
        final List<String> calls = new ArrayList<>();
        LootTransaction.Phase fail;
        boolean failRollbackCredit, failRollbackDebit;
        int source = 64, destination = 10;
        int savedSource = 64, savedDestination = 10;
        void step(LootTransaction.Phase phase) throws IOException {
            calls.add(phase.name());
            if (phase == fail) throw new IOException("injected " + phase);
        }
        public void prepare() throws Exception {
            step(LootTransaction.Phase.PREPARE);
            var props = new Properties();
            props.setProperty("id", "fixture");
            journal.prepare(props);
        }
        public void debit() throws Exception { source -= 20; step(LootTransaction.Phase.DEBIT); }
        public void credit() throws Exception { destination += 20; step(LootTransaction.Phase.CREDIT); }
        public void rollbackCredit() throws Exception {
            calls.add("ROLLBACK_CREDIT");
            if (failRollbackCredit) throw new IOException("rollback credit failed");
            destination = 10;
        }
        public void rollbackDebit() throws Exception {
            calls.add("ROLLBACK_DEBIT");
            if (failRollbackDebit) throw new IOException("rollback debit failed");
            source = 64;
        }
        public void saveSource() throws Exception { savedSource = source; step(LootTransaction.Phase.SAVE_SOURCE); }
        public void saveDestination() throws Exception { savedDestination = destination; step(LootTransaction.Phase.SAVE_DESTINATION); }
        public void complete() throws Exception { step(LootTransaction.Phase.COMPLETE); journal.complete(); }
    }

    @Test void successfulTransferConservesItemsAndRetiresJournal() {
        Fixture f = new Fixture();
        assertTrue(LootTransaction.run(f).success());
        assertEquals(74, f.source + f.destination);
        assertEquals(44, f.savedSource);
        assertEquals(30, f.savedDestination);
        assertFalse(f.journal.hasPending());
        assertEquals(List.of("PREPARE","DEBIT","CREDIT","SAVE_SOURCE","SAVE_DESTINATION","COMPLETE"), f.calls);
    }

    @ParameterizedTest
    @EnumSource(LootTransaction.Phase.class)
    void failureAtEveryPhase(LootTransaction.Phase phase) {
        Fixture f = new Fixture();
        f.fail = phase;
        var result = LootTransaction.run(f);
        assertFalse(result.success());
        assertEquals(phase, result.phase());
        assertEquals(phase != LootTransaction.Phase.PREPARE, new LootRecoveryJournal(dir).hasPending());
        if (phase.ordinal() < LootTransaction.Phase.SAVE_SOURCE.ordinal()) {
            assertEquals(64, f.source);
            assertEquals(10, f.destination);
            assertFalse(f.calls.contains("SAVE_SOURCE"));
        } else {
            assertEquals(44, f.source);
            assertEquals(30, f.destination);
            assertFalse(f.calls.contains("ROLLBACK_CREDIT"));
        }
        if (phase != LootTransaction.Phase.COMPLETE) assertFalse(f.calls.contains("COMPLETE"));
    }

    @Test void failedCreditRollbackNeverRestoresSource() {
        Fixture f = new Fixture();
        f.fail = LootTransaction.Phase.CREDIT;
        f.failRollbackCredit = true;
        var result = LootTransaction.run(f);
        assertFalse(result.success());
        assertEquals(1, result.failure().getSuppressed().length);
        assertEquals(44, f.source);
        assertEquals(30, f.destination);
        assertFalse(f.calls.contains("ROLLBACK_DEBIT"));
        assertTrue(f.journal.hasPending());
    }

    @Test void failedSourceRollbackRetainsEvidence() {
        Fixture f = new Fixture();
        f.fail = LootTransaction.Phase.CREDIT;
        f.failRollbackDebit = true;
        var result = LootTransaction.run(f);
        assertFalse(result.success());
        assertEquals(1, result.failure().getSuppressed().length);
        assertEquals(10, f.destination);
        assertTrue(f.journal.hasPending());
    }
}
