package dev.hwc.platform.mc262.mixin;

import dev.hwc.HardcoreWorldCycle;
import net.minecraft.server.network.config.PrepareSpawnTask;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PrepareSpawnTask.class)
abstract class JoinGateMixin {
    @Unique private boolean hwc$restart;
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void hwc$gate(CallbackInfoReturnable<Boolean> result) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle == null) return;
        if (cycle.locked()) { hwc$restart = true; result.setReturnValue(false); }
        else if (hwc$restart) {
            hwc$restart = false;
            var self = (PrepareSpawnTask)(Object)this;
            self.close();
            self.start(packet -> {});
        }
    }
}
