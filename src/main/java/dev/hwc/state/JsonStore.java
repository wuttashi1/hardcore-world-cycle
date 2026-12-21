package dev.hwc.state;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Never replaces corrupt input with defaults; all mutations use atomic replacement. */
public final class JsonStore<T> {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path path;
    private final Class<T> type;
    public JsonStore(Path path, Class<T> type) { this.path = path; this.type = type; }
    public T loadOrCreate(T defaults) throws IOException {
        if (!Files.exists(path)) { save(defaults); return defaults; }
        try {
            T value = JSON.fromJson(Files.readString(path), type);
            if (value == null) throw new IllegalArgumentException("Null document");
            return value;
        } catch (RuntimeException e) { throw new IOException("Invalid " + path, e); }
    }
    public void save(T value) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        Path temporary = Files.createTempFile(path.toAbsolutePath().getParent(), "hwc-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                ByteBuffer data = StandardCharsets.UTF_8.encode(JSON.toJson(value));
                while (data.hasRemaining()) channel.write(data);
                channel.force(true);
            }
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(temporary); }
    }
}
