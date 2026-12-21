package dev.hwc.platform;

/** Platform boundary: core state contains no Minecraft types. */
public interface MinecraftPlatform extends AutoCloseable {
    void start() throws java.io.IOException;
    void tick();
    boolean ready();
    boolean locked();
    @Override void close();
}
