package dev.cadera.cdrknockout.gameplay;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import static org.junit.jupiter.api.Assertions.*;

class LootRecoveryJournalTest {
    @TempDir Path dir;
    private Properties record(String id) {
        Properties p = new Properties();
        p.setProperty("id", id);
        p.setProperty("source.before", "sample");
        return p;
    }

    @Test void pendingSurvivesReopenAndRejectsOverwrite() throws Exception {
        var journal = new LootRecoveryJournal(dir);
        assertFalse(journal.hasPending());
        journal.prepare(record("first"));
        var reopened = new LootRecoveryJournal(dir);
        assertTrue(reopened.hasPending());
        byte[] first = Files.readAllBytes(dir.resolve("pending.properties"));
        assertThrows(IOException.class, () -> reopened.prepare(record("second")));
        assertArrayEquals(first, Files.readAllBytes(dir.resolve("pending.properties")));
    }

    @Test void completeArchivesAndAllowsNextTransaction() throws Exception {
        var journal = new LootRecoveryJournal(dir);
        journal.prepare(record("first"));
        byte[] first = Files.readAllBytes(dir.resolve("pending.properties"));
        journal.complete();
        assertFalse(journal.hasPending());
        assertArrayEquals(first, Files.readAllBytes(dir.resolve("last-completed.properties")));
        journal.prepare(record("second"));
        assertTrue(journal.hasPending());
        journal.complete();
        assertFalse(journal.hasPending());
        Properties result = new Properties();
        try (var in = Files.newInputStream(dir.resolve("last-completed.properties"))) { result.load(in); }
        assertEquals("second", result.getProperty("id"));
    }

    @Test void cannotCompleteMissingIntent() {
        assertThrows(IOException.class, () -> new LootRecoveryJournal(dir).complete());
    }

    @Test void invalidDirectoryPreventsPreparation() throws Exception {
        Path blocked = dir.resolve("blocked");
        Files.writeString(blocked, "not a directory");
        assertThrows(IOException.class, () -> new LootRecoveryJournal(blocked).prepare(record("first")));
    }
}
