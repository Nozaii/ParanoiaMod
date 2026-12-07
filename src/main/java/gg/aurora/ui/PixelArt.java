package gg.aurora.ui;

import net.minecraft.client.gui.GuiGraphics;

/** Petits dessins en pixel art (terre du bouton Host, couronne de l'hôte), tracés case par case. */
public final class PixelArt {
    private PixelArt() {}

    /** Terre 10×10 : b océan, g continents, w nuage, B ombre en bas à droite. */
    public static final String[] EARTH = {
            "..bbbbbb..",
            ".bggbbbwwb",
            "bgggbbbbbB",
            "bggggbbggB",
            "bbgggbgggB",
            "bbbgbbggBB",
            "bwwbbbbgBB",
            "bbbbbbbbBB",
            ".bbbgbbBB.",
            "..bbbBBB..",
    };

    /** Couronne 7×5 de l'hôte. */
    public static final String[] CROWN = {
            "y..y..y",
            "yy.y.yy",
            "yyyyyyy",
            "yyyyyyy",
            "ddddddd",
    };
    private static final String CROWN_KEYS = "yd";
    private static final int[] CROWN_COLS = {0xF6C343, 0xD99A1E};

    /**
     * Terre d'une seule couleur (celle du texte des boutons) : continents pleins, océan en transparence,
     * pour rester dans la DA des boutons vanilla.
     */
    public static void earthMono(GuiGraphics g, float x, float y, float px, int rgb, float a) {
        int land = Draw.withAlpha(rgb, a), sea = Draw.withAlpha(rgb, 0.32f * a), shade = Draw.withAlpha(rgb, 0.2f * a);
        for (int r = 0; r < EARTH.length; r++) {
            String row = EARTH[r];
            for (int c = 0; c < row.length(); c++) {
                char ch = row.charAt(c);
                int col = ch == 'g' ? land : ch == 'b' || ch == 'w' ? sea : ch == 'B' ? shade : 0;
                if (col != 0) Draw.rect(g, x + c * px, y + r * px, px, px, col);
            }
        }
    }

    public static void crown(GuiGraphics g, float x, float y, float px, float a) {
        draw(g, CROWN, x, y, px, CROWN_KEYS, CROWN_COLS, a);
    }

    private static void draw(GuiGraphics g, String[] rows, float x, float y, float px, String keys, int[] cols, float a) {
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            for (int c = 0; c < row.length(); c++) {
                int k = keys.indexOf(row.charAt(c));
                if (k >= 0) Draw.rect(g, x + c * px, y + r * px, px, px, Draw.withAlpha(cols[k], a));
            }
        }
    }
}
