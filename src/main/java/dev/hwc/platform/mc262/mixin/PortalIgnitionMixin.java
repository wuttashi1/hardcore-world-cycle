package dev.hwc.platform.mc262.mixin;

import dev.hwc.HardcoreWorldCycle;
import dev.hwc.platform.mc262.RunDimensions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BaseFireBlock.class)
abstract class PortalIgnitionMixin {
    @Inject(method = "inPortalDimension", at = @At("HEAD"), cancellable = true)
    private static void hwc$allow(Level level, CallbackInfoReturnable<Boolean> result) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle != null && cycle.isRun(level.dimension()))
            result.setReturnValue(!cycle.locked() && RunDimensions.part(level.dimension()) != RunDimensions.Part.END);
    }
}
