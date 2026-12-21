package dev.hwc.discord;

import java.util.concurrent.CompletableFuture;

public interface DiscordTransport {
    boolean ready();
    CompletableFuture<String> topic(String guild, String channel, String topic);
    CompletableFuture<String> publish(String guild, String channel, String message, DiscordCard card);
}
