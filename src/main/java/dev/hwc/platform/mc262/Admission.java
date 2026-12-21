package dev.hwc.platform.mc262;

import dev.hwc.state.JsonStore;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import java.nio.file.Path;
import java.io.IOException;
import java.util.*;

/** Admission is server-wide and deliberately independent of run backups/restores. */
public final class Admission {
    public record State(boolean enabled, Set<UUID> verified) {
        public State { verified = Set.copyOf(Objects.requireNonNull(verified)); }
    }
    private final JsonStore<State> store;
    private State state;
    public Admission(Path directory) throws IOException {
        store = new JsonStore<>(directory.resolve("admission.json"), State.class);
        state = store.loadOrCreate(new State(true, Set.of()));
    }
    public Set<UUID> verifiedPlayers() { return state.verified(); }
    public boolean verified(UUID id) { return state.verified().contains(id); }
    public boolean protectedGuest(UUID id) { return state.enabled() && !verified(id); }
    public String status() { return "Admission enabled=" + state.enabled() + " | verified=" + state.verified(); }
    public void set(UUID id, boolean approved, MinecraftServer server) throws IOException {
        boolean changed = verified(id) != approved;
        var ids = new HashSet<>(state.verified());
        if (approved) ids.add(id); else ids.remove(id);
        save(new State(state.enabled(), ids));
        var player = server.getPlayerList().getPlayer(id);
        if (player != null) player.setGameMode(protectedGuest(id) ? GameType.ADVENTURE : GameType.SURVIVAL);
        if (changed) {
            String name = player != null ? player.getName().getString() : id.toString();
            dev.hwc.HardcoreWorldCycle.discordNotice(false, approved ? "🔥 Новый хардкорщик" : "🛡 Защищённый гость",
                    dev.hwc.discord.DiscordCard.safe(name) + (approved ? " получил допуск к хардкор-выживанию." : " возвращён в защищённый режим."), approved ? 0xe67e22 : 0x3498db);
        }
    }
    public void enabled(boolean enabled, MinecraftServer server) throws IOException {
        save(new State(enabled, state.verified()));
        for (var player : server.getPlayerList().getPlayers())
            player.setGameMode(protectedGuest(player.getUUID()) ? GameType.ADVENTURE : GameType.SURVIVAL);
    }
    private void save(State next) throws IOException { store.save(next); state = next; }
    public void apply(ServerPlayer player) {
        if (protectedGuest(player.getUUID()) && player.gameMode() != GameType.ADVENTURE)
            player.setGameMode(GameType.ADVENTURE);
    }
}
