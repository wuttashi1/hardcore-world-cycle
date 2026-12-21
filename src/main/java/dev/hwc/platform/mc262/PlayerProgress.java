package dev.hwc.platform.mc262;

import dev.hwc.config.HwcConfig;
import dev.hwc.platform.mc262.mixin.StatsAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;

public final class PlayerProgress {
    public static void healthy(ServerPlayer player) {
        player.setHealth(player.getMaxHealth());
        player.setAbsorptionAmount(0);
        player.clearFire();
        player.removeAllEffects();
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(5);
        player.resetFallDistance();
    }
    public static void fresh(ServerPlayer player, HwcConfig config) {
        if (config.newWorld().resetPlayerData()) {
            player.closeContainer();
            player.getInventory().clearContent();
            player.getEnderChestInventory().clearContent();
            player.setExperiencePoints(0);
            player.setExperienceLevels(0);
            player.totalExperience = 0;
            player.experienceProgress = 0;
            player.setRespawnPosition(null, false);
            player.getInventory().setChanged();
            player.containerMenu.broadcastChanges();
            for (var recipe : player.getRecipeBook().pack().known()) player.getRecipeBook().remove(recipe);
            player.getRecipeBook().sendInitialRecipeBook(player);
        }
        healthy(player);
        player.setGameMode(GameType.SURVIVAL);
    }
    public static void refreshProgress(ServerPlayer player, MinecraftServer server, HwcConfig config, Path restore) throws IOException {
        Path root = server.getWorldPath(LevelResource.ROOT);
        String id = player.getUUID().toString();
        if (config.newWorld().resetStatistics() || restore != null) {
            var values = ((StatsAccess)player.getStats()).hwc$values();
            for (var stat : new ArrayList<>(values.keySet())) player.getStats().setValue(player, stat, 0);
            Path saved = restore == null ? null : restore.resolve("stats/" + id + ".json");
            if (saved != null && Files.isRegularFile(saved)) {
                try (var reader = Files.newBufferedReader(saved)) { player.getStats().parse(server.getFixerUpper(), com.google.gson.JsonParser.parseReader(reader)); }
            }
            player.getStats().markAllDirty();
            player.getStats().sendStats(player);
            player.getStats().save();
        }
        if (config.newWorld().resetAdvancements() || restore != null) {
            Path file = root.resolve("advancements/" + id + ".json");
            Files.createDirectories(file.getParent());
            Path saved = restore == null ? null : restore.resolve("advancements/" + id + ".json");
            if (saved != null && Files.isRegularFile(saved)) Files.copy(saved, file, StandardCopyOption.REPLACE_EXISTING);
            else Files.writeString(file, "{}");
            player.getAdvancements().reload(server.getAdvancements());
            player.getAdvancements().flushDirty(player, true);
        }
    }
}
