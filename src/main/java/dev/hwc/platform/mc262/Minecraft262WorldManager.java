package dev.hwc.platform.mc262;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Transition uses a vanilla dimension type; no client code or custom packets. */
public final class Minecraft262WorldManager {
    public static final ResourceKey<Level> TRANSITION = ResourceKey.create(Registries.DIMENSION,
            Identifier.fromNamespaceAndPath("hardcore-world-cycle", "transition"));
    private record ReturnPoint(ResourceKey<Level> dimension, double x, double y, double z, float yaw, float pitch) {}
    private final Map<UUID, ReturnPoint> returns = new HashMap<>();

    public ServerLevel prepareTransition(MinecraftServer server) {
        ServerLevel transition = server.getLevel(TRANSITION);
        if (transition == null) throw new IllegalStateException("Transition dimension was not loaded; aborting transfer");
        // Enclosed room protects survival players without altering their game mode.
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) for (int y = 63; y <= 69; y++) {
            boolean shell = y == 63 || y == 69 || Math.abs(x) == 8 || Math.abs(z) == 8;
            transition.setBlockAndUpdate(new BlockPos(x, y, z), (shell ? Blocks.BEDROCK : Blocks.AIR).defaultBlockState());
        }
        return transition;
    }
    public void testTransition(ServerPlayer player, MinecraftServer server) {
        if (player.level().dimension().equals(TRANSITION)) throw new IllegalStateException("Already in transition; use /hwc test return");
        if (!player.isAlive()) throw new IllegalStateException("Transition test requires a living player");
        ServerLevel destination = prepareTransition(server);
        var point = new ReturnPoint(player.level().dimension(), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        if (!player.teleportTo(destination, 0.5, 64, 0.5, Set.of(), 0, 0, true))
            throw new IllegalStateException("Teleport was rejected");
        player.resetFallDistance();
        returns.put(player.getUUID(), point);
    }
    public void testReturn(ServerPlayer player, MinecraftServer server) {
        ReturnPoint point = returns.get(player.getUUID());
        if (point == null) throw new IllegalStateException("No return point in this session; use vanilla /execute in minecraft:overworld run tp");
        ServerLevel destination = server.getLevel(point.dimension());
        if (destination == null) throw new IllegalStateException("Original dimension is unavailable");
        if (!player.teleportTo(destination, point.x(), point.y(), point.z(), Set.of(), point.yaw(), point.pitch(), true))
            throw new IllegalStateException("Return teleport was rejected");
        player.resetFallDistance();
        returns.remove(player.getUUID());
    }
}
