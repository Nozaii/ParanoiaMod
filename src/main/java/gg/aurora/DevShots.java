package gg.aurora;

import gg.aurora.ui.AuroraScreen;
import gg.aurora.ui.ParanoiaTitleScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
/**
 * Outil de développement : avec -Daurora.devshot=true, ouvre le menu, parcourt les écrans
 * et enregistre des captures dans screenshots/. Inactif en jeu normal.
 */
final class DevShots {
    private DevShots() {}

    static final boolean ENABLED = Boolean.getBoolean("aurora.devshot");
    private static int tick = -1, walkShots;
    private static ParanoiaTitleScreen title;
    private static AuroraScreen screen;

    static void tick(Minecraft mc) {
        if (!ENABLED) return;
        if (tick < 0) {
            if (mc.getOverlay() != null || !(mc.screen instanceof ParanoiaTitleScreen t)) return;
            title = t;
            tick = 0;
        }
        tick++;
        if (tick > 42 && walkShots < 2 && title.walkProgress() > (walkShots == 0 ? 0.3f : 0.6f)) {
            shot(mc, walkShots == 0 ? "t_walk1" : "t_walk2");
            walkShots++;
        }
        switch (tick) {
            case 40 -> shot(mc, "t_splash");
            case 42 -> title.debugEnter();
            case 47 -> shot(mc, "t_enter_mid");
            case 110 -> title.debugMouse(0.85f, 0.15f);
            case 130 -> shot(mc, "t_menu");
            case 132 -> title.debugMouse(0.5f, 0.56f);
            case 150 -> shot(mc, "t_menu_hover");
            case 152 -> title.debugHoverPlayer();
            case 170 -> shot(mc, "t_player_hover");
            case 172 -> title.debugClickPlayer();
            case 175 -> shot(mc, "t_player_hop");
            // Wardrobe (opened by the click) at GUI scale 2, then 4
            case 200 -> wardrobe(mc, 0, 2);
            case 225 -> shot(mc, "w_s2_capes");
            case 227 -> wardrobe(mc, 6, 2);
            case 245 -> shot(mc, "w_s2_pets");
            case 247 -> wardrobe(mc, 1, 2);
            case 265 -> shot(mc, "w_s2_nametag");
            case 267 -> wardrobe(mc, 0, 4);
            case 290 -> shot(mc, "w_s4_capes");
            case 292 -> wardrobe(mc, 2, 4);
            case 310 -> shot(mc, "w_s4_wings");
            case 312 -> wardrobe(mc, 1, 4);
            case 330 -> shot(mc, "w_s4_nametag");
            case 332 -> mc.stop();
            default -> {}
        }
    }

    private static void wardrobe(Minecraft mc, int category, int scale) {
        if (mc.options.guiScale().get() != scale) {
            mc.options.guiScale().set(scale);
            //? if <26.2 {
            mc.resizeDisplay();
            //?}
        }
        if (mc.screen instanceof gg.aurora.ui.WardrobeScreen w) w.debugCategory(category);
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), 1, msg -> {});
    }
}
