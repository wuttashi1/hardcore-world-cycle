package dev.hwc.platform.mc262.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.util.Map;
import java.util.concurrent.Executor;

@Mixin(MinecraftServer.class)
public interface ServerAccess {
    @Accessor("levels") Map<ResourceKey<Level>, ServerLevel> hwc$levels();
    @Accessor("storageSource") LevelStorageSource.LevelStorageAccess hwc$storage();
    @Accessor("executor") Executor hwc$executor();
}
