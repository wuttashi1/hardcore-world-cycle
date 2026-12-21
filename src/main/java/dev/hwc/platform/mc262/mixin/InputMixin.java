package dev.hwc.platform.mc262.mixin;

import dev.hwc.HardcoreWorldCycle;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class InputMixin {
    @Shadow public ServerPlayer player;
    @Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
    private void hwc$vote(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle == null || !player.level().getServer().isSameThread() || !cycle.locked()) return;
        if (packet.getAction() == ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND) cycle.vote(player.getUUID());
        ci.cancel();
    }
    @Inject(method = {"handleMovePlayer", "handleMoveVehicle", "handleUseItem", "handleUseItemOn", "handleInteract",
            "handleContainerClick", "handleSetCreativeModeSlot", "handlePlayerCommand", "handleTeleportToEntityPacket"},
            at = @At("HEAD"), cancellable = true)
    private void hwc$freeze(CallbackInfo ci) {
        var cycle = HardcoreWorldCycle.cycle();
        if (cycle != null && player.level().getServer().isSameThread() && cycle.locked()) ci.cancel();
    }
}
