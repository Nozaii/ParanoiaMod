package gg.aurora;

import gg.aurora.module.Category;
import gg.aurora.module.HudModule;
import gg.aurora.module.Modules;
import gg.aurora.ui.AuroraScreen;
import gg.aurora.ui.ParanoiaTitleScreen;
import gg.aurora.ui.HudEditScreen;
import gg.aurora.ui.SettingsScreen;
import gg.aurora.ui.WardrobeScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;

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
    private static SettingsScreen settings;
    private static WardrobeScreen wardrobe;
    private static gg.aurora.ui.ProfileScreen profile;
    private static gg.aurora.ui.ClickGuiScreen gui;
    private static HudEditScreen edit;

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
            case 20 -> gg.aurora.Settings.wings = "paranoia";
            case 40 -> {
                title.debugEnterAt(0);
                shot(mc, "t_splash");
            }
            case 44 -> shot(mc, "t_ghost_fly");
            case 42 -> title.debugEnter();
            case 47 -> shot(mc, "t_enter_mid");
            case 30, 32, 34, 36, 38 -> title.debugEnterAt(new float[]{0.15f, 0.35f, 0.55f, 0.75f, 0.88f}[(tick - 30) / 2]);
            case 31, 33, 35, 37, 39 -> shot(mc, "t_fly" + tick);
            case 110 -> title.debugMouse(0.93f, 0.035f);
            case 130 -> shot(mc, "t_menu");
            case 132 -> title.debugMouse(0.5f, 0.56f);
            case 150 -> shot(mc, "t_menu_hover");
            case 152 -> mc.setScreen(wardrobe = new WardrobeScreen(title));
            case 160 -> wardrobe.debugCategory(2);
            case 200 -> shot(mc, "t_wardrobe_wings");
            case 202 -> wardrobe.debugCategory(7);
            case 230 -> shot(mc, "t_wardrobe_pets");
            case 232 -> mc.setScreen(profile = new gg.aurora.ui.ProfileScreen(title));
            case 235 -> shot(mc, "t_profile_enter");
            case 280 -> shot(mc, "t_profile");
            case 282 -> profile.debugTab(1);
            case 310 -> shot(mc, "t_profile_scroll");
            case 312 -> {
                profile.debugTab(0);
                profile.debugKey = null;
                profile.debugEdit();
            }
            case 345 -> shot(mc, "t_profile_edit");
            case 347 -> {
                profile.debugKey = "theme";
                profile.debugEdit();
            }
            case 375 -> shot(mc, "t_profile_theme");
            case 377 -> {
                profile.debugKey = "avatar";
                profile.debugEdit();
            }
            case 405 -> shot(mc, "t_profile_frame");
            case 407 -> mc.setScreen(gui = new gg.aurora.ui.ClickGuiScreen(title));
            case 410 -> gui.debugSettings(0);
            case 440 -> shot(mc, "t_set_interface");
            case 442 -> gui.debugSettings(1);
            case 470 -> shot(mc, "t_set_rendering");
            case 472 -> gui.debugSettings(3);
            case 500 -> shot(mc, "t_set_waypoints");
            case 502 -> gui.debugSettings(11);
            case 530 -> shot(mc, "t_set_about");
            case 580 -> mc.setScreen(new gg.aurora.waypoint.WaypointsScreen(title, null));
            case 620 -> shot(mc, "t_waypoints");
            case 622 -> {
                var w = new gg.aurora.waypoint.Waypoint();
                w.name = "Base";
                w.x = 120;
                w.y = 64;
                w.z = -340;
                w.dim = "minecraft:overworld";
                w.icon = "minecraft:grass_block";
                w.color = 0xFFFFFF;
                mc.setScreen(new gg.aurora.waypoint.WaypointsScreen(title, w));
            }
            case 660 -> shot(mc, "t_waypoint_edit");
            case 662 -> mc.stop();
            default -> {}
        }
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), 1, msg -> {});
    }
}
