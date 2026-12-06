package gg.aurora.render;

import com.mojang.blaze3d.textures.GpuTextureView;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Atlas des polices du client (Inter, Space Grotesk), échantillonnés en LINEAR par SmoothFontMixins. */
public final class SmoothFonts {
    private SmoothFonts() {}

    public static final Set<GpuTextureView> VIEWS = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
}
