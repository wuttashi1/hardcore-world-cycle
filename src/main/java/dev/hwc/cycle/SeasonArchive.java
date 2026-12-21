package dev.hwc.cycle;

import dev.hwc.state.JsonStore;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Exact file manifest makes post-commit archive moves restartable without touching new backups. */
public final class SeasonArchive {
    public record Plan(UUID target, List<String> backups, List<String> history, boolean prepared, boolean complete) {
        public Plan {
            Objects.requireNonNull(target); backups = List.copyOf(backups); history = List.copyOf(history);
            for (String name : java.util.stream.Stream.concat(backups.stream(), history.stream()).toList())
                if (!name.matches("[A-Za-z0-9_.-]+") || name.equals(".") || name.equals(".."))
                    throw new IllegalArgumentException("Unsafe archive name");
        }
    }
    private final Path config, backupRoot;
    private final JsonStore<Plan> store;
    private final Path marker;
    public SeasonArchive(Path config, Path backupRoot) {
        this.config = config; this.backupRoot = backupRoot;
        marker = config.resolve("pending-season.json"); store = new JsonStore<>(marker, Plan.class);
    }
    public void begin(UUID target) throws IOException { store.save(new Plan(target, List.of(), List.of(), false, false)); }
    public Plan plan() throws IOException { return Files.exists(marker) ? store.loadOrCreate(null) : null; }
    public boolean targets(UUID target) throws IOException { var p = plan(); return p != null && !p.complete() && p.target().equals(target); }
    public void prepare(UUID target, List<String> backups, String finalHistory) throws IOException {
        if (!targets(target)) return;
        List<String> history = new ArrayList<>();
        if (Files.isDirectory(config.resolve("history"))) try (var files = Files.list(config.resolve("history"))) {
            files.filter(p -> p.getFileName().toString().endsWith(".json")).forEach(p -> history.add(p.getFileName().toString()));
        }
        if (!history.contains(finalHistory)) history.add(finalHistory);
        store.save(new Plan(target, backups, history, true, false));
    }
    public void requirePrepared(UUID target) throws IOException {
        var p = plan(); if (p == null || !p.target().equals(target) || !p.prepared()) throw new IOException("Season archive not prepared");
    }
    public void finish(UUID active) throws IOException {
        var p = plan(); if (p == null || p.complete() || !p.target().equals(active)) return;
        requirePrepared(active);
        Path archive = backupRoot.resolve("seasons").resolve(active.toString());
        for (String name : p.backups()) move(backupRoot.resolve(name), archive.resolve("backups").resolve(name), false);
        for (String name : p.history()) move(config.resolve("history").resolve(name), archive.resolve("history").resolve(name), true);
        new JsonStore<>(archive.resolve("season.json"), Plan.class).save(p);
        store.save(new Plan(active, p.backups(), p.history(), true, true));
    }
    private static void move(Path source, Path destination, boolean optional) throws IOException {
        if (!Files.exists(source, LinkOption.NOFOLLOW_LINKS)) {
            if (optional || Files.isRegularFile(destination, LinkOption.NOFOLLOW_LINKS)) return;
            throw new IOException("Missing season backup: " + source);
        }
        Files.createDirectories(destination.getParent());
        if (!source.toAbsolutePath().normalize().equals(source.toRealPath())
                || !destination.getParent().toAbsolutePath().normalize().equals(destination.getParent().toRealPath()))
            throw new IOException("Season archive refuses symbolic links");
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Not a regular archive file");
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Archive destination already exists");
        Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE);
    }
}
