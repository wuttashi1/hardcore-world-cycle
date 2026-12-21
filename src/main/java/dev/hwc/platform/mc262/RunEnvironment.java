package dev.hwc.platform.mc262;

import dev.hwc.state.JsonStore;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;

public record RunEnvironment(long gameTime, Map<String, Long> clocks, int clearTime, int rainTime,
                             int thunderTime, boolean raining, boolean thundering) {
    public static RunEnvironment capture(MinecraftServer server) {
        Map<String, Long> clocks = new HashMap<>();
        server.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).listElements().forEach(clock ->
                clocks.put(clock.key().identifier().toString(), server.clockManager().getTotalTicks(clock)));
        var weather = server.getWeatherData();
        return new RunEnvironment(server.getWorldData().overworldData().getGameTime(), clocks,
                weather.getClearWeatherTime(), weather.getRainTime(), weather.getThunderTime(), weather.isRaining(), weather.isThundering());
    }
    public static void save(MinecraftServer server, Path snapshot) throws IOException {
        new JsonStore<>(snapshot.resolve("environment.json"), RunEnvironment.class).save(capture(server));
    }
    public static void restoreOrReset(MinecraftServer server, Path snapshot) throws IOException {
        var defaults = new RunEnvironment(0, Map.of(), 12000, 0, 0, false, false);
        RunEnvironment state = snapshot == null ? defaults : new JsonStore<>(snapshot.resolve("environment.json"), RunEnvironment.class).loadOrCreate(defaults);
        server.getWorldData().overworldData().setGameTime(state.gameTime());
        server.registryAccess().lookupOrThrow(Registries.WORLD_CLOCK).listElements().forEach(clock ->
                server.clockManager().setTotalTicks(clock, state.clocks().getOrDefault(clock.key().identifier().toString(), 0L)));
        server.setWeatherParameters(state.clearTime(), state.rainTime(), state.raining(), state.thundering());
        server.getWeatherData().setThunderTime(state.thunderTime());
        server.getPlayerList().broadcastAll(server.clockManager().createFullSyncPacket());
        server.getPlayerList().broadcastAll(new ClientboundGameEventPacket(state.raining() ? ClientboundGameEventPacket.START_RAINING : ClientboundGameEventPacket.STOP_RAINING, 0));
        server.getPlayerList().broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, state.raining() ? 1 : 0));
        server.getPlayerList().broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE, state.thundering() ? 1 : 0));
    }
}
