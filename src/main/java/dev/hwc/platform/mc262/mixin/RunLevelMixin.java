package dev.hwc.platform.mc262.mixin;

import dev.hwc.HardcoreWorldCycle;
import dev.hwc.platform.mc262.RunDimensions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.WorldOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(ServerLevel.class)
abstract class RunLevelMixin {
    @Inject(method = "getSeed", at = @At("HEAD"), cancellable = true)
    private void hwc$seed(CallbackInfoReturnable<Long> result) {
        Long seed = RunDimensions.seed(((ServerLevel)(Object)this).dimension());
        if (seed != null) result.setReturnValue(seed);
    }
    // Constructor's structure and dragon initialization bypass getSeed().
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/WorldOptions;seed()J"))
    private long hwc$constructionSeed(WorldOptions options) {
        Long seed = RunDimensions.constructionSeed();
        return seed == null ? options.seed() : seed;
    }
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void hwc$quiesce(CallbackInfo ci) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle != null && cycle.quiescent(((ServerLevel)(Object)this).dimension())) ci.cancel();
    }
    @Inject(method = "save", at = @At("HEAD"), cancellable = true)
    private void hwc$immutableSnapshot(CallbackInfo ci) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle != null && cycle.snapshotInProgress(((ServerLevel)(Object)this).dimension())) ci.cancel();
    }
}
