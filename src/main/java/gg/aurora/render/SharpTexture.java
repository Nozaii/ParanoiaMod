package gg.aurora.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import net.minecraft.client.renderer.texture.DynamicTexture;

import java.util.function.Supplier;

/**
 * Texture dynamique filtrée en « nearest », sans mipmap : les images et GIF importés par les joueurs
 * (chat, pages) gardent leurs pixels nets au lieu d'être adoucis par le filtrage linéaire.
 */
public class SharpTexture extends DynamicTexture {
    public SharpTexture(Supplier<String> label, NativeImage image) {
        super(label, image);
    }

    @Override
    public GpuSampler getSampler() {
        return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
    }
}
