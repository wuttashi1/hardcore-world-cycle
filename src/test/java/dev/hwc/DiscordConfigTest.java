package dev.hwc;

import dev.hwc.discord.*;
import dev.hwc.state.JsonStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class DiscordConfigTest {
    @TempDir Path directory;
    @Test void optionalBridgeLoadsWithoutDiscordLibraries() throws Exception {
        assertNotNull(Class.forName("dev.hwc.discord.DiscordBridge"));
        assertFalse(DiscordConfig.defaults().enabled());
    }
    @Test void rejectsMalformedIdsAndTooFrequentUpdates() {
        assertThrows(IllegalArgumentException.class, () -> new DiscordConfig(true, "", "@everyone", "", "", "", 30));
        assertThrows(IllegalArgumentException.class, () -> new DiscordConfig(true, "", "", "", "", "", 0));
    }
    @Test void configurationPersistsExactChannelIds() throws Exception {
        var config = new DiscordConfig(true, "", "123456789012345678", "", "", "123456789012345678", 30);
        var store = new JsonStore<>(directory.resolve("discord.json"), DiscordConfig.class);
        store.save(config);
        assertEquals(config, store.loadOrCreate(DiscordConfig.defaults()));
        assertFalse(Files.readString(directory.resolve("discord.json")).contains("botToken"));
    }
    @Test void corruptConfigurationIsNotOverwritten() throws Exception {
        var file = directory.resolve("discord.json"); Files.writeString(file, "{broken");
        assertThrows(java.io.IOException.class, () -> new JsonStore<>(file, DiscordConfig.class).loadOrCreate(DiscordConfig.defaults()));
        assertEquals("{broken", Files.readString(file));
    }
    @Test void escapeMentionsAndLimitDiscordPayloadWithoutBreakingUnicode() {
        var safe = DiscordCard.safe("@everyone <@123> **test**\nnew");
        assertFalse(safe.contains("@")); assertFalse(safe.contains("<")); assertFalse(safe.contains("\n"));
        var card = new DiscordCard("a".repeat(255) + "😀", "b".repeat(3998) + "😀xx", 0);
        assertTrue(card.title().length() <= 256); assertTrue(card.description().length() <= 4000);
        assertFalse(Character.isHighSurrogate(card.description().charAt(card.description().length() - 2)));
    }
}
