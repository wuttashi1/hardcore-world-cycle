package dev.hwc;

import dev.hwc.backup.*;
import dev.hwc.cycle.Run;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class RunBackupsTest {
    @TempDir Path dir;
    private Path snapshot(int number) throws Exception {
        Path source = Files.createDirectory(dir.resolve("snapshot" + number));
        Files.writeString(source.resolve("level.dat"), "synthetic");
        for (String part : new String[]{"overworld", "nether", "end"}) {
            Files.createDirectories(source.resolve("run/" + part + "/region"));
            Files.writeString(source.resolve("run/" + part + "/region/test.mca"), part + number);
        }
        return source;
    }
    @Test void restoreIncludesAllDimensionsAndRotationKeepsThreeLatest() throws Exception {
        var backups = new RunBackups(dir.resolve("backups"));
        for (int i=1; i<=4; i++) backups.publish(snapshot(i), new RunBackups.Metadata(1, "26.2", Run.fresh(i), 1, i, "test"));
        var extracted = backups.extract(backups.find(1));
        assertEquals("nether1", Files.readString(extracted.resolve("run/nether/region/test.mca")));
        backups.rotate(3);
        assertEquals(3, backups.list().size());
        assertThrows(java.io.IOException.class, () -> backups.find(1));
        assertNotNull(backups.find(4));
        assertTrue(Files.exists(dir.resolve("snapshot1/run/overworld/region/test.mca")));
    }
    @Test void missingDimensionRefusesRestore() throws Exception {
        var backups = new RunBackups(dir.resolve("backups"));
        Path source = snapshot(1);
        Files.delete(source.resolve("run/end/region/test.mca"));
        backups.publish(source, new RunBackups.Metadata(1, "26.2", Run.fresh(1), 1, 1, "test"));
        assertThrows(java.io.IOException.class, () -> backups.extract(backups.find(1)));
    }
    @Test void cleanupRefusesParentAndUnrelatedPaths() throws Exception {
        Path root = Files.createDirectory(dir.resolve("owned"));
        assertThrows(java.io.IOException.class, () -> RunBackups.removeOwnedTree(root, root));
        assertThrows(java.io.IOException.class, () -> RunBackups.removeOwnedTree(dir, root));
    }
}
