package dev.hwc.platform.mc262;

import dev.hwc.cycle.Run;
import dev.hwc.platform.mc262.mixin.ServerAccess;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.dimension.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.Vec3;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Numbered gameplay sets; vanilla root worlds stay mounted as server infrastructure. */
public final class RunDimensions {
    public enum Part { OVERWORLD, NETHER, END }
    private static final Map<ResourceKey<Level>, Long> SEEDS = new ConcurrentHashMap<>();
    private static final ThreadLocal<Long> CONSTRUCTION_SEED = new ThreadLocal<>();
    public static Long seed(ResourceKey<Level> key) { return SEEDS.get(key); }
    public static Long constructionSeed() { return CONSTRUCTION_SEED.get(); }
    public static ResourceKey<Level> key(Run run, Part part) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("hardcore-world-cycle",
                run.path() + "_" + part.name().toLowerCase(Locale.ROOT)));
    }
    public static boolean contains(Run run, ResourceKey<Level> key) {
        return Arrays.stream(Part.values()).anyMatch(part -> key(run, part).equals(key));
    }
    public static Part part(ResourceKey<Level> key) {
        for (Part part : Part.values()) if (key.identifier().getPath().endsWith("_" + part.name().toLowerCase(Locale.ROOT))) return part;
        throw new IllegalArgumentException("Not a run dimension");
    }
    public static Path folder(MinecraftServer server, Run run, Part part) {
        return ((ServerAccess) server).hwc$storage().getDimensionPath(key(run, part));
    }
    public ServerLevel open(MinecraftServer server, Run run, Part part) {
        var key = key(run, part);
        if (server.getLevel(key) != null) return server.getLevel(key);
        var registry = server.registryAccess();
        var types = registry.lookupOrThrow(Registries.DIMENSION_TYPE);
        var settings = registry.lookupOrThrow(Registries.NOISE_SETTINGS);
        BiomeSource biomes;
        if (part == Part.END) biomes = TheEndBiomeSource.create(registry.lookupOrThrow(Registries.BIOME));
        else biomes = MultiNoiseBiomeSource.createFromPreset(registry.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(part == Part.NETHER ? MultiNoiseBiomeSourceParameterLists.NETHER : MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var type = types.getOrThrow(switch (part) {
            case OVERWORLD -> BuiltinDimensionTypes.OVERWORLD;
            case NETHER -> BuiltinDimensionTypes.NETHER;
            case END -> BuiltinDimensionTypes.END;
        });
        var noise = settings.getOrThrow(switch (part) {
            case OVERWORLD -> NoiseGeneratorSettings.OVERWORLD;
            case NETHER -> NoiseGeneratorSettings.NETHER;
            case END -> NoiseGeneratorSettings.END;
        });
        var access = (ServerAccess) server;
        SEEDS.put(key, run.seed());
        CONSTRUCTION_SEED.set(run.seed());
        try {
            var level = new ServerLevel(server, access.hwc$executor(), access.hwc$storage(),
                    new DerivedLevelData(server.getWorldData(), server.getWorldData().overworldData()), key,
                    new LevelStem(type, new NoiseBasedChunkGenerator(biomes, noise)), false,
                    BiomeManager.obfuscateSeed(run.seed()), part == Part.OVERWORLD ? List.of(
                            new PhantomSpawner(), new PatrolSpawner(), new net.minecraft.world.entity.npc.CatSpawner(),
                            new net.minecraft.world.entity.ai.village.VillageSiege(),
                            new net.minecraft.world.entity.npc.wanderingtrader.WanderingTraderSpawner(server.getDataStorage())) : List.of(), false);
            access.hwc$levels().put(key, level);
            level.getWorldBorder().setAbsoluteMaxSize(server.getAbsoluteMaxWorldSize());
            server.getPlayerList().addWorldborderListener(level);
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents.LOAD.invoker().onLevelLoad(server, level);
            return level;
        } catch (RuntimeException e) { SEEDS.remove(key); throw e; }
        finally { CONSTRUCTION_SEED.remove(); }
    }
    public void openSet(MinecraftServer server, Run run) {
        for (Part part : Part.values()) open(server, run, part);
    }
    public void closeSet(MinecraftServer server, Run run) throws IOException {
        // All preconditions are checked before closing any dimension.
        for (Part part : Part.values()) {
            var level = server.getLevel(key(run, part));
            if (level != null && !level.players().isEmpty()) throw new IOException("Players remain in " + level.dimension().identifier());
        }
        for (Part part : Part.values()) {
            var key = key(run, part);
            var level = server.getLevel(key);
            if (level == null) continue;
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents.UNLOAD.invoker().onLevelUnload(server, level);
            level.close();
            ((ServerAccess) server).hwc$levels().remove(key);
            SEEDS.remove(key);
        }
    }
    public Vec3 spawn(MinecraftServer server, Run run) {
        var level = server.getLevel(key(run, Part.OVERWORLD));
        BlockPos candidate = level.getChunkSource().randomState().sampler().findSpawnPosition();
        // Bounded search prevents thousands of synchronous chunk requests.
        ChunkPos center = ChunkPos.containing(candidate);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            BlockPos safe = PlayerSpawnFinder.getSpawnPosInChunk(level, new ChunkPos(center.x() + dx, center.z() + dz));
            if (safe != null) return Vec3.atBottomCenterOf(safe);
        }
        int y = Math.min(level.getMaxY() - 4, Math.max(level.getMinY() + 4,
                level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, candidate.getX(), candidate.getZ()) + 2));
        BlockPos pos = new BlockPos(candidate.getX(), y, candidate.getZ());
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            level.setBlockAndUpdate(pos.offset(dx, -1, dz), net.minecraft.world.level.block.Blocks.OBSIDIAN.defaultBlockState());
            for (int dy = 0; dy < 3; dy++) level.setBlockAndUpdate(pos.offset(dx, dy, dz), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        return Vec3.atBottomCenterOf(pos);
    }
    public static void teleport(ServerPlayer player, ServerLevel level, Vec3 pos) {
        player.stopRiding();
        player.setCamera(player);
        if (!player.teleportTo(level, pos.x, pos.y, pos.z, Set.of(), 0, 0, true)) throw new IllegalStateException("Player transfer rejected");
        player.resetFallDistance();
        player.setDeltaMovement(Vec3.ZERO);
    }
}
