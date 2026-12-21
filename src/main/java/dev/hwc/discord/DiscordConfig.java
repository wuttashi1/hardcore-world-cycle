package dev.hwc.discord;

public record DiscordConfig(boolean enabled, String guildId, String statusChannelId,
                            String eventsChannelId, String invitationsChannelId, String topicChannelId, int updateSeconds) {
    public DiscordConfig {
        guildId = id(guildId); statusChannelId = id(statusChannelId);
        topicChannelId = id(topicChannelId); eventsChannelId = id(eventsChannelId); invitationsChannelId = id(invitationsChannelId);
        if (updateSeconds < 15 || updateSeconds > 3600) throw new IllegalArgumentException("updateSeconds: 15..3600");
    }
    private static String id(String value) {
        if (value == null) return "";
        if (!value.isEmpty() && !value.matches("[0-9]{17,20}")) throw new IllegalArgumentException("Invalid Discord ID");
        return value;
    }
    public static DiscordConfig defaults() { return new DiscordConfig(false, "", "", "", "", "", 30); }
}
