package gg.aurora.module;

import gg.aurora.ui.Icons;
import gg.aurora.ui.Rows;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shield Fix : le bouclier n'apparaît levé (1re et 3e personne) que lorsqu'il bloque vraiment, après
 * le délai de levée — ce que tu vois correspond à ce que calcule le serveur.
 * Shield Status : le bouclier lui-même change de couleur selon son état (levée, levé, cassé par une hache).
 * Tout est calculé côté client : pas d'attente de la confirmation du serveur.
 */
public final class ShieldModules {
    private ShieldModules() {}

    public static final Module FIX = Modules.register(new Module("shield_fix", "Shield Fix", Category.PVP, Icons.SHIELD, false))
            .withSettings(() -> List.of(
                    new Rows.Toggle("Real raise", "Shield raised only while it blocks", () -> ShieldModules.FIX.flag("real", true),
                            v -> ShieldModules.FIX.set("real", v)),
                    new Rows.Toggle("Other players too", "Shows when the opponent really blocks", () -> ShieldModules.FIX.flag("others", true),
                            v -> ShieldModules.FIX.set("others", v))));

    public static final Module STATUS = Modules.register(new Module("shield_status", "Shield Status", Category.PVP, Icons.SHIELD, false))
            .withSettings(() -> List.of(
                    new Rows.Toggle("Other players' shields", "Color on the opponent too", () -> ShieldModules.STATUS.flag("others", true),
                            v -> ShieldModules.STATUS.set("others", v)),
                    new Rows.ColorRow("Raised (blocking)", () -> (int) ShieldModules.STATUS.opt("up", 0x3DDC84), v -> ShieldModules.STATUS.set("up", v & 0xFFFFFF)),
                    new Rows.ColorRow("Raising", () -> (int) ShieldModules.STATUS.opt("raising", 0xFFC23D),
                            v -> ShieldModules.STATUS.set("raising", v & 0xFFFFFF)),
                    new Rows.ColorRow("Broken (axe)", () -> (int) ShieldModules.STATUS.opt("broken", 0xFF3B3B),
                            v -> ShieldModules.STATUS.set("broken", v & 0xFFFFFF)),
                    new Rows.Slider("Intensity", null, 0.2, 1, 0.05, () -> ShieldModules.STATUS.opt("strength", 0.75),
                            v -> ShieldModules.STATUS.set("strength", v), v -> Math.round(v * 100) + " %")));

    /** Wardrobe preview: the shield resolves its raised (blocking) model. */
    public static boolean previewBlocking;

    /** Design du bouclier en cours de rendu (texture), null = vanilla. */
    public static net.minecraft.resources.Identifier renderDesign;

    /** Design exclusif porté par ce joueur (bouclier tenu), ou null. */
    public static net.minecraft.resources.Identifier designFor(LivingEntity e, ItemStack stack) {
        if (stack == null || !stack.has(DataComponents.BLOCKS_ATTACKS) || !(e instanceof Player p)) return null;
        var item = gg.aurora.cosmetic.Cosmetics.worn(p, gg.aurora.cosmetic.Cosmetics.Type.SHIELD);
        if (item != null) return modelTexture(item);
        // shield imported by another player: downloaded from the Paranoia server, per the « imported » setting
        String code = gg.aurora.cosmetic.Cosmetics.remoteShield(p);
        return code == null ? null : gg.aurora.Media.remoteShield(p.getUUID(), code);
    }

    /** Model texture of a shield design: built-in, or imported by this player (null while it loads). */
    public static net.minecraft.resources.Identifier modelTexture(gg.aurora.cosmetic.Cosmetics.Item item) {
        if (gg.aurora.Shields.isImported(item.id())) return gg.aurora.Shields.model(item.id());
        return net.minecraft.resources.Identifier.fromNamespaceAndPath("aurora", "textures/cosmetic/shield_model_" + item.id() + ".png");
    }

    /** Teinte du bouclier en cours de rendu (ARGB), -1 = couleur normale. */
    public static int renderTint = -1;

    /** Couleur du bouclier tenu par cette entité selon son état, -1 si aucune. Transition douce entre états. */
    public static int tintFor(LivingEntity e, ItemStack stack) {
        if (!STATUS.enabled || stack == null || !stack.has(DataComponents.BLOCKS_ATTACKS)) return -1;
        Minecraft mc = Minecraft.getInstance();
        int rgb = -1;
        if (e == mc.player) {
            LocalPlayer p = mc.player;
            if (disabled(e) || p.getCooldowns().isOnCooldown(stack)) rgb = (int) STATUS.opt("broken", 0xFF3B3B);
            else if (p.isUsingItem() && p.getUseItem() == stack) rgb = p.isBlocking() ? (int) STATUS.opt("up", 0x3DDC84) : (int) STATUS.opt("raising", 0xFFC23D);
        } else if (STATUS.flag("others", true)) {
            if (disabled(e)) rgb = (int) STATUS.opt("broken", 0xFF3B3B);
            else if (e.isBlocking()) rgb = (int) STATUS.opt("up", 0x3DDC84);
            else if (e.isUsingItem()) rgb = (int) STATUS.opt("raising", 0xFFC23D);
        }
        float k = (float) STATUS.opt("strength", 0.75);
        int target = 0xFFFFFF;
        if (rgb != -1) {
            int r = Math.round(255 + (((rgb >> 16) & 255) - 255) * k), g = Math.round(255 + (((rgb >> 8) & 255) - 255) * k),
                    b = Math.round(255 + ((rgb & 255) - 255) * k);
            target = (r << 16) | (g << 8) | b;
        }
        int shown = fade(e.getId(), target);
        return shown == 0xFFFFFF ? -1 : 0xFF000000 | shown;
    }

    /** Couleur affichée par entité : rejoint la cible en ~80 ms, au rythme des images et non des ticks. */
    private static final class Fade {
        float r = 255, g = 255, b = 255;
        long at = System.nanoTime();
    }

    private static final Map<Integer, Fade> SHOWN = new HashMap<>();

    private static int fade(int id, int target) {
        Fade c = SHOWN.get(id);
        if (c == null) {
            if (target == 0xFFFFFF) return target;
            SHOWN.put(id, c = new Fade());
        }
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - c.at) / 1e9f);
        c.at = now;
        float tr = (target >> 16) & 255, tg = (target >> 8) & 255, tb = target & 255;
        float a = 1f - (float) Math.exp(-dt / 0.025f);
        c.r += (tr - c.r) * a;
        c.g += (tg - c.g) * a;
        c.b += (tb - c.b) * a;
        if (Math.abs(c.r - tr) < 1 && Math.abs(c.g - tg) < 1 && Math.abs(c.b - tb) < 1) {
            c.r = tr; c.g = tg; c.b = tb;
            if (target == 0xFFFFFF) SHOWN.remove(id);
        }
        return (Math.round(c.r) << 16) | (Math.round(c.g) << 8) | Math.round(c.b);
    }

    /** Durée réelle des cooldowns d'objets (ticks), capturée à leur création. */
    private static final Map<Identifier, int[]> COOLDOWNS = new java.util.concurrent.ConcurrentHashMap<>();
    /** Boucliers désactivés (prédits côté client ou signalés) : id d'entité → tick de fin. */
    private static final Map<Integer, Long> DISABLED = new HashMap<>();
    /** Prédictions pas encore confirmées par l'événement 30 : id → tick du coup. */
    private static final Map<Integer, Long> PREDICTED = new HashMap<>();
    private static long clock;

    /** Force le chargement (enregistrement des modules). */
    public static void init() {}

    public static void onCooldown(Identifier group, int ticks) {
        COOLDOWNS.put(group, new int[]{ticks, (int) clock});
    }

    private static boolean disabled(LivingEntity e) {
        return DISABLED.containsKey(e.getId());
    }

    /** Événement 30 : ce bouclier vient d'être cassé (confirme une prédiction, ou nous concerne). */
    public static void onShieldBroken(Entity e) {
        PREDICTED.remove(e.getId());
        DISABLED.putIfAbsent(e.getId(), clock + 100);
    }

    /** Coup porté à la hache sur un adversaire qui bloque : son bouclier passe en « cassé » tout de suite. */
    public static void onAttack(LocalPlayer p, Entity e) {
        if (!(e instanceof LivingEntity le) || !le.isBlocking()) return;
        float secs = p.getSecondsToDisableBlocking();
        if (secs <= 0) return;
        DISABLED.put(e.getId(), clock + Math.round(secs * 20));
        PREDICTED.put(e.getId(), clock);
    }

    public static void tick(Minecraft mc) {
        clock++;
        if (mc.level == null) {
            DISABLED.clear();
            PREDICTED.clear();
            SHOWN.clear();
            return;
        }
        // prédiction démentie : toujours levé une demi-seconde après le coup, sans événement de casse
        PREDICTED.entrySet().removeIf(en -> {
            if (clock - en.getValue() < 10) return false;
            Entity e = mc.level.getEntity(en.getKey());
            if (e instanceof LivingEntity le && le.isBlocking()) DISABLED.remove(en.getKey());
            return true;
        });
        DISABLED.values().removeIf(end -> end < clock);
        LocalPlayer p = mc.player;
        // notre propre bouclier : le cooldown réel prend le relais dès qu'il est connu
        if (p != null && DISABLED.containsKey(p.getId())) {
            ItemStack s = shield(p);
            if (!s.isEmpty() && p.getCooldowns().isOnCooldown(s)) DISABLED.remove(p.getId());
        }
    }

    /** Shield Fix : ce bouclier doit-il être affiché levé ? */
    public static boolean showRaised(LivingEntity e) {
        if (!FIX.enabled || !FIX.flag("real", true)) return true;
        if (!(e instanceof LocalPlayer) && !FIX.flag("others", true)) return true;
        return e.isBlocking();
    }

    private static ItemStack shield(Player p) {
        if (p.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS)) return p.getOffhandItem();
        if (p.getMainHandItem().has(DataComponents.BLOCKS_ATTACKS)) return p.getMainHandItem();
        return ItemStack.EMPTY;
    }
}
