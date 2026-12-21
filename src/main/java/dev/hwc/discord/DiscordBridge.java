package dev.hwc.discord;

import dev.hwc.HardcoreWorldCycle;
import dev.hwc.cycle.CycleState;
import dev.hwc.state.JsonStore;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Driven exclusively on the server thread. HTTP work uses asynchronous JDA requests. */
public final class DiscordBridge {
    public record Board(String channel, String message) {
        public Board {
            if (channel == null || message == null || (!message.isEmpty() && !message.matches("[0-9]{17,20}")))
                throw new IllegalArgumentException("Invalid Discord board state");
        }
    }
    private record Notice(boolean invitation, DiscordCard card) {}
    private static final org.slf4j.Logger LOG = LoggerFactory.getLogger("hardcore-world-cycle");
    private final MinecraftServer server;
    private final JsonStore<DiscordConfig> configStore;
    private final JsonStore<Board> boardStore;
    private final JsonStore<DiscordGuide> guideStore;
    private final JsonStore<Board> guideBoardStore;
    private DiscordGuide guide;
    private Board guideBoard;
    private DiscordCard lastGuide;
    private boolean pendingGuide;
    private long nextGuide;
    private DiscordConfig config;
    private Board board;
    private DiscordTransport transport;
    private final ArrayDeque<Notice> notices = new ArrayDeque<>();
    private CompletableFuture<String> pending;
    private Notice pendingNotice;
    private DiscordCard pendingCard, lastCard;
    private String pendingChannel;
    private long nextAttempt, nextBoard, nextTopic;
    private boolean pendingTopic;
    private String lastTopic = "";
    private String lastError = "none";
    private boolean closed;

    public DiscordBridge(MinecraftServer server, Path path) throws IOException {
        this.server = server;
        configStore = new JsonStore<>(path.resolve("discord.json"), DiscordConfig.class);
        boardStore = new JsonStore<>(path.resolve("discord-state.json"), Board.class);
        board = boardStore.loadOrCreate(new Board("", ""));
        guideStore = new JsonStore<>(path.resolve("discord-guide.json"), DiscordGuide.class);
        guideBoardStore = new JsonStore<>(path.resolve("discord-guide-state.json"), Board.class);
        guideBoard = guideBoardStore.loadOrCreate(new Board("", ""));
        guide = guideStore.loadOrCreate(DiscordGuide.defaults());
        reload();
    }
    public void reload() throws IOException {
        if (pending != null) throw new IllegalStateException("Discord request in progress; retry shortly");
        config = configStore.loadOrCreate(DiscordConfig.defaults());
        if (transport == null && FabricLoader.getInstance().isModLoaded("dcintegration-fabric")) {
            try { transport = new DcintegrationTransport(); }
            catch (LinkageError error) { LOG.error("[HWC] Discord Integration API incompatible", error); }
        }
        lastCard = null; lastTopic = ""; nextBoard = 0; nextAttempt = 0;
    }
    public String status() {
        return "Discord enabled=" + config.enabled() + " | bot=" + (transport != null && transport.ready())
                + " | queued=" + notices.size() + " | last error=" + lastError;
    }
    public void refresh() { lastCard = null; lastGuide = null; }
    public void notice(boolean invitation, String title, String text, int color) {
        if (closed || !config.enabled()) return;
        String channel = invitation ? config.invitationsChannelId() : config.eventsChannelId();
        if (channel.isEmpty()) return;
        if (notices.size() >= 100) {
            LOG.warn("[HWC] Discord event queue full; newest notice omitted"); return;
        }
        notices.addLast(new Notice(invitation, new DiscordCard(title, text, color)));
        refresh();
    }
    public void stateChanged(CycleState old, CycleState next) {
        if (old == null) return;
        if (!old.active().id().equals(next.active().id()))
            notice(false, "🌅 Мир #" + next.active().number() + " открыт", "Новая глава выживания началась. Жизни мира восстановлены.", 0x2ecc71);
        else if (old.phase() != next.phase() && next.phase() == CycleState.Phase.CINEMATIC)
            notice(false, "⌛ Последние мгновения мира #" + next.active().number(), "Началась финальная последовательность. Впереди — сохранение мира и новый цикл.", 0xe67e22);
        else if (old.phase() != next.phase() && next.phase() == CycleState.Phase.FAILED)
            notice(false, "⚠ Цикл приостановлен", "Автоматическое продолжение остановлено. Администратору нужно проверить журнал сервера.", 0xe74c3c);
    }
    public void tick() {
        if (closed) return;
        long now = System.nanoTime();
        if (pending != null) {
            if (!pending.isDone()) return;
            try {
                String id = pending.join(); // completed future only; never blocks
                if (pendingNotice != null) notices.removeFirst();
                else if (pendingTopic) lastTopic = id;
                else if (pendingGuide) {
                    guideBoard = new Board(pendingChannel, id);
                    guideBoardStore.save(guideBoard);
                    lastGuide = pendingCard;
                }
                else {
                    board = new Board(pendingChannel, id);
                    boardStore.save(board);
                    lastCard = pendingCard;
                }
                lastError = "none";
            } catch (Exception error) {
                Throwable cause = error;
                while (cause.getCause() != null) cause = cause.getCause();
                lastError = cause.getClass().getSimpleName();
                LOG.warn("[HWC] Discord delivery failed ({}); retry in 30 seconds", lastError);
                nextAttempt = now + 30_000_000_000L;
            }
            pending = null; pendingNotice = null; pendingTopic = false; pendingGuide = false;
        }
        if (!config.enabled() || now < nextAttempt || transport == null || !transport.ready()) return;
        var notice = notices.peekFirst();
        if (notice != null) {
            pendingChannel = notice.invitation() ? config.invitationsChannelId() : config.eventsChannelId();
            if (pendingChannel.isEmpty()) { notices.removeFirst(); return; }
            pendingNotice = notice;
            pending = transport.publish(config.guildId(), pendingChannel, "", notice.card());
        } else if (now >= nextTopic && !config.topicChannelId().isEmpty() && !topicText().equals(lastTopic)) {
            nextTopic = now + 600_000_000_000L; // Channel metadata has a stricter Discord rate limit than messages.
            pendingTopic = true;
            pending = transport.topic(config.guildId(), config.topicChannelId(), topicText());
        } else if (now >= nextGuide) {
            nextGuide = now + 60_000_000_000L;
            try { guide = guideStore.loadOrCreate(DiscordGuide.defaults()); }
            catch (IOException e) { LOG.warn("[HWC] Invalid discord-guide.json; keeping previous guide"); return; }
            if (!guide.enabled() || guide.channelId().isEmpty()) return;
            var card = guide.card();
            if (card.equals(lastGuide) && guide.channelId().equals(guideBoard.channel())) return;
            pendingGuide = true; pendingCard = card; pendingChannel = guide.channelId();
            String id = pendingChannel.equals(guideBoard.channel()) ? guideBoard.message() : "";
            pending = transport.publish(config.guildId(), pendingChannel, id, card);
        } else if (now >= nextBoard && !config.statusChannelId().isEmpty()) {
            nextBoard = now + config.updateSeconds() * 1_000_000_000L;
            var card = snapshot();
            if (card.equals(lastCard)) return;
            pendingChannel = config.statusChannelId(); pendingCard = card;
            String id = pendingChannel.equals(board.channel()) ? board.message() : "";
            pending = transport.publish(config.guildId(), pendingChannel, id, card);
        }
    }
    private String topicText() {
        var cycle = HardcoreWorldCycle.cycle();
        return "❤ WUTSHY HC • Мир #" + cycle.state().active().number() + " • Жизни: "
                + Math.max(0, cycle.config().deathLimit() - cycle.state().deaths()) + "/" + cycle.config().deathLimit()
                + " • Смертей: " + cycle.state().deaths() + " • " + cycle.state().phase();
    }
    private DiscordCard snapshot() {
        var cycle = HardcoreWorldCycle.cycle();
        var admission = HardcoreWorldCycle.admission();
        int remaining = Math.max(0, cycle.config().deathLimit() - cycle.state().deaths());
        var text = new StringBuilder("**Общие жизни мира: " + remaining + " / " + cycle.config().deathLimit()
                + "**\nСмертей: " + cycle.state().deaths() + " • Фаза: " + cycle.state().phase()
                + "\nОнлайн: " + server.getPlayerList().getPlayerCount() + "\n\n**Участники**\n");
        Map<UUID, String> players = new HashMap<>();
        for (var entry : server.getPlayerList().getWhiteList().getEntries()) {
            var user = entry.getUser(); if (user != null) players.put(user.id(), user.name());
        }
        for (UUID id : admission.verifiedPlayers()) players.putIfAbsent(id,
                server.services().nameToIdCache().get(id).map(p -> p.name()).orElse(id.toString()));
        for (var player : server.getPlayerList().getPlayers()) players.put(player.getUUID(), player.getName().getString());
        var sorted = players.entrySet().stream().sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER)).toList();
        int shown = 0;
        for (var entry : sorted) {
            if (shown == 35) break;
            UUID id = entry.getKey();
            boolean guest = admission.protectedGuest(id);
            text.append(server.getPlayerList().getPlayer(id) != null ? "🟢 " : "⚫ ")
                    .append(DiscordCard.safe(entry.getValue())).append(guest ? " — защищённый гость" : " — хардкор")
                    .append(!guest && !cycle.config().tracks(id) ? " (вне счётчика смертей)" : "").append('\n');
            shown++;
        }
        if (sorted.isEmpty()) text.append("Пока нет участников.\n");
        if (players.size() > shown) text.append("… ещё ").append(players.size() - shown).append(" участников\n");
        text.append("\nЖизни общие на мир. Whitelist даёт вход; второй тотем открывает хардкор.");
        return new DiscordCard("❤ Hardcore • Мир #" + cycle.state().active().number(), text.toString(), remaining == 0 ? 0xe74c3c : 0xc0392b);
    }
    public void close() { closed = true; notices.clear(); }
}
