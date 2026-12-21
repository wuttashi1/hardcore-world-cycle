package dev.hwc;

import dev.hwc.backup.BackupService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

class BackupServiceTest {
    @TempDir Path directory;
    @Test void publishesVerifiedSnapshotWithoutLockAndPreservesSource() throws Exception {
        Path source = Files.createDirectory(directory.resolve("world"));
        Files.writeString(source.resolve("level.dat"), "test-level-data");
        Files.writeString(source.resolve("session.lock"), "lock");
        Files.createDirectories(source.resolve("DIM-1/region"));
        Files.writeString(source.resolve("DIM-1/region/r.0.0.mca"), "test-region");
        var backups = new BackupService(directory.resolve("backups"));
        Path archive = backups.create(source, 1);
        backups.verify(archive);
        assertEquals(1, backups.list().size());
        assertEquals("test-region", Files.readString(source.resolve("DIM-1/region/r.0.0.mca")));
        try (var zip = new ZipFile(archive.toFile())) { assertNull(zip.getEntry("session.lock")); }
    }
    @Test void refusesRecursiveBackup() throws Exception {
        Path source = Files.createDirectory(directory.resolve("world"));
        Files.writeString(source.resolve("level.dat"), "data");
        assertThrows(java.io.IOException.class, () -> new BackupService(source.resolve("backups")).create(source, 1));
    }
    @Test void rejectsCorruptArchive() throws Exception {
        Path file = directory.resolve("bad.zip");
        try (var out = new ZipOutputStream(Files.newOutputStream(file))) {
            out.putNextEntry(new ZipEntry("level.dat")); out.write(1); out.closeEntry();
            out.putNextEntry(new ZipEntry("HWC-SHA256.txt"));
            out.write(("0".repeat(64) + "  level.dat\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            out.closeEntry();
        }
        assertThrows(java.io.IOException.class, () -> new BackupService(directory).verify(file));
    }
}
