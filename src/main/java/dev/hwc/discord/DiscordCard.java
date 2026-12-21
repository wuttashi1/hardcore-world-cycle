package dev.hwc.discord;

/** Plain immutable payload: no Minecraft/JDA objects cross threads. */
public record DiscordCard(String title, String description, int color) {
    public DiscordCard {
        title = limit(title, 256); description = limit(description, 4000);
    }
    public static String safe(String text) {
        return text.replace("\\", "\\\\").replace("*", "\\*").replace("_", "\\_")
                .replace("`", "'").replace("@", "＠").replace("<", "‹").replace(">", "›")
                .replace("[", "(").replace("]", ")").replace("\r", " ").replace("\n", " ");
    }
    private static String limit(String s, int max) {
        if (s.length() <= max) return s;
        int end = max - 1;
        if (Character.isHighSurrogate(s.charAt(end - 1))) end--;
        return s.substring(0, end) + "…";
    }
}
