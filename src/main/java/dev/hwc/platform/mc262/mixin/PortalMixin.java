package dev.hwc.platform.mc262.mixin;

import dev.hwc.HardcoreWorldCycle;
import dev.hwc.platform.mc262.RunDimensions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NetherPortalBlock.class)
abstract class PortalMixin {
    @Shadow private TeleportTransition getExitPortal(ServerLevel level, Entity entity, BlockPos entry, BlockPos exit, boolean toNether, WorldBorder border) { throw new AssertionError(); }
    @Inject(method = "getPortalDestination", at = @At("HEAD"), cancellable = true)
    private void hwc$destination(ServerLevel source, Entity entity, BlockPos entry, CallbackInfoReturnable<TeleportTransition> result) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle == null || !cycle.isRun(source.dimension())) return;
        if (cycle.locked()) { result.setReturnValue(null); return; }
        boolean toNether = RunDimensions.part(source.dimension()) != RunDimensions.Part.NETHER;
        var target = cycle.level(toNether ? RunDimensions.Part.NETHER : RunDimensions.Part.OVERWORLD);
        double scale = DimensionType.getTeleportationScale(source.dimensionType(), target.dimensionType());
        var border = target.getWorldBorder();
        result.setReturnValue(getExitPortal(target, entity, entry, border.clampToBounds(entity.getX()*scale, entity.getY(), entity.getZ()*scale), toNether, border));
    }
}
