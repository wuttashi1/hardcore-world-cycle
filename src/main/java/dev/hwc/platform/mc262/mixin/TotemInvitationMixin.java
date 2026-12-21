package dev.hwc.platform.mc262.mixin;

import dev.hwc.platform.mc262.TotemInvitations;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class TotemInvitationMixin {
    @Unique private ItemStack hwc$consumedProtection = ItemStack.EMPTY;

    @Inject(method = "checkTotemDeathProtection", at = @At("HEAD"))
    private void hwc$capture(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        hwc$consumedProtection = ItemStack.EMPTY;
        if (!((Object)this instanceof ServerPlayer player)) return;
        // Match vanilla's first DEATH_PROTECTION item, including hand priority.
        for (var hand : InteractionHand.values()) {
            var stack = player.getItemInHand(hand);
            if (stack.has(DataComponents.DEATH_PROTECTION)) {
                hwc$consumedProtection = stack.copy();
                break;
            }
        }
    }

    @Inject(method = "checkTotemDeathProtection", at = @At("RETURN"))
    private void hwc$invite(DamageSource source, CallbackInfoReturnable<Boolean> cir) {
        var consumed = hwc$consumedProtection;
        hwc$consumedProtection = ItemStack.EMPTY;
        if (cir.getReturnValueZ() && (Object)this instanceof ServerPlayer player)
            TotemInvitations.activated(player, consumed);
    }
}
