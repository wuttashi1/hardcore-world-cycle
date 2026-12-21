package dev.hwc;
import dev.hwc.discord.DiscordGuide;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class DiscordGuideTest {
    @Test void guideContainsConnectionDetailsAndBothTotemStages() {
        var guide = DiscordGuide.defaults();
        var text = guide.card().description();
        assertTrue(text.contains(guide.modpackUrl()));
        assertTrue(text.contains(guide.serverAddress()));
        assertTrue(text.contains("Первый тотем"));
        assertTrue(text.contains("Второй тотем"));
        assertTrue(text.endsWith("мира.*\n"));
    }
    @Test void replacingLinkChangesSameGuidePayload() {
        var a = DiscordGuide.defaults();
        var b = new DiscordGuide(true, "123456789012345678", "https://modrinth.com/share/NewCode", a.serverAddress());
        assertFalse(b.card().description().contains(a.modpackUrl()));
        assertTrue(b.card().description().contains(b.modpackUrl()));
    }
    @Test void rejectInjectedOrUnrelatedLinks() {
        for (String url : new String[]{"https://evil.test/share/code", "https://modrinth.com/share/code)@everyone", "https://modrinth.com/share/code#x"})
            assertThrows(IllegalArgumentException.class, () -> new DiscordGuide(true, "", url, "localhost:25565"));
    }
}
