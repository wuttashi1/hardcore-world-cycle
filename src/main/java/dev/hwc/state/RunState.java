package dev.hwc.state;

public record RunState(int schemaVersion, long worldNumber, int deaths, Phase phase) {
    public enum Phase { PLAYING, DEATH_TRIGGERED, RECOVERY_REQUIRED }
    public RunState {
        if (schemaVersion != 1 || worldNumber < 1 || deaths < 0 || phase == null)
            throw new IllegalArgumentException("Invalid or unsupported run state");
    }
    public static RunState initial() { return new RunState(1, 1, 0, Phase.PLAYING); }
}
