package gg.aurora.mixin;

import gg.aurora.Host;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * e4mc (embarqué) ne donne l'adresse de son tunnel que dans le chat : on la lit au passage
 * (le domaine est la valeur du clic « copier » du message domainAssigned).
 */
@Pseudo
@Mixin(targets = "link.e4mc.Mirror", remap = false)
public class E4mcDomainMixin {
    @Inject(method = "addMessage", at = @At("HEAD"), require = 0)
    private static void aurora$domain(Component message, CallbackInfo ci) {
        if (!(message.getContents() instanceof TranslatableContents t) || !t.getKey().equals("text.e4mc_minecraft.domainAssigned")) return;
        for (Component part : message.toFlatList()) {
            if (part.getStyle().getClickEvent() instanceof ClickEvent.CopyToClipboard copy) {
                Host.domainAssigned(copy.value());
                return;
            }
        }
    }
}
