package gg.aurora.ui;

import gg.aurora.Settings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;

/**
 * Notifications Paranoia : cartes du menu (panneau noir, tuile d'icône, accent pour l'important) en haut à
 * droite. Elles glissent depuis le bord, restent 6 s avec une barre de temps à l'accent, puis repartent.
 */
public final class Toasts {
    private Toasts() {}

    private static final class Toast {
        final String icon, title, body;
        final boolean important;
        final long born = System.currentTimeMillis();
        final Spring slide = Motion.panel(0);
        final Spring y = Motion.panel(-1);

        Toast(String icon, String title, String body, boolean important) {
            this.icon = icon;
            this.title = title;
            this.body = body;
            this.important = important;
        }
    }

    private static final List<Toast> LIST = new ArrayList<>();
    private static long last = System.nanoTime();
    /** Largeur de la carte, hauteur sans / avec texte, durée d'affichage (s). */
    private static final float W = 216, H1 = 30, H2 = 40, LIFE = 6f;

    public static void push(String icon, String title, String body, boolean important) {
        Minecraft client = Minecraft.getInstance();
        if (client != null && !client.isSameThread()) { // social thread: the list is render-thread only
            client.execute(() -> push(icon, title, body, important));
            return;
        }
        if (LIST.size() >= 4) LIST.remove(0);
        LIST.add(new Toast(icon, title, body, important));
        Minecraft mc = Minecraft.getInstance();
        if (Settings.sounds && mc != null && mc.getSoundManager() != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(
                    important ? SoundEvents.NOTE_BLOCK_CHIME.value() : SoundEvents.NOTE_BLOCK_BELL.value(), 1.4f, 0.4f));
        }
    }

    public static void render(GuiGraphics g) {
        long now = System.nanoTime();
        float dt = Math.min(0.05f, (now - last) / 1e9f);
        last = now;
        long ms = System.currentTimeMillis();
        LIST.removeIf(t -> ms - t.born > (LIFE + 1) * 1000);
        float top = 8;
        int acc = Theme.accent();
        for (int i = LIST.size() - 1; i >= 0; i--) {
            Toast t = LIST.get(i);
            float age = (ms - t.born) / 1000f;
            t.slide.update(dt, age < LIFE ? 1 : 0);
            if (t.y.value < 0) t.y.set(top);
            t.y.update(dt, top);
            float a = Draw.clamp01(t.slide.value);
            boolean hasBody = t.body != null && !t.body.isBlank();
            float h = hasBody ? H2 : H1;
            float x = g.guiWidth() - W - 8 + (1 - t.slide.value) * (W + 16);
            float y = t.y.value;
            // carte : ombre, panneau du menu, liseré (accent si important)
            Draw.glow(g, x, y + 3, W, h, 10, Draw.withAlpha(0x000000, 0.55f * a));
            if (t.important) Draw.glow(g, x, y, W, h, 8, Draw.withAlpha(acc, 0.28f * a));
            Draw.rrect(g, x, y, W, h, 9, Draw.withAlpha(Theme.PANEL, 0.97f * a));
            Draw.ring(g, x, y, W, h, 9, t.important ? Draw.withAlpha(acc, 0.85f * a) : Draw.withAlpha(0xFFFFFF, 0.09f * a));
            // tuile d'icône : accent plein pour l'important, gris de ligne sinon
            float is = h - 14, ix = x + 7, iy = y + 7;
            Draw.rrect(g, ix, iy, is, is, 7, t.important ? Draw.withAlpha(acc, a) : Draw.withAlpha(Theme.ROW, a));
            Draw.icon(g, t.icon, ix + is / 2, iy + is / 2, Math.min(12, is * 0.5f),
                    Draw.withAlpha(t.important ? Theme.onAccent() : Theme.aurora(), a));
            float tx = ix + is + 8, maxW = x + W - 10 - tx;
            if (hasBody) {
                Draw.text(g, clip(t.title, maxW, 0.95f), tx, y + 9, 0.95f, Draw.withAlpha(Theme.TEXT, a));
                Draw.text(g, clip(t.body, maxW, 0.8f), tx, y + 22, 0.8f, Draw.withAlpha(Theme.TEXT_DIM, a));
            } else {
                Draw.text(g, clip(t.title, maxW, 0.95f), tx, y + h / 2 - 4, 0.95f, Draw.withAlpha(Theme.TEXT, a));
            }
            // temps restant : fine barre d'accent au bas de la carte
            float left = Draw.clamp01(1 - age / LIFE);
            float bw = (W - 18) * left;
            Draw.rrect(g, x + 9, y + h - 3, W - 18, 1.5f, 0.75f, Draw.withAlpha(0xFFFFFF, 0.06f * a));
            if (bw > 1) Draw.rrect(g, x + 9, y + h - 3, bw, 1.5f, 0.75f, Draw.withAlpha(acc, 0.9f * a));
            top += (h + 6) * a;
        }
    }

    private static String clip(String s, float max, float scale) {
        if (Draw.width(s, scale) <= max) return s;
        while (s.length() > 1 && Draw.width(s + "…", scale) > max) s = s.substring(0, s.length() - 1);
        return s + "…";
    }
}
