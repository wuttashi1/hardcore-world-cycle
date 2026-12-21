package dev.hwc.platform.mc262.mixin;

import dev.hwc.HardcoreWorldCycle;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.players.*;
import net.minecraft.world.level.storage.LevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.Optional;

@Mixin(PlayerList.class)
abstract class PlayerDataMixin {
    @Inject(method = "save", at = @At("HEAD"), cancellable = true)
    private void hwc$deferLogoutSave(CallbackInfo ci) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle != null && cycle.savesBlocked()) ci.cancel();
    }
    @Inject(method = "loadPlayerData", at = @At("RETURN"), cancellable = true)
    private void hwc$route(NameAndId player, CallbackInfoReturnable<Optional<CompoundTag>> result) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle != null && cycle.ready()) result.setReturnValue(Optional.of(cycle.playerData(player.id(), result.getReturnValue().orElseGet(CompoundTag::new))));
    }
    @Redirect(method = "placeNewPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/storage/LevelData;isHardcore()Z"))
    private boolean hwc$hardcoreHearts(LevelData data) { return true; }
}
