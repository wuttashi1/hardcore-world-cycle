package dev.hwc.platform.mc262.mixin;

import dev.hwc.HardcoreWorldCycle;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftServer.class)
abstract class SnapshotSaveMixin {
    @Inject(method = {"saveEverything", "saveAllChunks"}, at = @At("HEAD"), cancellable = true)
    private void hwc$protectSnapshot(CallbackInfoReturnable<Boolean> result) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle != null && cycle.savesBlocked()) result.setReturnValue(false);
    }
}
