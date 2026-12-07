package gg.aurora.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * e4mc vérifie au démarrage la « marque du web » de son propre fichier jar. Embarqué dans Paranoia,
 * il n'a pas de fichier (jar imbriqué) et son initialisation plante : on saute cette vérification,
 * qui ne concerne que les copies d'e4mc téléchargées depuis des sites pirates.
 */
@Pseudo
@Mixin(targets = "link.e4mc.PoisonPill", remap = false)
public class E4mcNestedMixin {
    @Inject(method = "checkMotw", at = @At("HEAD"), cancellable = true, require = 0)
    private static void aurora$nested(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }
}
