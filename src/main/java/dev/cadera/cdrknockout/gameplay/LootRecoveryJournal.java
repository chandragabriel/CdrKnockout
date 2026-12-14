package dev.cadera.cdrknockout.gameplay;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Properties;

/**
 * Single main-thread loot intent. An unresolved record is evidence, never a replay instruction.
 * Independent Minecraft player saves are not an atomic transaction.
 */
final class LootRecoveryJournal {
    private final Path directory;
    private final Path pending;
    private final Path completed;

    LootRecoveryJournal(Path directory) {
        this.directory = directory;
        pending = directory.resolve("pending.properties");
        completed = directory.resolve("last-completed.properties");
    }

    // Unknown accessibility is deliberately treated as pending.
    boolean hasPending() {
        return !Files.notExists(pending);
    }

    void prepare(Properties record) throws IOException {
        Files.createDirectories(directory);
        if (hasPending()) throw new IOException("Unresolved loot journal");
        Path temp = Files.createTempFile(directory, "loot-intent-", ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(temp)) {
                record.store(out, "CdrKnockout loot intent; do not replay automatically");
            }
            try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            // No non-atomic fallback: refuse inventory changes on incompatible filesystems.
            Files.move(temp, pending, StandardCopyOption.ATOMIC_MOVE);
            forceDirectoryIfSupported();
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    void complete() throws IOException {
        if (!Files.isRegularFile(pending)) throw new IOException("Missing prepared loot journal");
        Files.move(pending, completed, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        forceDirectoryIfSupported();
    }

    private void forceDirectoryIfSupported() {
        // Directory fsync is not portable (notably Windows). File contents were forced.
        try (FileChannel channel = FileChannel.open(directory, StandardOpenOption.READ)) {
            channel.force(true);
        } catch (IOException | UnsupportedOperationException ignored) {
            // Best effort, not a power-loss durability guarantee.
        }
    }
}
