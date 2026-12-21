package dev.hwc.backup;

import dev.hwc.cycle.Run;
import dev.hwc.state.JsonStore;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.zip.*;

/** File-only operations. The platform supplies a frozen snapshot, never a writable live world. */
public final class RunBackups {
    public record Metadata(int schema, String minecraft, Run run, int deaths, long endedAt, String cause) {
        public Metadata {
            if (schema != 1 || !"26.2".equals(minecraft) || run == null || deaths < 0) throw new IllegalArgumentException("Incompatible run backup");
        }
    }
    public record Entry(Path path, Metadata metadata) {}
    private final Path root;
    private final BackupService zip;
    public RunBackups(Path root) { this.root = root.toAbsolutePath().normalize(); this.zip = new BackupService(this.root); }
    public Path root() { return root; }
    public void verifyAll() throws IOException { for (var entry : list()) zip.verify(entry.path()); }
    public Path workspace(String prefix) throws IOException {
        Files.createDirectories(root.resolve("work"));
        return Files.createTempDirectory(root.resolve("work"), prefix);
    }
    public Path publish(Path snapshot, Metadata metadata) throws IOException {
        new JsonStore<>(snapshot.resolve("hwc-run.json"), Metadata.class).save(metadata);
        return zip.create(snapshot, metadata.run().number());
    }
    public List<Entry> list() throws IOException {
        List<Entry> result = new ArrayList<>();
        for (Path file : zip.list()) {
            try (var archive = new ZipFile(file.toFile())) {
                var entry = archive.getEntry("hwc-run.json");
                if (entry == null || entry.getSize() > 65536) continue;
                try (var reader = new InputStreamReader(archive.getInputStream(entry), java.nio.charset.StandardCharsets.UTF_8)) {
                    var metadata = new com.google.gson.Gson().fromJson(reader, Metadata.class);
                    if (metadata != null) result.add(new Entry(file, metadata));
                }
            } catch (RuntimeException e) { throw new IOException("Invalid backup metadata: " + file, e); }
        }
        result.sort(Comparator.comparingLong(e -> e.metadata().endedAt()));
        return result;
    }
    public Entry find(long number) throws IOException {
        return list().reversed().stream().filter(e -> e.metadata().run().number() == number).findFirst()
                .orElseThrow(() -> new IOException("No backup for World #" + number));
    }
    public Path extract(Entry entry) throws IOException {
        zip.verify(entry.path());
        Path destination = workspace("restore-").toRealPath();
        try (var archive = new ZipFile(entry.path().toFile())) {
            var entries = archive.entries();
            long size = 0;
            for (var e : Collections.list(archive.entries())) {
                if (e.getSize() < 0) throw new IOException("Unknown ZIP size");
                size = Math.addExact(size, e.getSize());
            }
            if (size > Files.getFileStore(destination).getUsableSpace()) throw new IOException("Insufficient disk space for restore");
            while (entries.hasMoreElements()) {
                var file = entries.nextElement();
                Path target = destination.resolve(file.getName()).normalize();
                if (!target.startsWith(destination) || target.equals(destination)) throw new IOException("Unsafe ZIP path");
                Files.createDirectories(target.getParent());
                try (var input = archive.getInputStream(file)) { Files.copy(input, target); }
            }
        }
        for (String part : List.of("overworld", "nether", "end"))
            if (!Files.isDirectory(destination.resolve("run/" + part))) throw new IOException("Backup missing " + part);
        return destination;
    }
    public void rotate(int count) throws IOException {
        var entries = list();
        // First verify all archives that will remain. An unreadable latest snapshot never causes pruning.
        for (var entry : entries.subList(Math.max(0, entries.size()-count), entries.size())) zip.verify(entry.path());
        for (int i = 0; i < entries.size()-count; i++) Files.delete(entries.get(i).path());
    }
    public void delete(long world, long active) throws IOException {
        if (world == active) throw new IOException("Cannot delete backups of the active world");
        Files.delete(find(world).path());
    }
    public static void copyTree(Path source, Path destination) throws IOException {
        if (!Files.exists(source, LinkOption.NOFOLLOW_LINKS)) { Files.createDirectories(destination); return; }
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (Files.isSymbolicLink(dir) || attrs.isOther()) throw new IOException("Unsupported directory link: " + dir);
                Files.createDirectories(destination.resolve(source.relativize(dir))); return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (!attrs.isRegularFile() || attrs.isSymbolicLink()) throw new IOException("Unsupported file: " + file);
                Path copied = destination.resolve(source.relativize(file));
                Files.copy(file, copied, StandardCopyOption.REPLACE_EXISTING);
                try (var channel = java.nio.channels.FileChannel.open(copied, StandardOpenOption.WRITE)) { channel.force(true); }
                return FileVisitResult.CONTINUE;
            }
        });
    }
    public static void removeOwnedTree(Path path, Path parent) throws IOException {
        Path allowed = parent.toRealPath();
        Path actual = path.toRealPath();
        if (!allowed.equals(parent.toAbsolutePath().normalize()) || !actual.equals(path.toAbsolutePath().normalize()))
            throw new IOException("Cleanup refuses paths redirected by links or junctions");
        if (actual.equals(allowed) || !actual.startsWith(allowed) || Files.isSymbolicLink(path)) throw new IOException("Unsafe cleanup path");
        Files.walkFileTree(path, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (Files.isSymbolicLink(dir) || attrs.isOther()) throw new IOException("Cleanup refuses directory links");
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file); return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(dir); return FileVisitResult.CONTINUE;
            }
        });
    }
}
