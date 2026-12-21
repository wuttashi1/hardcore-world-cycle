package dev.hwc.backup;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.time.Instant;
import java.util.*;
import java.util.zip.*;

/** Caller must provide a quiescent, fully flushed source. Never changes source files. */
public final class BackupService {
    private static final String MANIFEST = "HWC-SHA256.txt";
    private final Path root;
    public BackupService(Path root) { this.root = root.toAbsolutePath().normalize(); }

    public Path create(Path source, long worldNumber) throws IOException {
        Path input = source.toRealPath();
        if (worldNumber < 1) throw new IllegalArgumentException("Invalid world number");
        Files.createDirectories(root);
        Path destinationRoot = root.toRealPath();
        if (destinationRoot.startsWith(input)) throw new IOException("Backup directory must be outside source world");
        if (!Files.isRegularFile(input.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Source is not a world: level.dat missing");
        String name = "world-" + worldNumber + "-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID();
        Path pending = destinationRoot.resolve(name + ".pending");
        Path published = destinationRoot.resolve(name + ".zip");
        try {
            var hashes = new TreeMap<String, String>();
            try (var out = new ZipOutputStream(Files.newOutputStream(pending, StandardOpenOption.CREATE_NEW));
                 var paths = Files.walk(input)) {
                for (Path path : paths.sorted().toList()) {
                    if (Files.isSymbolicLink(path) || Files.getAttribute(path, "basic:isOther", LinkOption.NOFOLLOW_LINKS).equals(true))
                        throw new IOException("Links and special files are unsupported: " + path);
                    if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) continue;
                    String relative = input.relativize(path).toString().replace('\\', '/');
                    if (relative.equals("session.lock")) continue;
                    if (relative.equals(MANIFEST) || relative.contains("\n") || relative.contains("\r"))
                        throw new IOException("Unsupported source filename: " + relative);
                    MessageDigest digest = sha256();
                    out.putNextEntry(new ZipEntry(relative));
                    try (var stream = new DigestInputStream(Files.newInputStream(path), digest)) { stream.transferTo(out); }
                    out.closeEntry();
                    hashes.put(relative, HexFormat.of().formatHex(digest.digest()));
                }
                out.putNextEntry(new ZipEntry(MANIFEST));
                StringBuilder manifest = new StringBuilder();
                hashes.forEach((file, hash) -> manifest.append(hash).append("  ").append(file).append('\n'));
                out.write(manifest.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                out.closeEntry();
            }
            try (var channel = java.nio.channels.FileChannel.open(pending, StandardOpenOption.WRITE)) { channel.force(true); }
            verify(pending);
            Files.move(pending, published, StandardCopyOption.ATOMIC_MOVE);
            return published;
        } finally { Files.deleteIfExists(pending); }
    }
    public void verify(Path archive) throws IOException {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            ZipEntry manifest = zip.getEntry(MANIFEST);
            if (manifest == null) throw new IOException("Backup manifest missing");
            Map<String, String> expected = new HashMap<>();
            try (var reader = new BufferedReader(new InputStreamReader(zip.getInputStream(manifest), java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.length() < 67 || !line.substring(0, 64).matches("[0-9a-f]{64}") || !line.substring(64, 66).equals("  "))
                        throw new IOException("Invalid manifest");
                    String path = line.substring(66);
                    if (path.startsWith("/") || path.contains("\\") || path.contains(":")
                            || Arrays.asList(path.split("/")).contains("..") || expected.put(path, line.substring(0, 64)) != null)
                        throw new IOException("Invalid or duplicate manifest path");
                }
            }
            if (!expected.containsKey("level.dat")) throw new IOException("Backup lacks level.dat");
            Set<String> seen = new HashSet<>();
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                if (!seen.add(entry.getName())) throw new IOException("Duplicate ZIP entry");
                if (entry.getName().equals(MANIFEST)) continue;
                String hash = expected.remove(entry.getName());
                if (hash == null || entry.isDirectory()) throw new IOException("Unlisted entry: " + entry.getName());
                MessageDigest digest = sha256();
                try (var in = new DigestInputStream(zip.getInputStream(entry), digest)) { in.transferTo(OutputStream.nullOutputStream()); }
                if (!hash.equals(HexFormat.of().formatHex(digest.digest()))) throw new IOException("Hash mismatch: " + entry.getName());
            }
            if (!expected.isEmpty()) throw new IOException("Missing backup entries");
        }
    }
    public List<Path> list() throws IOException {
        if (!Files.exists(root)) return List.of();
        try (var files = Files.list(root)) {
            return files.filter(path -> path.getFileName().toString().matches("world-[0-9]+-[0-9]+-[0-9a-f-]{36}\\.zip"))
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        }
    }
    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
}
