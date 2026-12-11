package gg.aurora.mixin;

import gg.aurora.module.Modules;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import com.mojang.blaze3d.platform.InputConstants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Module shortcuts: one press event = one toggle (key repeat ignored), even for a tap shorter than a tick. */
@Mixin(KeyboardHandler.class)
public class ModuleKeysMixin {
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void aurora$moduleKey(long window, int action, KeyEvent event, CallbackInfo ci) {
        if (action == InputConstants.PRESS) Modules.onKeyPress(event.key());
    }
}
