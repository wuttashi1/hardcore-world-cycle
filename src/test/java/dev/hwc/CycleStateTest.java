package dev.hwc;

import dev.hwc.cycle.*;
import dev.hwc.state.JsonStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class CycleStateTest {
    @TempDir Path directory;
    @Test void duplicateTriggersAreRejectedAndCounterChangesOnlyAtCommit() {
        var state = CycleState.initial(7);
        var pending = state.begin(Run.fresh(state.nextWorld()), null);
        assertEquals(7, pending.active().number());
        assertThrows(IllegalStateException.class, () -> pending.begin(Run.fresh(9), null));
        assertThrows(IllegalStateException.class, pending::commit);
        var committed = pending.phase(CycleState.Phase.TRANSFERRING).commit();
        assertEquals(8, committed.active().number());
        assertEquals(0, committed.deaths());
    }
    @Test void restartAtEveryPrecommitStageRetainsSourceIdentity() throws Exception {
        var initial = CycleState.initial(1);
        var pending = initial.begin(Run.fresh(2), null);
        var store = new JsonStore<>(directory.resolve("cycle.json"), CycleState.class);
        for (var phase : CycleState.Phase.values()) {
            if (phase == CycleState.Phase.RUNNING) continue;
            store.save(pending.phase(phase));
            var recovered = store.loadOrCreate(initial).rollback();
            assertEquals(initial.active(), recovered.active());
            assertNull(recovered.target());
            assertEquals(CycleState.Phase.RUNNING, recovered.phase());
        }
    }
    @Test void restoreDoesNotReuseFutureWorldNumbersOrDimensionIdentity() {
        var current = CycleState.initial(7);
        var archived = Run.fresh(1);
        var restored = archived.restoredCopy();
        assertEquals(archived.seed(), restored.seed());
        assertNotEquals(archived.id(), restored.id());
        var result = current.begin(restored, "archive.zip").phase(CycleState.Phase.TRANSFERRING).commit();
        assertEquals(1, result.active().number());
        assertEquals(8, result.nextWorld());
    }
    @Test void manualBackupDoesNotConsumeWorldNumber() {
        var state = CycleState.initial(7).beginBackup();
        assertEquals(8, state.nextWorld());
        assertEquals(7, state.active().number());
        assertNotEquals(state.active().id(), state.target().id());
        assertEquals(8, state.rollback().nextWorld());
    }
    @Test void finalDeathAndResetIntentCanBePublishedAsOneJournalWrite() throws Exception {
        var initial = CycleState.initial(1);
        var next = initial.death().begin(Run.fresh(2), null);
        var store = new JsonStore<>(directory.resolve("cycle.json"), CycleState.class);
        store.save(next);
        var reloaded = store.loadOrCreate(initial);
        assertEquals(1, reloaded.deaths());
        assertEquals(CycleState.Phase.CINEMATIC, reloaded.phase());
        assertEquals(2, reloaded.target().number());
    }
}
