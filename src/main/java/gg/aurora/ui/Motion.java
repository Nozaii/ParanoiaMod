package gg.aurora.ui;

/**
 * Durées et courbes communes des animations de l'interface. Un ressort se règle par son rôle, pas au cas par cas :
 * réponse au survol en ~120 ms, interrupteur en ~150 ms, glissement d'onglet en ~180 ms, sans rebond visible.
 */
public final class Motion {
    private Motion() {}

    /** Ouverture d'une fenêtre (fondu, échelle 0.97 → 1), puis fermeture plus courte. Secondes. */
    public static final float OPEN = 0.2f, CLOSE = 0.14f;
    /** Décalage entre deux éléments d'une liste qui apparaît, et nombre d'éléments décalés au plus. */
    public static final float STAGGER = 0.02f;
    public static final int STAGGER_MAX = 8;
    /** Délai avant une infobulle. */
    public static final float TIP_DELAY = 0.4f;

    /** Survol : fond, contour, couleur. */
    public static Spring hover(float v) {
        return new Spring(v, 1000, 1f);
    }

    /** Survol qui change la taille (cartes, boutons) : un soupçon d'élan, pas de rebond. */
    public static Spring lift(float v) {
        return new Spring(v, 700, 0.85f);
    }

    /** Pastille d'interrupteur. */
    public static Spring knob(float v) {
        return new Spring(v, 700, 0.82f);
    }

    /** Indicateur qui glisse (onglets, contrôle segmenté, menu latéral). */
    public static Spring slide(float v) {
        return new Spring(v, 500, 0.92f);
    }

    /** Tiroir, boîte de dialogue, panneau qui se déplie. */
    public static Spring panel(float v) {
        return new Spring(v, 420, 0.95f);
    }

    /** Petit « pop » quand on choisit un élément. */
    public static Spring pop(float v) {
        return new Spring(v, 650, 0.65f);
    }

    /** Enfoncement d'un bouton sous le clic. */
    public static Spring press(float v) {
        return new Spring(v, 900, 0.8f);
    }

    /** Entrée d'un élément d'indice i dans une liste : 0 → 1 en ~180 ms après son décalage. */
    public static float enter(float time, int i) {
        float t = (time - Math.min(i, STAGGER_MAX) * STAGGER) / 0.18f;
        return gg.aurora.Settings.anim() ? Draw.easeOutCubic(Math.max(0, Math.min(1, t))) : 1;
    }
}
