package dev.hwc.config;

import java.util.Set;
import java.util.UUID;

public record HwcConfig(int deathLimit, Tracking tracking, Set<UUID> players,
                        int maxBackups, boolean debug, Development development,
                        Cinematic cinematic, NewWorld newWorld, boolean ignoreOperators, Motd motd) {
    public enum Tracking { ALL, INCLUDE_ONLY, EXCLUDE }
    public record Development(boolean fastCinematic) {}
    public record Cinematic(boolean enabled, int durationSeconds, int skipPercentage) {
        public Cinematic {
            if (durationSeconds < 0 || durationSeconds > 120 || skipPercentage < 1 || skipPercentage > 100)
                throw new IllegalArgumentException("Invalid cinematic duration or vote percentage");
        }
    }
    public record NewWorld(boolean resetPlayerData, boolean resetAdvancements, boolean resetStatistics) {}
    public record Motd(boolean enabled, String line1, String line2) {
        public Motd {
            if (line1 == null || line2 == null) throw new IllegalArgumentException("MOTD lines cannot be null");
        }
    }
    public HwcConfig(int deathLimit, Tracking tracking, Set<UUID> players, int maxBackups, boolean debug,
                     Development development, Cinematic cinematic, NewWorld newWorld, boolean ignoreOperators) {
        this(deathLimit, tracking, players, maxBackups, debug, development, cinematic, newWorld, ignoreOperators, null);
    }
    public HwcConfig(int deathLimit, Tracking tracking, Set<UUID> players, int maxBackups, boolean debug, Development development) {
        this(deathLimit, tracking, players, maxBackups, debug, development, null, null, false);
    }
    public HwcConfig {
        if (deathLimit < 1) throw new IllegalArgumentException("deathLimit must be positive");
        if (maxBackups < 1) throw new IllegalArgumentException("maxBackups must be positive");
        if (tracking == null || players == null || development == null)
            throw new IllegalArgumentException("Missing config fields");
        players = Set.copyOf(players);
        if (cinematic == null) cinematic = new Cinematic(true, 18, 60);
        if (newWorld == null) newWorld = new NewWorld(true, true, true);
        if (motd == null) motd = new Motd(true, "§cHardcore §8• §fWorld #{world}", "§7Deaths: {deaths}/{death_limit}");
    }
    public static HwcConfig defaults() {
        return new HwcConfig(1, Tracking.ALL, Set.of(), 3, false, new Development(false));
    }
    public boolean tracks(UUID player) {
        return switch (tracking) {
            case ALL -> true;
            case INCLUDE_ONLY -> players.contains(player);
            case EXCLUDE -> !players.contains(player);
        };
    }
}
