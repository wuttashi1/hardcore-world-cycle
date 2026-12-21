package dev.hwc;
import dev.hwc.cycle.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class SeasonArchiveTest {
    @TempDir Path root;
    @Test void seasonResetsCounterOnlyOnCommitAndRollbackKeepsWorldTen() {
        var initial = CycleState.initial(10);
        var pending = initial.begin(Run.fresh(1), null);
        assertEquals(10, pending.rollback().active().number());
        assertEquals(11, pending.rollback().nextWorld());
        assertThrows(IllegalStateException.class, pending::commitNewSeason);
        var committed = pending.phase(CycleState.Phase.TRANSFERRING).commitNewSeason();
        assertEquals(1, committed.active().number()); assertEquals(2, committed.nextWorld());
        assertEquals(0, committed.deaths()); assertNotEquals(initial.active().id(), committed.active().id());
    }
    @Test void archiveResumesPartialMovesAndDoesNotTouchNewBackups() throws Exception {
        var config = Files.createDirectories(root.resolve("config"));
        var backups = Files.createDirectories(root.resolve("backups"));
        Files.createDirectories(config.resolve("history"));
        Files.writeString(backups.resolve("old.zip"), "saved world");
        Files.writeString(config.resolve("history/old.json"), "old history");
        var target = UUID.randomUUID(); var archive = new SeasonArchive(config, backups);
        archive.begin(target); archive.prepare(target, List.of("old.zip"), "old.json");
        archive.finish(UUID.randomUUID()); assertTrue(Files.exists(backups.resolve("old.zip")));
        var dest = Files.createDirectories(backups.resolve("seasons/" + target + "/backups"));
        Files.move(backups.resolve("old.zip"), dest.resolve("old.zip")); // crash after first move
        Files.writeString(backups.resolve("new.zip"), "new world");
        archive.finish(target); archive.finish(target);
        assertTrue(Files.exists(backups.resolve("new.zip")));
        assertEquals("saved world", Files.readString(dest.resolve("old.zip")));
        assertFalse(Files.exists(config.resolve("history/old.json")));
        assertTrue(archive.plan().complete());
    }
    @Test void archiveRejectsTraversalAndMissingBackup() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> new SeasonArchive.Plan(UUID.randomUUID(), List.of("../world"), List.of(), true, false));
        var archive = new SeasonArchive(root.resolve("config"), root.resolve("backups"));
        var target = UUID.randomUUID(); archive.begin(target); archive.prepare(target, List.of("missing.zip"), "history.json");
        assertThrows(java.io.IOException.class, () -> archive.finish(target));
        assertFalse(archive.plan().complete());
    }
}
