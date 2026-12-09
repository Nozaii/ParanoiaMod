package gg.aurora;

import com.mojang.blaze3d.platform.NativeImage;
import gg.aurora.cosmetic.Cosmetics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shields imported by the player (picture or GIF on the front of the plate), stored in config/aurora/shields like
 * the imported capes: name.png holds the model texture of every frame stacked top to bottom, name.anim their times.
 * Shared with the other Paranoia players through the server (see {@link Media#sharedShieldCode}).
 */
public final class Shields {
    private Shields() {}

    public static final String PREFIX = "imported_";
    private static final int COLOR = 0xD7DCE5;
    private static volatile List<Cosmetics.Item> imported = List.of();
    private static final Map<String, Loaded> LOADED = new ConcurrentHashMap<>();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    static {
        scan();
    }

    public static Path folder() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("aurora/shields");
    }

    public static boolean isImported(String id) {
        return id != null && id.startsWith(PREFIX);
    }

    /** Imported shields, as wardrobe items. */
    public static List<Cosmetics.Item> imported() {
        return imported;
    }

    /** Lists the PNG files of the folder. */
    public static void scan() {
        List<Cosmetics.Item> out = new ArrayList<>();
        try (var files = Files.list(folder())) {
            files.map(f -> f.getFileName().toString()).filter(n -> n.toLowerCase(Locale.ROOT).endsWith(".png")).sorted().forEach(n ->
                    out.add(new Cosmetics.Item(Cosmetics.Type.SHIELD, PREFIX + slug(n), n.substring(0, n.length() - 4), Capes.Rarity.IMPORTED, COLOR, null)));
        } catch (java.io.IOException e) {
            // no folder yet
        }
        imported = List.copyOf(out);
    }

    static String slug(String file) {
        String base = file.replaceAll("(?i)\\.(png|gif|jpe?g)$", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_");
        if (base.length() > 14) base = base.substring(0, 14); // the id goes through the profile (24 characters at most)
        return base.isEmpty() ? "shield" : base;
    }

    /** File of an imported shield, or null. */
    public static Path file(String id) {
        if (!isImported(id)) return null;
        for (Cosmetics.Item it : imported) {
            if (it.id().equals(id)) return folder().resolve(it.name() + ".png");
        }
        return null;
    }

    // ------------------------------------------------------------------ textures

    private record Loaded(Identifier model, Identifier icon, Anim anim) {}

    /** Model texture of an imported shield (current frame of a GIF), or null while it cannot be read. */
    public static Identifier model(String id) {
        Loaded l = load(id);
        if (l == null) return null;
        if (l.anim != null) l.anim.update();
        return l.model;
    }

    /** Wardrobe card texture (256 x 256). */
    public static Identifier icon(String id) {
        Loaded l = load(id);
        return l == null ? Identifier.fromNamespaceAndPath("aurora", "textures/cosmetic/shield_paranoia.png") : l.icon;
    }

    private static Loaded load(String id) {
        Loaded l = LOADED.get(id);
        if (l != null || FAILED.contains(id) || !com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) return l;
        Path f = file(id);
        try (var in = Files.newInputStream(f)) {
            NativeImage img = NativeImage.read(in);
            int w = img.getWidth();
            int[] delays = CapeImport.readDelays(folder(), f.getFileName().toString());
            int n = delays == null ? 1 : delays.length;
            if (w < 64 || w % 64 != 0 || img.getHeight() != w * n) {
                img.close();
                throw new java.io.IOException("not a shield texture");
            }
            int[] strip = img.getPixels();
            img.close();
            String key = id.substring(PREFIX.length());
            Identifier model = Identifier.fromNamespaceAndPath("aurora", "imported_shield/" + key);
            Identifier icon = Identifier.fromNamespaceAndPath("aurora", "imported_shield_icon/" + key);
            CapeImport.Frames faces = ShieldImport.faces(strip, w, delays == null ? new int[]{100} : delays);
            Minecraft.getInstance().getTextureManager().register(icon, new DynamicTexture(() -> "Paranoia shield icon",
                    image(256, 256, ShieldImport.icon(faces.argb().get(0), faces.w(), faces.h()), 0)));
            NativeImage[] frames = new NativeImage[n];
            for (int i = 0; i < n; i++) frames[i] = image(w, w, strip, i * w * w);
            NativeImage shown = new NativeImage(w, w, false);
            shown.copyFrom(frames[0]);
            DynamicTexture tex = new DynamicTexture(() -> "Paranoia shield", shown);
            Minecraft.getInstance().getTextureManager().register(model, tex);
            Anim anim = null;
            if (n > 1) anim = new Anim(frames, delays, tex);
            else frames[0].close();
            l = new Loaded(model, icon, anim);
            LOADED.put(id, l);
            return l;
        } catch (Exception e) {
            AuroraClient.LOGGER.warn("Imported shield {} unreadable: {}", id, e.toString());
            FAILED.add(id);
            return null;
        }
    }

    static NativeImage image(int w, int h, int[] px, int offset) {
        NativeImage img = new NativeImage(w, h, false);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) img.setPixel(x, y, px[offset + y * w + x]);
        }
        return img;
    }

    /** Frames of an animated texture, the registered texture shows the current one. */
    static final class Anim {
        final NativeImage[] frames;
        final int[] ends;
        final DynamicTexture tex;
        int shown;

        Anim(NativeImage[] frames, int[] delays, DynamicTexture tex) {
            this.frames = frames;
            this.tex = tex;
            ends = new int[delays.length];
            int t = 0;
            for (int i = 0; i < delays.length; i++) ends[i] = t += Math.max(20, delays[i]);
        }

        void update() {
            if (!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread()) return;
            int t = (int) (System.currentTimeMillis() % ends[ends.length - 1]), f = 0;
            while (ends[f] <= t) f++;
            if (f == shown) return;
            shown = f;
            tex.getPixels().copyFrom(frames[f]);
            tex.upload();
        }

        void close() {
            for (NativeImage f : frames) f.close();
        }
    }

    private static void forget(String id) {
        Loaded l = LOADED.remove(id);
        FAILED.remove(id);
        if (l == null) return;
        if (l.anim != null) l.anim.close();
        Minecraft.getInstance().getTextureManager().release(l.model);
        Minecraft.getInstance().getTextureManager().release(l.icon);
    }

    // ------------------------------------------------------------------ import

    /** File picker off the render thread, then crop and build. */
    public static void importDialog() {
        Thread t = new Thread(() -> {
            String path = Compat.fileDialog(false, "Import a shield", "", "PNG, JPEG or GIF image", "png", "gif", "jpg", "jpeg");
            if (path == null) return;
            Path src = Path.of(path);
            try {
                if (Files.size(src) > 16L << 20) {
                    fail("The file is over 16 MB");
                    return;
                }
                CapeImport.Frames frames = CapeImport.decode(src);
                Minecraft.getInstance().execute(() -> crop(src.getFileName().toString(), frames));
            } catch (Exception e) {
                AuroraClient.LOGGER.warn("Shield import failed", e);
                fail("This file is not a readable PNG, JPEG or GIF");
            }
        }, "Paranoia shield import");
        t.setDaemon(true);
        t.start();
    }

    /** Shield from a copied link (Tenor, Klipy, direct image), same download as the capes. */
    public static void importLink(String link) {
        if (!Capes.isImportLink(link)) {
            fail("Copy an https link first (Tenor, Klipy, or a direct .gif / .png / .jpg)");
            return;
        }
        gg.aurora.ui.Toasts.push(gg.aurora.ui.Icons.INFO, "Shield", "Downloading the image…", false);
        Capes.fetchImage(link, (frames, err) -> {
            if (frames == null) fail(err);
            else crop(linkName(link), frames);
        });
    }

    private static String linkName(String link) {
        String p = link.trim().replaceAll("[?#].*$", "");
        p = p.substring(p.lastIndexOf('/') + 1);
        return p.isBlank() ? "link" : p;
    }

    private static void crop(String name, CapeImport.Frames frames) {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new gg.aurora.ui.CapeCropScreen(mc.screen, frames, ShieldImport.RATIO, "Crop your shield", r -> {
            gg.aurora.ui.Toasts.push(gg.aurora.ui.Icons.INFO, "Shield", frames.animated() ? "Building " + frames.argb().size() + " frames…" : "Building the shield…", false);
            java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                CapeImport.Frames model = ShieldImport.build(frames, r[0], r[1], r[2], r[3]);
                String slug = slug(name);
                try {
                    CapeImport.save(folder(), slug, model);
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
                return slug;
            }).whenComplete((slug, err) -> mc.execute(() -> {
                if (err != null) {
                    AuroraClient.LOGGER.warn("Shield build failed", err);
                    fail("Could not build the shield");
                    return;
                }
                String id = PREFIX + slug;
                forget(id);
                scan();
                Settings.shieldDesign = id;
                Config.save();
                gg.aurora.nametag.NametagSync.markDirty();
                gg.aurora.ui.Toasts.push(gg.aurora.ui.Icons.CHECK, "Shield imported",
                        Settings.shareImportedCape ? "Other players will see it in a moment" : "Only you can see it (sharing is off)", false);
            }));
        }));
    }

    private static void fail(String why) {
        Minecraft.getInstance().execute(() -> gg.aurora.ui.Toasts.push(gg.aurora.ui.Icons.INFO, "Shield not imported", why, false));
    }
}
