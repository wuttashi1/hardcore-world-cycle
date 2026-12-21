package dev.hwc.discord;

import de.erdbeerbaerlp.dcintegration.common.DiscordIntegration;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Loaded only when Discord Integration 3.2.0 is installed. Uses its existing bot session. */
public final class DcintegrationTransport implements DiscordTransport {
    public boolean ready() {
        var integration = DiscordIntegration.INSTANCE;
        return integration != null && integration.getJDA() != null
                && integration.getJDA().getStatus() == JDA.Status.CONNECTED;
    }
    public CompletableFuture<String> topic(String guild, String channelId, String topic) {
        try {
            if (!ready()) return CompletableFuture.failedFuture(new IllegalStateException("Discord bot not connected"));
            var channel = DiscordIntegration.INSTANCE.getJDA().getTextChannelById(channelId);
            if (channel == null || (!guild.isEmpty() && !channel.getGuild().getId().equals(guild)))
                return CompletableFuture.failedFuture(new IllegalStateException("Topic channel unavailable"));
            if (topic.equals(channel.getTopic())) return CompletableFuture.completedFuture(topic);
            return channel.getManager().setTopic(topic).submit().thenApply(ignored -> topic);
        } catch (RuntimeException e) { return CompletableFuture.failedFuture(e); }
    }
    public CompletableFuture<String> publish(String guild, String channelId, String messageId, DiscordCard card) {
        try {
            if (!ready()) return CompletableFuture.failedFuture(new IllegalStateException("Discord bot is not connected"));
            var channel = DiscordIntegration.INSTANCE.getJDA().getTextChannelById(channelId);
            if (channel == null || (!guild.isEmpty() && !channel.getGuild().getId().equals(guild)))
                return CompletableFuture.failedFuture(new IllegalStateException("Channel unavailable or belongs to another guild"));
            var embed = new EmbedBuilder().setTitle(card.title()).setDescription(card.description())
                    .setColor(card.color()).setFooter("Hardcore World Cycle • Minecraft 26.2").build();
            if (messageId.isEmpty()) return channel.sendMessageEmbeds(embed).setAllowedMentions(List.of()).submit().thenApply(m -> m.getId());
            return channel.editMessageEmbedsById(messageId, embed).setAllowedMentions(List.of()).submit()
                    .handle((message, error) -> {
                        if (error == null) return CompletableFuture.completedFuture(message.getId());
                        Throwable cause = error;
                        while (cause.getCause() != null) cause = cause.getCause();
                        if (cause instanceof ErrorResponseException e && e.getErrorResponse() == ErrorResponse.UNKNOWN_MESSAGE)
                            return channel.sendMessageEmbeds(embed).setAllowedMentions(List.of()).submit().thenApply(m -> m.getId());
                        return CompletableFuture.<String>failedFuture(error);
                    }).thenCompose(f -> f);
        } catch (RuntimeException e) { return CompletableFuture.failedFuture(e); }
    }
}
