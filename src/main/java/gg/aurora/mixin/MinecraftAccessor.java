package gg.aurora.mixin;

import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.pipeline.RenderTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Upscaling FSR : cible de rendu principale échangée. */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {
    //? if <26.2 {
    @Mutable
    @Accessor("mainRenderTarget")
    void aurora$setMainRenderTarget(RenderTarget target);
    //?}
}
