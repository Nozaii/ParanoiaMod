package gg.aurora.ui;

import net.minecraft.client.gui.GuiGraphics;

/**
 * Fond des écrans Paranoia : noir uni (DA du studio). Garde la cadence d'ouverture / fermeture
 * (riseProgress, sunk) qui rythme l'apparition du contenu des écrans.
 */
public final class AuroraBackground {
    private static final float[] DELAYS = {0f, 0.11f, 0.22f};

    private final Spring[] rise = {new Spring(0, 70, 0.68f), new Spring(0, 70, 0.68f), new Spring(0, 70, 0.68f)};
    private final Spring sky = new Spring(0, 14, 1f);
    private final Spring veil = new Spring(0, 160, 1f);
    private float introClock;
    private boolean sinking;

    /** Lance la fermeture (le voile s'efface). */
    public void sink() {
        sinking = true;
    }

    /** true quand l'animation de fermeture est terminée. */
    public boolean sunk() {
        return sinking && rise[0].value < 0.02f && veil.value < 0.05f;
    }

    /** Avancement de la montée (0..1), sert à enchaîner l'apparition du contenu. */
    public float riseProgress() {
        return Draw.clamp01(rise[2].value);
    }

    /** Montagnes instantanément en place (retour d'un sous-écran). */
    public void skipIntro() {
        for (Spring s : rise) s.set(1);
        sky.set(1);
        veil.set(1);
        introClock = 10;
    }

    public void update(float dt) {
        introClock += dt;
        for (int i = 0; i < rise.length; i++) {
            float target = sinking ? 0 : (introClock >= DELAYS[i] ? 1 : 0);
            rise[i].update(dt, target);
        }
        sky.update(dt, sinking ? 0 : 1);
        veil.update(dt, sinking ? (rise[0].value < 0.3f ? 0 : 1) : 1);
    }

    /**
     * Fond plat de la DA Paranoia : noir uni. opacity : opacité du voile (plus faible en jeu pour laisser voir
     * le monde flouté). parallaxX / parallaxY ne servent plus (fond sans relief), gardés pour les appelants.
     */
    public void render(GuiGraphics g, float w, float h, float opacity, float parallaxX, float parallaxY) {
        float v = Draw.clamp01(veil.value) * opacity;
        g.fill(0, 0, (int) Math.ceil(w), (int) Math.ceil(h), Draw.withAlpha(Theme.BG, v));
    }
}
