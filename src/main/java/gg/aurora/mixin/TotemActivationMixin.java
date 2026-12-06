package gg.aurora.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No Totem Animation : pas de totem géant à l'écran (l'animation démarre ici). */
//? if >=26.3 {
/*@Mixin(net.minecraft.client.player.ItemActivation.class)
*///?} else {
@Mixin(net.minecraft.client.renderer.ScreenEffectRenderer.class)
//?}
public class TotemActivationMixin {
    //? if >=26.3 {
    /*private static final String START = "activate";
    *///?} else {
    private static final String START = "displayItemActivation";
    //?}

    @Inject(method = START, at = @At("HEAD"), cancellable = true)
    private void aurora$totem(net.minecraft.world.item.ItemStack stack, net.minecraft.util.RandomSource random, CallbackInfo ci) {
        if (!stack.is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING)) return;
        if (gg.aurora.module.ExtraModules.NO_TOTEM_ANIM.enabled || gg.aurora.module.ClientModules.onTotem()) ci.cancel();
    }
}
