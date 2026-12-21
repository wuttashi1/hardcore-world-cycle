package dev.hwc.platform.mc262.mixin;

import dev.hwc.HardcoreWorldCycle;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
abstract class StorageFailureMixin {
    @Inject(method = "reportChunkSaveFailure", at = @At("HEAD"))
    private void hwc$saveFailure(Throwable error, RegionStorageInfo storage, ChunkPos pos, CallbackInfo ci) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle != null) cycle.storageFailure(error);
    }
}
