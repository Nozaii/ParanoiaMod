package gg.aurora;

import com.mojang.blaze3d.platform.NativeImage;
import gg.aurora.render.SmoothTexture;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * Dernier endroit de chaque monde / serveur, vu de l'extérieur : en ouvrant le menu pause, un plan large est rendu
 * depuis le ciel derrière le joueur (sans HUD, main ni contour de bloc). Le menu principal l'affiche en fond de la
 * carte « Jouer ».
 * Fichiers dans config/aurora/places : une image et ses infos (dimension, coordonnées) par partie, 12 au plus.
 */
public final class LastPlace {
    private LastPlace() {}

    private static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("aurora/places");
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Paranoia last place");
        t.setDaemon(true);
        return t;
    });
    private static final int KEEP = 12;
    /** Plan large : format de la carte du menu, champ vertical serré pour limiter la déformation sur les bords. */
    private static final int SHOT_W = 2048, SHOT_H = 512;
    private static final float SHOT_FOV = 42;
    /** Images rendues avant la capture : laisse au moteur le temps de voir et préparer les sections depuis le ciel. */
    private static final int WARM_FRAMES = 6;

    private static boolean pauseShot;
    /** Caméra du plan en cours : x, y, z, lacet, tangage ; null hors capture. */
    private static double[] camera;

    /** Image chargée pour le menu : texture, taille, « Overworld · 12, 64, -30 ». */
    public record Shot(Identifier tex, int w, int h, String info, long mtime) {}

    private static final Map<String, Shot> loaded = new HashMap<>();
    /** En cours de lecture, ou sans image (jusqu'au prochain refresh) : pas de nouvelle lecture. */
    private static final Set<String> loading = new HashSet<>();
    private static int texCounter;

    /** Clé de la partie en cours : « world:<dossier> » en solo, « server:<ip> » en multijoueur ; null hors jeu. */
    private static String currentKey(Minecraft mc) {
        var sp = mc.getSingleplayerServer();
        if (sp != null) {
            Path root = sp.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
            return root == null ? null : "world:" + root;
        }
        var server = mc.getCurrentServer();
        return server != null ? "server:" + server.ip : null;
    }

    /** Caméra imposée pendant la capture (CameraMixins), null sinon. */
    public static double[] camera() {
        return camera;
    }

    public static boolean capturing() {
        return camera != null;
    }

    /** Champ de vision imposé pendant la capture. */
    public static float fov(float fov) {
        return camera != null ? SHOT_FOV : fov;
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            pauseShot = false;
            return;
        }
        if (mc.screen instanceof PauseScreen) {
            // le joueur s'apprête peut-être à quitter : c'est ce plan qu'il retrouvera au menu
            if (!pauseShot) {
                pauseShot = true;
                shoot(mc);
            }
        } else if (mc.screen == null) {
            pauseShot = false;
        }
    }

    /**
     * Point de vue extérieur : en retrait derrière le joueur, au-dessus du relief, regard légèrement plongeant
     * dans sa direction. Sous terre, la caméra remonte à la surface ; dans le Nether (plafond), elle reste
     * à hauteur du joueur.
     */
    private static double[] vantage(Minecraft mc) {
        var p = mc.player;
        var level = mc.level;
        float yaw = p.getYRot();
        double r = Math.toRadians(yaw), fx = -Math.sin(r), fz = Math.cos(r);
        if (level.dimension() == Level.NETHER) {
            return new double[]{p.getX() - fx * 6, p.getEyeY() + 3, p.getZ() - fz * 6, yaw, 12};
        }
        double back = 24, cx = p.getX() - fx * back, cz = p.getZ() - fz * back;
        int ground = (int) p.getY();
        // relief entre la caméra et un peu devant le joueur : la vue passe au-dessus
        for (int i = 0; i <= 4; i++) {
            double t = i / 4.0 * (back + 24);
            int x = (int) Math.floor(cx + fx * t), z = (int) Math.floor(cz + fz * t);
            ground = Math.max(ground, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z));
        }
        return new double[]{cx, ground + 26, cz, yaw, 13};
    }

    /** Rend le plan dans une image large hors écran (comme la capture panoramique du jeu) puis l'enregistre. */
    private static void shoot(Minecraft mc) {
        String key = currentKey(mc);
        if (key == null) return;
        var pos = mc.player.blockPosition();
        var dim = mc.level.dimension();
        String where = dim == Level.OVERWORLD ? "Overworld" : dim == Level.NETHER ? "Nether" : dim == Level.END ? "The End" : "Somewhere";
        String info = where + "  ·  " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ();

        var window = mc.getWindow();
        var target = mc.getMainRenderTarget();
        var gr = mc.gameRenderer;
        int ow = window.getWidth(), oh = window.getHeight();
        try {
            camera = vantage(mc);
            gr.setRenderBlockOutline(false);
            window.setWidth(SHOT_W);
            window.setHeight(SHOT_H);
            target.resize(SHOT_W, SHOT_H);
            for (int i = 0; i < WARM_FRAMES; i++) {
                //? if <26.2 {
                gr.updateCamera(DeltaTracker.ONE);
                //?} else {
                /*gr.update(DeltaTracker.ONE);
                gr.extract(DeltaTracker.ONE, true);
                *///?}
                //? if <26.3 {
                gr.renderLevel(DeltaTracker.ONE);
                //?} else {
                /*gr.renderLevel();
                *///?}
                    if (i < WARM_FRAMES - 1) Thread.sleep(10);
            }
            Screenshot.takeScreenshot(target, img -> IO.execute(() -> save(img, key, info)));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ignored) {
            // rendu impossible (contexte graphique, mod de rendu) : le menu garde l'image précédente
        } finally {
            camera = null;
            gr.setRenderBlockOutline(true);
            window.setWidth(ow);
            window.setHeight(oh);
            target.resize(ow, oh);
        }
    }

    private static String fileName(String key) {
        return key.replaceAll("[^A-Za-z0-9._-]", "_") + "-" + Integer.toHexString(key.hashCode());
    }

    private static void save(NativeImage img, String key, String info) {
        try (img) {
            for (int y = 0; y < img.getHeight(); y++)
                for (int x = 0; x < img.getWidth(); x++) img.setPixel(x, y, img.getPixel(x, y) | 0xFF000000);
            Files.createDirectories(DIR);
            String name = fileName(key);
            Path tmp = DIR.resolve(name + ".png.tmp");
            img.writeToFile(tmp);
            Properties p = new Properties();
            p.setProperty("key", key);
            p.setProperty("info", info);
            p.setProperty("at", Long.toString(System.currentTimeMillis()));
            try (var out = Files.newOutputStream(DIR.resolve(name + ".properties"))) {
                p.store(out, null);
            }
            Files.move(tmp, DIR.resolve(name + ".png"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            prune();
        } catch (IOException | RuntimeException ignored) {
            // disque plein ou dossier verrouillé : le menu garde l'image précédente
        }
    }

    private static void prune() throws IOException {
        List<Path> pngs;
        try (Stream<Path> s = Files.list(DIR)) {
            pngs = s.filter(f -> f.getFileName().toString().endsWith(".png"))
                    .sorted(Comparator.comparingLong((Path f) -> f.toFile().lastModified()).reversed()).toList();
        }
        for (int i = KEEP; i < pngs.size(); i++) {
            Path f = pngs.get(i);
            String base = f.getFileName().toString();
            Files.deleteIfExists(f);
            Files.deleteIfExists(DIR.resolve(base.substring(0, base.length() - 4) + ".properties"));
        }
    }

    // ---- lecture (menu principal)

    /** Oublie les images remplacées depuis leur chargement (à l'ouverture du menu). */
    public static void refresh() {
        loading.clear();
        loaded.entrySet().removeIf(e -> {
            long m = DIR.resolve(fileName(e.getKey()) + ".png").toFile().lastModified();
            if (m == e.getValue().mtime()) return false;
            Minecraft.getInstance().getTextureManager().release(e.getValue().tex());
            return true;
        });
    }

    /** Image de la partie, ou null tant qu'elle n'est pas chargée (ou s'il n'y en a pas). */
    public static Shot get(String key) {
        if (key == null) return null;
        Shot s = loaded.get(key);
        if (s != null || !loading.add(key)) return s;
        Path png = DIR.resolve(fileName(key) + ".png"), props = DIR.resolve(fileName(key) + ".properties");
        IO.execute(() -> {
            NativeImage img = null;
            String info = "";
            long mtime = png.toFile().lastModified();
            try (InputStream in = Files.newInputStream(png)) {
                img = NativeImage.read(in);
                if (Files.exists(props)) {
                    Properties p = new Properties();
                    try (var pin = Files.newInputStream(props)) {
                        p.load(pin);
                    }
                    info = p.getProperty("info", "");
                }
            } catch (IOException | RuntimeException e) {
                if (img != null) img.close();
                img = null;
            }
            NativeImage done = img;
            String text = info;
            Minecraft.getInstance().execute(() -> {
                if (done == null) return; // pas encore de capture : on retentera au prochain menu (refresh)
                loading.remove(key);
                Identifier id = Identifier.fromNamespaceAndPath("aurora", "place/" + texCounter++);
                Minecraft.getInstance().getTextureManager().register(id, new SmoothTexture(() -> "Paranoia last place", done));
                loaded.put(key, new Shot(id, done.getWidth(), done.getHeight(), text, mtime));
            });
        });
        return null;
    }
}
