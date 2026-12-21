package dev.hwc.platform.mc262.mixin;

import dev.hwc.HardcoreWorldCycle;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerPlayer.class)
abstract class PlayerDeathMixin {
    @Inject(method = "die", at = @At("HEAD"), cancellable = true)
    private void hwc$death(DamageSource source, CallbackInfo ci) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle != null && cycle.death((ServerPlayer)(Object)this, source)) ci.cancel();
    }
}
