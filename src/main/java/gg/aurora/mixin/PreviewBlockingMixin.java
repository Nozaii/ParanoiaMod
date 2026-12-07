package gg.aurora.mixin;

import gg.aurora.module.ShieldModules;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.conditional.IsUsingItem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Wardrobe preview: the shield picks its raised (blocking) model while the preview resolves it. */
@Mixin(IsUsingItem.class)
public class PreviewBlockingMixin {
    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private void aurora$previewBlocking(ItemStack stack, ClientLevel level, LivingEntity entity, int seed, ItemDisplayContext ctx,
                                        CallbackInfoReturnable<Boolean> cir) {
        if (ShieldModules.previewBlocking) cir.setReturnValue(true);
    }
}
