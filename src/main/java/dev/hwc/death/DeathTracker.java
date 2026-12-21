package dev.hwc.death;

import dev.hwc.config.HwcConfig;
import dev.hwc.state.JsonStore;
import dev.hwc.state.RunState;
import java.io.IOException;
import java.util.UUID;

/** Called on the server thread. Persistence completes before publishing each change. */
public final class DeathTracker {
    private final HwcConfig config;
    private final JsonStore<RunState> store;
    private RunState state;
    public DeathTracker(HwcConfig config, JsonStore<RunState> store, RunState state) {
        this.config = config; this.store = store; this.state = state;
    }
    public RunState state() { return state; }
    /** Explicit operator recovery for this prototype, never a reset transaction rollback. */
    public void recoverCurrentRun() throws IOException {
        if (state.phase() != RunState.Phase.DEATH_TRIGGERED)
            throw new IllegalStateException("Recovery requires DEATH_TRIGGERED; no reset transaction will be overridden");
        RunState next = new RunState(1, state.worldNumber(), 0, RunState.Phase.PLAYING);
        store.save(next);
        state = next;
    }
    public boolean onDeath(UUID player) throws IOException {
        if (state.phase() != RunState.Phase.PLAYING || !config.tracks(player)) return false;
        int deaths = Math.addExact(state.deaths(), 1);
        boolean terminal = deaths >= config.deathLimit();
        RunState next = new RunState(1, state.worldNumber(), deaths,
                terminal ? RunState.Phase.DEATH_TRIGGERED : RunState.Phase.PLAYING);
        store.save(next);
        state = next;
        return terminal;
    }
}
