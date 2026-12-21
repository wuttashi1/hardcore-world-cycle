package dev.hwc;
import dev.hwc.platform.mc262.Admission;
import dev.hwc.state.JsonStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class AdmissionStateTest {
    @TempDir Path directory;
    @Test void approvalPersistsAndIsNotTheRunJournal() throws Exception {
        UUID id = UUID.randomUUID();
        var store = new JsonStore<>(directory.resolve("admission.json"), Admission.State.class);
        var defaults = new Admission.State(true, Set.of());
        assertTrue(store.loadOrCreate(defaults).enabled());
        store.save(new Admission.State(true, Set.of(id)));
        assertEquals(Set.of(id), new JsonStore<>(directory.resolve("admission.json"), Admission.State.class).loadOrCreate(defaults).verified());
        store.save(defaults);
        assertTrue(store.loadOrCreate(defaults).verified().isEmpty());
    }
}
