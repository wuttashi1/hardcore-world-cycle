package dev.hwc.platform.mc262.mixin;

import dev.hwc.HardcoreWorldCycle;
import dev.hwc.platform.mc262.RunDimensions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.EndPortalBlock;
import net.minecraft.world.level.levelgen.feature.EndPlatformFeature;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EndPortalBlock.class)
abstract class EndPortalMixin {
    @Inject(method = "getPortalDestination", at = @At("HEAD"), cancellable = true)
    private void hwc$destination(ServerLevel source, Entity entity, BlockPos entry, CallbackInfoReturnable<TeleportTransition> result) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle == null || !cycle.isRun(source.dimension())) return;
        if (cycle.locked()) { result.setReturnValue(null); return; }
        boolean leaving = RunDimensions.part(source.dimension()) == RunDimensions.Part.END;
        var level = cycle.level(leaving ? RunDimensions.Part.OVERWORLD : RunDimensions.Part.END);
        Vec3 pos = cycle.spawn();
        if (!leaving) {
            EndPlatformFeature.createEndPlatform(level, ServerLevel.END_SPAWN_POINT.below(), true);
            pos = Vec3.atBottomCenterOf(ServerLevel.END_SPAWN_POINT);
        }
        result.setReturnValue(new TeleportTransition(level, pos, Vec3.ZERO, 0, 0, TeleportTransition.PLAY_PORTAL_SOUND.then(TeleportTransition.PLACE_PORTAL_TICKET)));
    }
}
