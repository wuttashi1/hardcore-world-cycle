package dev.hwc.cycle;

public record CycleState(int schema, Run active, Run target, Phase phase, int deaths,
                         long nextWorld, String restoreArchive, String failure) {
    public enum Phase { RUNNING, CINEMATIC, SAVING, BACKUP, UNLOADING, GENERATING, TRANSFERRING, FAILED }
    public CycleState {
        if (schema != 1 || active == null || phase == null || deaths < 0 || nextWorld <= active.number())
            throw new IllegalArgumentException("Invalid cycle journal");
        if (phase != Phase.RUNNING && target == null) throw new IllegalArgumentException("Missing transaction target");
    }
    public static CycleState initial(long world) {
        return new CycleState(1, Run.fresh(world), null, Phase.RUNNING, 0, world + 1, null, null);
    }
    public CycleState phase(Phase phase) {
        return new CycleState(schema, active, target, phase, deaths, nextWorld, restoreArchive, null);
    }
    public CycleState begin(Run target, String restore) {
        if (phase != Phase.RUNNING) throw new IllegalStateException("A cycle is already in progress");
        return new CycleState(schema, active, target, Phase.CINEMATIC, deaths, Math.max(nextWorld, target.number() + 1), restore, null);
    }
    public CycleState death() { return new CycleState(schema, active, target, phase, Math.addExact(deaths, 1), nextWorld, restoreArchive, failure); }
    public CycleState beginBackup() {
        if (phase != Phase.RUNNING) throw new IllegalStateException("A cycle is already in progress");
        return new CycleState(schema, active, active.restoredCopy(), Phase.SAVING, deaths, nextWorld, null, null);
    }
    public CycleState withDeaths(int count) { return new CycleState(schema, active, target, phase, count, nextWorld, restoreArchive, failure); }
    public CycleState commit() {
        if (target == null || phase != Phase.TRANSFERRING) throw new IllegalStateException("Not ready to commit");
        return new CycleState(schema, target, null, Phase.RUNNING, 0, nextWorld, null, null);
    }
    public CycleState commitNewSeason() {
        if (target == null || target.number() != 1 || restoreArchive != null || phase != Phase.TRANSFERRING)
            throw new IllegalStateException("Not a fresh season transaction");
        return new CycleState(schema, target, null, Phase.RUNNING, 0, 2, null, null);
    }
    public CycleState rollback() { return new CycleState(schema, active, null, Phase.RUNNING, deaths, nextWorld, null, null); }
    public CycleState failed(String error) { return new CycleState(schema, active, target, Phase.FAILED, deaths, nextWorld, restoreArchive, error); }
}
