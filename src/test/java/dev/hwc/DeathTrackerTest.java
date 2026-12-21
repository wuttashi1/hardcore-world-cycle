package dev.hwc;

import dev.hwc.config.HwcConfig;
import dev.hwc.death.DeathTracker;
import dev.hwc.state.JsonStore;
import dev.hwc.state.RunState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DeathTrackerTest {
    @TempDir Path directory;
    @Test void terminalDeathIsPersistedAndFurtherDeathsIgnored() throws Exception {
        var store = new JsonStore<>(directory.resolve("state.json"), RunState.class);
        var tracker = new DeathTracker(HwcConfig.defaults(), store, RunState.initial());
        assertTrue(tracker.onDeath(UUID.randomUUID()));
        assertFalse(tracker.onDeath(UUID.randomUUID()));
        assertEquals(new RunState(1, 1, 1, RunState.Phase.DEATH_TRIGGERED),
                store.loadOrCreate(RunState.initial()));
    }
    @Test void filtersAndLimitAreAppliedBeforeTerminalState() throws Exception {
        UUID included = UUID.randomUUID();
        var config = new HwcConfig(2, HwcConfig.Tracking.INCLUDE_ONLY, Set.of(included), 3, false,
                new HwcConfig.Development(false));
        var tracker = new DeathTracker(config, new JsonStore<>(directory.resolve("state.json"), RunState.class), RunState.initial());
        assertFalse(tracker.onDeath(UUID.randomUUID()));
        assertEquals(0, tracker.state().deaths());
        assertFalse(tracker.onDeath(included));
        assertTrue(tracker.onDeath(included));
        var exclude = new HwcConfig(1, HwcConfig.Tracking.EXCLUDE, Set.of(included), 3, false,
                new HwcConfig.Development(false));
        assertFalse(exclude.tracks(included));
        assertTrue(exclude.tracks(UUID.randomUUID()));
    }
    @Test void corruptStateIsPreserved() throws Exception {
        Path path = directory.resolve("state.json");
        Files.writeString(path, "{broken");
        assertThrows(java.io.IOException.class, () -> new JsonStore<>(path, RunState.class).loadOrCreate(RunState.initial()));
        assertEquals("{broken", Files.readString(path));
    }
    @Test void explicitRecoveryKeepsWorldAndPersistsPlayableState() throws Exception {
        var store = new JsonStore<>(directory.resolve("state.json"), RunState.class);
        var tracker = new DeathTracker(HwcConfig.defaults(), store,
                new RunState(1, 7, 1, RunState.Phase.DEATH_TRIGGERED));
        tracker.recoverCurrentRun();
        assertEquals(new RunState(1, 7, 0, RunState.Phase.PLAYING), store.loadOrCreate(RunState.initial()));
        assertTrue(tracker.onDeath(UUID.randomUUID()));
    }
    @Test void operatorRecoveryCannotOverrideRecoveryTransaction() {
        var tracker = new DeathTracker(HwcConfig.defaults(),
                new JsonStore<>(directory.resolve("state.json"), RunState.class),
                new RunState(1, 7, 1, RunState.Phase.RECOVERY_REQUIRED));
        assertThrows(IllegalStateException.class, tracker::recoverCurrentRun);
    }
    @Test void failedRecoveryPersistenceKeepsTerminalState() throws Exception {
        Path blocked = directory.resolve("file");
        Files.writeString(blocked, "not a directory");
        var initial = new RunState(1, 7, 1, RunState.Phase.DEATH_TRIGGERED);
        var tracker = new DeathTracker(HwcConfig.defaults(),
                new JsonStore<>(blocked.resolve("state.json"), RunState.class), initial);
        assertThrows(java.io.IOException.class, tracker::recoverCurrentRun);
        assertEquals(initial, tracker.state());
    }
    @Test void failedPersistenceDoesNotPublishDeath() throws Exception {
        Path blocked = directory.resolve("file");
        Files.writeString(blocked, "not a directory");
        var tracker = new DeathTracker(HwcConfig.defaults(), new JsonStore<>(blocked.resolve("state.json"), RunState.class), RunState.initial());
        assertThrows(java.io.IOException.class, () -> tracker.onDeath(UUID.randomUUID()));
        assertEquals(RunState.initial(), tracker.state());
    }
}
