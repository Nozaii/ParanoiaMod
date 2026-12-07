package gg.aurora.ui;

import gg.aurora.Capes;
import gg.aurora.cosmetic.Cosmetics;
import gg.aurora.Config;
import gg.aurora.Settings;
import gg.aurora.nametag.NameStyler;
import gg.aurora.nametag.NametagStyle;
import gg.aurora.nametag.NametagSync;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.EntityType;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Wardrobe, three columns: categories on the left, the item grid in the middle (header with count, search
 * and import, section rule, 4 square cards per row), a large 3D preview on the right with previous / next
 * around the worn item.
 */
public class WardrobeScreen extends SubScreen {
    private static final String[][] CATEGORIES = {
            {"Capes", Icons.CAPE}, {"Nametag", Icons.SPARKLES}, {"Wings", Icons.WAND},
            {"Auras", Icons.GEM}, {"Head", Icons.SUN}, {"Back", Icons.SWORD}, {"Pets", Icons.HEART}, {"Shields", Icons.SHIELD}};
    /** Colour of each category entry, taken from the accent and rarity palette. */
    private static final int[] CAT_COLORS = {0x5FA8F3, 0x5FD3F3, 0xF27BD1, 0xB07CFF, 0xF5B54A, 0xF2545B, 0x5EE6A8, 0xE8E6F2};
    /** Cosmetic type per category (null = capes / nametag) and its singular label. */
    private static final Cosmetics.Type[] TYPES = {null, null, Cosmetics.Type.WINGS, Cosmetics.Type.AURA, Cosmetics.Type.HALO,
            Cosmetics.Type.BACK, Cosmetics.Type.PET, Cosmetics.Type.SHIELD};
    private static final String[] LABELS = {"Cape", "Cape", "Wings", "Aura", "Head", "Back", "Pet", "Shield"};
    private static final String[] MODE_SHORT = {"Fixed", "Scroll", "Pulse", "Wave"};
    /** Pages below the categories (tab 1 and 2). */
    private static final String[][] EXTRA = {{"Store", Icons.BAG}, {"Rewards", Icons.GIFT}};
    /** Column header height, outer padding, gap between columns. */
    private static final float HH = 22, PAD = 6, GAP = 6;

    private int category;
    private float catTop, catX, catW, catRow = 21;
    private final float[] profileCard = new float[4], backRect = new float[4];
    private final float[][] extraRects = new float[2][4];

    // éditeur de nametag
    private final ColorPicker picker = new ColorPicker();
    private int stop;
    private final RowPanel nameRows;
    private final List<float[]> presetRects = new ArrayList<>();
    private final List<float[]> chipRects = new ArrayList<>();
    private float addX = -1, addY, delX = -1, delY;
    private final Spring stopSlide = Motion.slide(0);

    private int tab;
    private long tabShownAt = System.nanoTime();

    private final Spring yaw = new Spring(200, 90, 0.9f);
    private final Spring zoom = new Spring(1, 160, 0.9f);
    private boolean draggingPreview;
    private final Spring scroll = new Spring(0, 260, 1f);
    private float scrollTarget;
    private String query = "";
    private boolean searchFocused;
    private final Spring searchOpen = Motion.slide(0);
    private final Spring catSlide = Motion.slide(0);

    private final Map<String, Spring> cardHover = new HashMap<>();
    private final Map<String, Spring> cardPick = new HashMap<>();
    private final Map<String, Spring> rowHover = new HashMap<>();

    // zones (calculées au rendu)
    private float px, py, pw, ph;       // aperçu (zone du joueur)
    private float gx, gy, gw, gh;       // grille
    private float sbx, sby, sbw;        // recherche
    private final List<float[]> cardRects = new ArrayList<>();
    private static final String[] FILTERS = {"All", "Paranoia", "Official", "Mine"};
    private static final String[] WEAR = {"Cape", "Elytra"};
    /** Preview header: view buttons (Cape, Elytra or reset), previous, next. */
    private final float[][] viewRects = new float[2][4];
    private final float[] prevRect = new float[4], nextRect = new float[4], importRect = new float[4];
    private int filter;
    private final Spring filterSlide = Motion.slide(0);
    private final List<float[]> filterRects = new ArrayList<>();
    private final List<String> cardIds = new ArrayList<>();
    private float toastAt = -10;
    private String toast;

    public WardrobeScreen(net.minecraft.client.gui.screens.Screen parent) {
        super(parent, "Wardrobe");
        Capes.scanImported();
        nameRows = new RowPanel(() -> dt, new RowPanel.Callbacks() {
            public void pointer() {
                pointer = true;
            }

            public void sound(float pitch) {
                click(pitch);
            }

            public void changed() {
                styleChanged();
            }
        });
        nameRows.gap = 3;
        nameRows.setRows(List.of(
                new Rows.Choice("", MODE_SHORT, () -> NametagStyle.own().modeIndex(),
                        i -> Settings.nametagMode = NametagStyle.MODES[i]),
                new Rows.Slider("Speed", null, 0.1, 4.0, 0.1, () -> Settings.nametagSpeed, v -> Settings.nametagSpeed = (float) v,
                        v -> String.format(Locale.ROOT, "%.1fx", v)),
                new Rows.Toggle("Logo", null, () -> Settings.nametagLogo, v -> Settings.nametagLogo = v),
                new Rows.Toggle("On", null, () -> Settings.nametagEnabled, v -> Settings.nametagEnabled = v)));
        picker.setColor(colors()[0]);
    }

    @Override
    protected boolean ownChrome() {
        return true;
    }

    @Override
    protected float maxW() {
        return 580;
    }

    @Override
    protected float maxH() {
        return 330;
    }

    /** Type de cosmétique de la catégorie affichée (null = capes). */
    private Cosmetics.Type cosType() {
        return TYPES[category];
    }

    private String selectedId() {
        Cosmetics.Type t = cosType();
        return t == null ? Settings.cape : Cosmetics.selected(t);
    }

    private String itemName(String id) {
        Cosmetics.Type t = cosType();
        if (t == null) {
            Capes.Cape c = Capes.byId(id);
            return c == null ? null : c.name();
        }
        Cosmetics.Item i = Cosmetics.find(t, id);
        return i == null ? null : i.name();
    }

    private Capes.Rarity itemRarity(String id) {
        Cosmetics.Type t = cosType();
        if (t == null) {
            Capes.Cape c = Capes.byId(id);
            return c == null ? null : c.rarity();
        }
        Cosmetics.Item i = Cosmetics.find(t, id);
        return i == null ? null : i.rarity();
    }

    private String categoryLabel() {
        return LABELS[category];
    }

    private int[] colors() {
        return NametagStyle.parseColors(Settings.nametagColors);
    }

    private void setColors(int[] c) {
        Settings.nametagColors = NametagStyle.toCsv(c);
        styleChanged();
    }

    private void styleChanged() {
        Config.save();
        NametagSync.markDirty();
    }

    private void selectStop(int i) {
        int[] c = colors();
        stop = Math.max(0, Math.min(c.length - 1, i));
        picker.setColor(c[stop]);
    }

    /** Changement de catégorie : seule la grille se renouvelle (le reste ne bouge pas). */
    private long catShownAt = System.nanoTime() - 1_000_000_000L;

    public void debugCategory(int c) {
        category = c;
        catShownAt = System.nanoTime();
        scrollTarget = 0;
        if (tab != 0) {
            tab = 0;
            tabShownAt = System.nanoTime();
        }
    }

    /** Items of the shown category after search and filter; "" is the « None » card. */
    private List<String> visibleIds() {
        List<String> ids = new ArrayList<>();
        boolean capes = cosType() == null;
        String q = query.toLowerCase(Locale.ROOT);
        if ((q.isEmpty() || "none".contains(q)) && !(capes && filter == 3)) ids.add("");
        if (capes) {
            for (Capes.Cape c : Capes.ALL) {
                if (filter == 1 && (c.official() || c.imported()) || filter == 2 && !c.official() || filter == 3 && !c.imported()) continue;
                if (c.name().toLowerCase(Locale.ROOT).contains(q)) ids.add(c.id());
            }
        } else {
            for (Cosmetics.Item c : cosType() == Cosmetics.Type.PET ? Cosmetics.petCards() : Cosmetics.of(cosType())) {
                if (c.name().toLowerCase(Locale.ROOT).contains(q)) ids.add(c.id());
            }
        }
        return ids;
    }

    private int totalCount() {
        return category == 0 ? Capes.ALL.size() : cosType() == Cosmetics.Type.PET ? Cosmetics.petCards().size() : Cosmetics.of(cosType()).size();
    }

    @Override
    protected void renderPage(GuiGraphics g, int mx, int my, float a) {
        float top = wy + PAD, bottom = wy + wh - PAD;
        float lw = Math.max(92, Math.min(118, ww * 0.2f));
        float rw = Math.max(124, Math.min(184, ww * 0.31f));
        float lx = wx + PAD, cx0 = lx + lw + GAP, rx = wx + ww - PAD - rw, cw = rx - GAP - cx0;

        sidebar(g, lx, top, lw, bottom - top, mx, my, a);
        // flat columns split by hairlines, like the settings lists
        Draw.rect(g, cx0 - GAP / 2f, top, 0.8f, bottom - top, Draw.withAlpha(0xFFFFFF, 0.08f * a));
        if (tab == 0) Draw.rect(g, rx - GAP / 2f, top, 0.8f, bottom - top, Draw.withAlpha(0xFFFFFF, 0.08f * a));

        float t = (System.nanoTime() - tabShownAt) / 1e9f;
        float ca = a * (animated() ? Draw.easeOutCubic(t / 0.3f) : 1);
        float slide = animated() ? (1 - Draw.easeOutCubic(t / 0.35f)) * 8 : 0;
        if (tab == 0) {
            if (category == 1) {
                column(g, cx0, top + slide, cw, bottom - top, "Nametag", null, ca);
                column(g, rx, top + slide, rw, bottom - top, "Preview", null, ca);
                px = rx + 6;
                py = top + slide + HH + 4;
                pw = rw - 12;
                ph = bottom - py - 4;
                nametag(g, mx, my, ca, t, top + slide + HH + 4, bottom, cx0, cw);
            } else {
                grid(g, cx0, top + slide, cw, bottom - top, mx, my, ca, t);
                preview(g, rx, top + slide, rw, bottom - top, mx, my, ca);
            }
        } else {
            float x = cx0, w = wx + ww - PAD - cx0;
            placeholder(g, x, top + slide, w, bottom - top, EXTRA[tab - 1][1], EXTRA[tab - 1][0],
                    tab == 1 ? "Shop capes are coming soon." : "Daily streaks and goals coming soon.", ca);
        }

        if (toast != null && time() - toastAt < 1.8f) {
            float e = Draw.clamp01(Math.min((time() - toastAt) * 6, (1.8f - (time() - toastAt)) * 4));
            float w = Draw.width(toast, 0.95f) + 20;
            float x = wx + (ww - w) / 2, y = wy + wh - 26 + (1 - e) * 6;
            Draw.rect(g, x, y, w, 16, Draw.withAlpha(Theme.ROW_HOVER, 0.97f * e));
            Draw.text(g, toast, x + 10, y + 4.4f, 0.95f, Draw.withAlpha(Theme.TEXT, e));
        }
    }

    /** Column background with its header row (title, optional dim suffix) and the rule under it. */
    private void column(GuiGraphics g, float x, float y, float w, float h, String title, String suffix, float a) {
        if (title != null) {
            Draw.text(g, title, x + 8, y + 7.5f, 1f, Draw.withAlpha(Theme.TEXT, a));
            if (suffix != null) Draw.text(g, suffix, x + 8 + Draw.width(title, 1f) + 4, y + 8, 0.9f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        }
        Draw.rect(g, x, y + HH, w, 0.8f, Draw.withAlpha(0xFFFFFF, 0.08f * a));
    }

    /** Smoothed hover of a sidebar row. */
    private float rowHv(String key, boolean on) {
        Spring s = rowHover.computeIfAbsent(key, k -> Motion.hover(0));
        s.update(dt, on ? 1 : 0);
        return Draw.clamp01(s.value);
    }

    // ===================================================================== colonne gauche

    private void sidebar(GuiGraphics g, float x, float y, float w, float h, int mx, int my, float a) {
        float tx = x + 8;
        backRect[2] = 0;
        if (!embedded) {
            float bs = 14, bx = x + 5, by = y + 4;
            boolean hv = inside(mx, my, bx, by, bs, bs);
            float e = rowHv("back", hv);
            pointer |= hv;
            Draw.rect(g, bx, by, bs, bs, Draw.withAlpha(Draw.lerpColor(Theme.ROW, Theme.ROW_HOVER, e), 0.95f * a));
            Draw.icon(g, Icons.ARROW_LEFT, bx + bs / 2 - e, by + bs / 2, 8, Draw.withAlpha(Theme.TEXT, a));
            backRect[0] = bx;
            backRect[1] = by;
            backRect[2] = bs;
            backRect[3] = bs;
            tx = bx + bs + 6;
        }
        Draw.text(g, "Wardrobe", tx, y + 7.5f, 1f, Draw.withAlpha(Theme.TEXT, a));
        Draw.rect(g, x, y + HH, w, 0.8f, Draw.withAlpha(0xFFFFFF, 0.08f * a));

        // profile at the bottom, Store / Rewards above it, categories from the top
        float profH = 22, profY = y + h - 4 - profH;
        int rowsN = CATEGORIES.length + EXTRA.length;
        float listTop = y + HH + 4, listBottom = profY - 8;
        float rh = Math.max(12, Math.min(18, (listBottom - listTop - 6) / rowsN - 2));
        catRow = rh + 2;
        catTop = listTop;
        catX = x + 3;
        catW = w - 6;

        // active row: a highlight that slides between categories
        if (tab == 0) {
            catSlide.update(dt, category);
            float sy = listTop + catSlide.value * catRow;
            Draw.rect(g, catX, sy, catW, rh, Draw.withAlpha(Theme.ROW_HOVER, 0.95f * a));
            Draw.rect(g, catX, sy, 1.5f, rh, Draw.withAlpha(CAT_COLORS[category], a));
        }
        for (int i = 0; i < CATEGORIES.length; i++) {
            float ry = listTop + i * catRow;
            boolean active = tab == 0 && i == category;
            boolean hv = inside(mx, my, catX, ry, catW, rh);
            float e = rowHv("cat" + i, hv && !active);
            if (e > 0.01f) Draw.rect(g, catX, ry, catW, rh, Draw.withAlpha(Theme.ROW, 0.9f * e * a));
            pointer |= hv && !active;
            sideRow(g, CATEGORIES[i][0], CATEGORIES[i][1], CAT_COLORS[i], active, e, ry, rh, a);
        }
        float ey = listTop + CATEGORIES.length * catRow + 6;
        Draw.rect(g, x, ey - 4, w, 0.8f, Draw.withAlpha(0xFFFFFF, 0.08f * a));
        for (int i = 0; i < EXTRA.length; i++) {
            float ry = ey + i * catRow;
            boolean active = tab == i + 1;
            boolean hv = inside(mx, my, catX, ry, catW, rh);
            float e = rowHv("extra" + i, hv && !active);
            if (active) Draw.rect(g, catX, ry, catW, rh, Draw.withAlpha(Theme.ROW_HOVER, 0.95f * a));
            else if (e > 0.01f) Draw.rect(g, catX, ry, catW, rh, Draw.withAlpha(Theme.ROW, 0.9f * e * a));
            pointer |= hv && !active;
            sideRow(g, EXTRA[i][0], EXTRA[i][1], 0xD7DCE5, active, e, ry, rh, a);
            extraRects[i][0] = catX;
            extraRects[i][1] = ry;
            extraRects[i][2] = catW;
            extraRects[i][3] = rh;
        }

        // profil
        boolean ph = inside(mx, my, x + 3, profY, w - 6, profH);
        float pe = rowHv("profile", ph);
        pointer |= ph;
        Draw.rect(g, x, profY - 4, w, 0.8f, Draw.withAlpha(0xFFFFFF, 0.08f * a));
        if (pe > 0.01f) Draw.rect(g, x + 3, profY, w - 6, profH, Draw.withAlpha(Theme.ROW, 0.9f * pe * a));
        if (minecraft.player != null) PlayerFaceRenderer.draw(g, minecraft.player.getSkin(), (int) (x + 8), (int) (profY + 5), 12);
        else Draw.icon(g, Icons.PERSON, x + 14, profY + profH / 2, 10, Draw.withAlpha(Theme.accent(), a));
        String name = minecraft.getUser().getName();
        float nmax = w - 6 - 27 - 4;
        float ns = Math.min(0.85f, nmax / Math.max(1, Draw.width(name, 1f)));
        Draw.text(g, name, x + 25, profY + 4, ns, Draw.withAlpha(Theme.TEXT, a));
        Draw.text(g, "Profile", x + 25, profY + 13, 0.68f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        profileCard[0] = x + 3;
        profileCard[1] = profY;
        profileCard[2] = w - 6;
        profileCard[3] = profH;
    }

    /** Sidebar entry: label in its colour, icon right after it (like the reference), nudged right on hover. */
    private void sideRow(GuiGraphics g, String label, String icon, int color, boolean active, float hover, float y, float h, float a) {
        float s = h >= 15 ? 0.9f : 0.8f;
        float tx = catX + 8 + 1.5f * hover;
        int c = active ? color : Draw.lerpColor(Draw.lerpColor(color, Theme.TEXT_DIM, 0.35f), color, hover);
        Draw.text(g, label, tx, y + h / 2 - 4 * s, s, Draw.withAlpha(c, a));
        Draw.icon(g, icon, tx + Draw.width(label, s) + 7, y + h / 2, 7, Draw.withAlpha(c, a));
    }

    private void placeholder(GuiGraphics g, float x, float y, float w, float h, String icon, String title, String text, float a) {
        float cxm = x + w / 2, cym = y + h / 2 + 8;
        Draw.rect(g, cxm - 22, cym - 46, 44, 44, Draw.withAlpha(Theme.ROW, 0.95f * a));
        Draw.icon(g, icon, cxm, cym - 24, 20, Draw.withAlpha(0xFFFFFF, a));
        Draw.centered(g, title, cxm, cym + 6, 1.2f, Draw.withAlpha(Theme.TEXT, a));
        Draw.centered(g, text, cxm, cym + 22, 0.9f, Draw.withAlpha(Theme.TEXT_DIM, a));
    }

    // ===================================================================== grille

    private void grid(GuiGraphics g, float x, float y, float w, float h, int mx, int my, float a, float t) {
        boolean capes = cosType() == null;
        List<String> ids = visibleIds();
        int shown = ids.size() - (ids.contains("") ? 1 : 0);
        String title = CATEGORIES[category][0], count = "[" + shown + "/" + totalCount() + "]";
        Draw.rect(g, x, y + HH, w, 0.8f, Draw.withAlpha(0xFFFFFF, 0.08f * a));

        // header, from the right: Import (capes), search; title and count take what is left
        float right = x + w - 5, hy = y + 4, bh = 14;
        importRect[2] = 0;
        if (capes) {
            float iw = Draw.width("Import", 0.8f) + 22;
            float ix = right - iw;
            boolean ih = inside(mx, my, ix, hy, iw, bh);
            float e = rowHv("import", ih);
            pointer |= ih;
            // DA: the page's main action is the white pill, the only rounded shape here
            Draw.rrect(g, ix, hy, iw, bh, bh / 2, Draw.withAlpha(Draw.lerpColor(0xFFFFFF, 0xDADADA, e), a));
            Draw.text(g, "Import", ix + 7, hy + 3.8f, 0.8f, Draw.withAlpha(0x000000, a));
            Draw.icon(g, Icons.DOWNLOAD, ix + iw - 9, hy + bh / 2, 7, Draw.withAlpha(0x000000, a));
            importRect[0] = ix;
            importRect[1] = hy;
            importRect[2] = iw;
            importRect[3] = bh;
            right = ix - 4;
        }
        float titleW = Draw.width(title, 1f) + 4 + Draw.width(count, 0.9f);
        float open = searchOpen.update(dt, searchFocused || !query.isEmpty() ? 1 : 0);
        float maxSearch = Math.max(50, Math.min(96, right - (x + 8 + titleW + 8)));
        sbw = bh + (maxSearch - bh) * Draw.clamp01(open);
        sbx = right - sbw;
        sby = hy;
        boolean sh = inside(mx, my, sbx, sby, sbw, bh);
        float se = rowHv("search", sh);
        pointer |= sh;
        Draw.rect(g, sbx, sby, sbw, bh, Draw.withAlpha(Draw.lerpColor(Theme.ROW, Theme.ROW_HOVER, se), 0.95f * a));
        if (searchFocused) Draw.rect(g, sbx, sby + bh - 0.8f, sbw, 0.8f, Draw.withAlpha(Theme.aurora(), a));
        Draw.icon(g, Icons.SEARCH, sbx + bh / 2, sby + bh / 2, 7, Draw.withAlpha(searchFocused ? Theme.TEXT : Theme.TEXT_DIM, a));
        if (sbw > bh + 12) {
            g.enableScissor((int) sbx, (int) sby, (int) (sbx + sbw - 3), (int) (sby + bh));
            boolean caret = searchFocused && (System.currentTimeMillis() / 530) % 2 == 0;
            float qa = Draw.clamp01((sbw - bh - 12) / 20f) * a;
            if (query.isEmpty()) Draw.text(g, "Search", sbx + bh + 1, sby + 3.8f, 0.8f, Draw.withAlpha(Theme.TEXT_MUTED, qa));
            else Draw.text(g, query, sbx + bh + 1, sby + 3.8f, 0.8f, Draw.withAlpha(Theme.TEXT, qa));
            if (caret) Draw.rrect(g, sbx + bh + 1.5f + (query.isEmpty() ? 0 : Draw.width(query, 0.8f)), sby + 3, 0.8f, 8, 0.4f, Draw.withAlpha(0xFFFFFF, a));
            g.disableScissor();
        }
        Draw.text(g, title, x + 8, y + 7.5f, 1f, Draw.withAlpha(Theme.TEXT, a));
        if (x + 8 + titleW < sbx - 4)
            Draw.text(g, count, x + 8 + Draw.width(title, 1f) + 4, y + 8, 0.9f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        if (capes && importRect[2] > 0 && inside(mx, my, importRect[0], importRect[1], importRect[2], importRect[3])) {
            String tip = "Click: file  ·  Ctrl+V: copied link (Tenor, Klipy, .gif, .png, .jpg)";
            float tw = Draw.width(tip, 0.72f) + 10, tx = Math.min(importRect[0] + importRect[2] - tw, wx + ww - tw - 6);
            Draw.rect(g, tx, importRect[1] + bh + 3, tw, 12, Draw.withAlpha(0x0A0A0A, 0.96f * a));
            Draw.text(g, tip, tx + 5, importRect[1] + bh + 6, 0.72f, Draw.withAlpha(Theme.TEXT, a));
        }

        // section rule: « Library », or the cape filters sitting on the rule
        float sy = y + HH + 5, ry = sy + 7;
        filterRects.clear();
        if (capes) {
            float fw = 0;
            for (String f : FILTERS) fw = Math.max(fw, Draw.width(f, 0.72f) + 10);
            fw = Math.min(fw, (w - 16) / FILTERS.length);
            float total = fw * FILTERS.length, fx = x + (w - total) / 2;
            rule(g, x + 8, fx - 5, ry, a);
            rule(g, fx + total + 5, x + w - 8, ry, a);
            filterSlide.update(dt, filter);
            Draw.rect(g, fx + filterSlide.value * fw + 4, sy + 13, fw - 8, 1, Draw.withAlpha(Theme.TEXT, a));
            for (int i = 0; i < FILTERS.length; i++) {
                float bx = fx + i * fw;
                boolean hv = inside(mx, my, bx, sy, fw, 14);
                if (hv && i != filter) pointer = true;
                Draw.centered(g, FILTERS[i], bx + fw / 2, sy + 3.9f, 0.72f,
                        Draw.withAlpha(i == filter ? Theme.TEXT : hv ? Theme.TEXT : Theme.TEXT_MUTED, a));
                filterRects.add(new float[]{bx, sy, fw, 14});
            }
        } else {
            String lib = "Library";
            float lw = Draw.width(lib, 0.8f);
            rule(g, x + 8, x + w / 2 - lw / 2 - 6, ry, a);
            rule(g, x + w / 2 + lw / 2 + 6, x + w - 8, ry, a);
            Draw.centered(g, lib, x + w / 2, ry - 3.5f, 0.8f, Draw.withAlpha(Theme.TEXT_DIM, a));
        }

        // cards: 4 per row, square art, name under the card
        gx = x + 7;
        gy = sy + 20;
        gw = w - 14;
        gh = y + h - 5 - gy;
        int cols = 4;
        float cg = 5, cw = (gw - (cols - 1) * cg) / cols, art = cw, step = art + 15;
        int rows = (ids.size() + cols - 1) / cols;
        float content = rows * step - 3;
        float maxScroll = Math.max(0, content - gh);
        scrollTarget = Math.max(0, Math.min(maxScroll, scrollTarget));
        scroll.update(dt, scrollTarget);

        cardRects.clear();
        cardIds.clear();
        g.enableScissor((int) gx - 3, (int) gy - 2, (int) Math.ceil(gx + gw + 3), (int) Math.ceil(gy + gh + 2));
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            float cx = gx + (i % cols) * (cw + cg), cyy = gy + (i / cols) * step - scroll.value;
            cardRects.add(new float[]{cx, cyy, cw, step - 3});
            cardIds.add(id);
            if (cyy + step < gy - 4 || cyy > gy + gh + 4) continue;
            float tc = Math.min(t, (System.nanoTime() - catShownAt) / 1e9f);
            float e = animated() ? Draw.easeOutCubic((tc - Math.min(i, 12) * 0.015f) / 0.18f) : 1;
            card(g, id, cx, cyy + (1 - e) * 4, cw, art, mx, my, a * e);
        }
        g.disableScissor();
        if (maxScroll > 0) {
            float tx = x + w - 4;
            float barH = Math.max(14, gh * gh / content);
            Draw.rect(g, tx, gy + (gh - barH) * (scroll.value / maxScroll), 1.5f, barH, Draw.withAlpha(0xFFFFFF, 0.3f * a));
        }
    }

    /** 1px square outline. */
    private static void frame(GuiGraphics g, float x, float y, float w, float h, int argb) {
        Draw.rect(g, x, y, w, 1, argb);
        Draw.rect(g, x, y + h - 1, w, 1, argb);
        Draw.rect(g, x, y + 1, 1, h - 2, argb);
        Draw.rect(g, x + w - 1, y + 1, 1, h - 2, argb);
    }

    /** Thin horizontal rule from x0 to x1. */
    private static void rule(GuiGraphics g, float x0, float x1, float y, float a) {
        if (x1 - x0 > 4) Draw.rect(g, x0, y, x1 - x0, 0.8f, Draw.withAlpha(0xFFFFFF, 0.1f * a));
    }

    private void card(GuiGraphics g, String id, float x, float y, float w, float h, int mx, int my, float a) {
        Cosmetics.Type type = cosType();
        if (type != null) {
            cosmeticCard(g, type, id, x, y, w, h, mx, my, a);
            return;
        }
        Capes.Cape cape = Capes.byId(id);
        boolean selected = id.equals(Settings.cape);
        float hvv = cardStart(g, id, selected, cape == null ? null : cape.rarity(), x, y, w, h, mx, my, a);
        if (cape != null) {
            float ah = h * 0.66f, aw = ah * 10 / 16;
            float cy = y + h / 2 - 1 - 1.5f * hvv;
            if (cape.ready()) {
                int k = cape.texW() / 64;
                Draw.glow(g, x + w / 2 - aw / 2, cy - ah / 2, aw, ah, 8, Draw.withAlpha(cape.rarity().color, (0.12f + 0.2f * hvv) * a));
                Draw.image(g, cape.texture(), x + w / 2 - aw / 2, cy - ah / 2, aw, ah, cape.texW(), cape.texH(),
                        k, k, 10 * k, 16 * k, Draw.withAlpha(0xFFFFFF, a));
            } else {
                // chargement depuis Mojang : petite roue qui tourne
                float ang = (System.currentTimeMillis() % 1000) / 1000f * 6.283f;
                for (int d = 0; d < 8; d++) {
                    float aa = ang + d * 0.785f;
                    Draw.rrect(g, x + w / 2 + (float) Math.cos(aa) * 7 - 1.2f, cy + (float) Math.sin(aa) * 7 - 1.2f, 2.4f, 2.4f, 1.2f,
                            Draw.withAlpha(0xFFFFFF, a * (0.15f + 0.85f * d / 8f)));
                }
            }
        }
        cardEnd(g, cape == null ? "None" : cape.name(), selected, x, y, w, h, a);
    }

    /**
     * Card frame shared by capes and cosmetics: hover lift, pick pop, tile lit on hover, rarity bar along the
     * bottom, « None » mark when empty. Pushes a pose that {@link #cardEnd} pops. Returns the hover amount (0..1).
     */
    private float cardStart(GuiGraphics g, String key, boolean selected, Capes.Rarity rarity, float x, float y, float w, float h, int mx, int my, float a) {
        boolean hv = inside(mx, my, x, y, w, h + 12) && my >= gy && my < gy + gh;
        pointer |= hv && !selected;
        Spring hs = cardHover.computeIfAbsent(key, k -> Motion.lift(0));
        hs.update(dt, hv ? 1 : 0);
        Spring pick = cardPick.computeIfAbsent(key, k -> Motion.pop(0));
        pick.update(dt, 0);
        float hvv = Draw.clamp01(hs.value);
        int rc = rarity == null ? 0xFFFFFF : rarity.color;
        float s = 1 + 0.03f * hs.value + 0.06f * pick.value;
        g.pose().pushMatrix();
        g.pose().translate(x + w / 2, y + h / 2 - 1.5f * hvv);
        g.pose().scale(s, s);
        g.pose().translate(-(x + w / 2), -(y + h / 2));
        Draw.rect(g, x, y, w, h, Draw.withAlpha(Draw.lerpColor(Theme.ROW, Theme.ROW_HOVER, Math.max(hvv, selected ? 1 : 0)), 0.95f * a));
        // rarity bar along the bottom edge
        Draw.rect(g, x, y + h - 1.5f, w, 1.5f, Draw.withAlpha(rc, (rarity == null ? 0.15f : 0.55f + 0.45f * hvv) * a));
        if (rarity == null) {
            float r = Math.min(w, h) * 0.18f, ccx = x + w / 2, ccy = y + h / 2 - 1;
            Draw.ring(g, ccx - r, ccy - r, 2 * r, 2 * r, r, Draw.withAlpha(Theme.TEXT_MUTED, a));
            g.pose().pushMatrix();
            g.pose().translate(ccx, ccy);
            g.pose().rotate((float) Math.toRadians(-45));
            Draw.rect(g, -r, -0.5f, 2 * r, 1, Draw.withAlpha(Theme.TEXT_MUTED, a));
            g.pose().popMatrix();
        }
        return hvv;
    }

    /** Frame when worn, name under the card, then pops the pose of {@link #cardStart}. */
    private void cardEnd(GuiGraphics g, String name, boolean selected, float x, float y, float w, float h, float a) {
        if (selected) frame(g, x - 1.5f, y - 1.5f, w + 3, h + 3, Draw.withAlpha(0xFFFFFF, 0.85f * a));
        if (name != null) {
            float ns = 0.78f;
            String n = name;
            if (Draw.width(n, ns) > w) {
                while (n.length() > 1 && Draw.width(n + "…", ns) > w) n = n.substring(0, n.length() - 1);
                n += "…";
            }
            Draw.text(g, n, x, y + h + 3.5f, ns, Draw.withAlpha(selected ? Theme.TEXT : Theme.TEXT_DIM, a));
        }
        g.pose().popMatrix();
    }

    /** Carte d'un cosmétique (ailes, aura, halo...) : aperçu de sa texture, rareté, nom. */
    private void cosmeticCard(GuiGraphics g, Cosmetics.Type type, String id, float x, float y, float w, float h, int mx, int my, float a) {
        Cosmetics.Item item = Cosmetics.find(type, id);
        boolean selected = id.equals(Cosmetics.selected(type));
        float hvv = cardStart(g, type + ":" + id, selected, item == null ? null : item.rarity(), x, y, w, h, mx, my, a);
        if (item != null) {
            float art = w * 0.62f, cx = x + w / 2, cy = y + h / 2 - 1 - 1.5f * hvv;
            if (type == Cosmetics.Type.WINGS) {
                // les deux ailes, la gauche en miroir
                Draw.image(g, item.texture(), cx, cy - art / 2, art * 0.8f, art, 256, 256, 0, 0, 256, 256, Draw.withAlpha(0xFFFFFF, a));
                Draw.image(g, item.texture(), cx - art * 0.8f, cy - art / 2, art * 0.8f, art, 256, 256, 256, 0, -256, 256, Draw.withAlpha(0xFFFFFF, a));
            } else {
                Draw.glow(g, cx - art / 3, cy - art / 3, art / 1.5f, art / 1.5f, 8, Draw.withAlpha(item.color(), 0.25f * a));
                g.pose().pushMatrix();
                g.pose().translate(cx, cy);
                if (type != Cosmetics.Type.PET && type != Cosmetics.Type.SHIELD && type != Cosmetics.Type.BACK
                        && !Cosmetics.isHat(id)) g.pose().rotate((float) (time() * 0.8));
                Draw.image(g, item.texture(), -art / 2, -art / 2, art, art, 256, 256, 0, 0, 256, 256, Draw.withAlpha(0xFFFFFF, a));
                g.pose().popMatrix();
            }
            if (type == Cosmetics.Type.PET && Cosmetics.family(id).size() > 1) {
                // variants: arrows on the card edges, one dot per variant
                var fam = Cosmetics.family(id);
                float ay = y + h / 2 - 6;
                for (int sd = 0; sd < 2; sd++) {
                    float ax = sd == 0 ? x + 1.5f : x + w - 10.5f;
                    boolean hv = inside(mx, my, ax, ay, 9, 12) && my >= gy && my < gy + gh;
                    pointer |= hv;
                    Draw.rect(g, ax, ay, 9, 12, Draw.withAlpha(hv ? Theme.ROW_HOVER : 0x000000, (hv ? 0.95f : 0.4f) * a));
                    Draw.centered(g, sd == 0 ? "‹" : "›", ax + 4.5f, ay + 2.5f, 0.9f, Draw.withAlpha(Theme.TEXT, a));
                }
                float dw = fam.size() * 5 - 2, dx = x + w / 2 - dw / 2;
                for (int i = 0; i < fam.size(); i++) {
                    boolean cur = fam.get(i).equals(id);
                    Draw.rect(g, dx + i * 5, y + h - 6, 3, 1.5f, Draw.withAlpha(cur ? Theme.accent() : 0xFFFFFF, (cur ? 1f : 0.3f) * a));
                }
            }
        }
        cardEnd(g, item == null ? "None" : item.name(), selected, x, y, w, h, a);
    }

    // ===================================================================== aperçu

    private void preview(GuiGraphics g, float x, float y, float w, float h, int mx, int my, float a) {
        Draw.rect(g, x, y + HH, w, 0.8f, Draw.withAlpha(0xFFFFFF, 0.08f * a));
        float bs = 14, hy = y + 4;

        // view buttons: Cape / Elytra on the capes page, otherwise a single « reset view »
        boolean capes = category == 0;
        int views = capes ? 2 : 1;
        for (int i = 0; i < 2; i++) viewRects[i][2] = 0;
        for (int i = 0; i < views; i++) {
            float bx = x + 5 + i * (bs + 3);
            boolean on = capes && (i == 1) == Settings.elytraCape;
            boolean hv = inside(mx, my, bx, hy, bs, bs);
            float e = rowHv("view" + i, hv && !on);
            pointer |= hv && !on;
            int fill = on ? Theme.accent() : Draw.lerpColor(Theme.ROW, Theme.ROW_HOVER, e);
            Draw.rect(g, bx, hy, bs, bs, Draw.withAlpha(fill, 0.95f * a));
            String icon = capes ? (i == 0 ? Icons.CAPE : Icons.WAND) : Icons.UNDO;
            Draw.icon(g, icon, bx + bs / 2, hy + bs / 2, 8, Draw.withAlpha(on ? Theme.onAccent() : hv ? Theme.TEXT : Theme.TEXT_DIM, a));
            viewRects[i][0] = bx;
            viewRects[i][1] = hy;
            viewRects[i][2] = bs;
            viewRects[i][3] = bs;
            if (hv) {
                String tip = capes ? WEAR[i] : "Reset view";
                float tw = Draw.width(tip, 0.72f) + 10;
                Draw.rect(g, bx, hy + bs + 3, tw, 12, Draw.withAlpha(0x0A0A0A, 0.96f * a));
                Draw.text(g, tip, bx + 5, hy + bs + 6, 0.72f, Draw.withAlpha(Theme.TEXT, a));
            }
        }

        // ‹ name › : previous / next item of the grid, centred in what is left of the header
        float left = x + 5 + views * (bs + 3) + 2, right = x + w - 5;
        float aw = 14, cxm = (left + right) / 2;
        String selName = itemName(selectedId());
        String shown = selName == null ? "None" : selName;
        if ("mini_skin".equals(selectedId()) && cosType() == Cosmetics.Type.PET) {
            shown += " · " + (Settings.petSkin.isBlank() ? minecraft.getUser().getName() : Settings.petSkin);
        }
        float nameMax = right - left - 2 * aw - 12;
        if (Draw.width(shown, 0.9f) > nameMax) {
            while (shown.length() > 1 && Draw.width(shown + "…", 0.9f) > nameMax) shown = shown.substring(0, shown.length() - 1);
            shown += "…";
        }
        float nwid = Math.max(Draw.width(shown, 0.9f), Math.min(nameMax, 40));
        float ax0 = cxm - nwid / 2 - 6 - aw, ax1 = cxm + nwid / 2 + 6;
        arrow(g, prevRect, ax0, hy, aw, true, mx, my, a);
        arrow(g, nextRect, ax1, hy, aw, false, mx, my, a);
        Draw.centered(g, shown, cxm, hy + 3.5f, 0.9f, Draw.withAlpha(Theme.TEXT, a));

        // player
        px = x;
        py = y + HH + 2;
        pw = w;
        ph = y + h - 18 - py;
        if (!draggingPreview && animated()) yaw.target += dt * 12; // rotation lente au repos
        yaw.update(dt);
        zoom.update(dt);
        boolean overPreview = inside(mx, my, px, py, pw, ph);
        pointer |= overPreview;
        float baseY = py + ph - 10;
        Draw.glow(g, px + pw * 0.15f, py + ph * 0.35f, pw * 0.7f, ph * 0.5f, 24, Draw.withAlpha(Theme.accent(), 0.08f * a));
        Draw.rect(g, px + 10, baseY + 1, pw - 20, 0.8f, Draw.withAlpha(0xFFFFFF, 0.10f * a));
        float scale = Math.min(pw * 0.48f, (baseY - py - 30) / 2.25f) * zoom.value;
        // the model is drawn centred in its box: centre the box at mid-height so the feet stand on the base
        float mid = baseY - 0.9f * scale, halfH = mid - py;
        g.enableScissor((int) px, (int) py, (int) (px + pw), (int) (py + ph));
        LocalPlayer player = minecraft.player;
        if (player != null) {
            renderPlayer(g, player, (int) px, (int) py, (int) (px + pw), (int) (mid + halfH), scale, yaw.value);
        } else {
            // hors partie : le personnage du compte avec la cape et les cosmétiques choisis
            renderAvatar(g, (int) px, (int) py, (int) (px + pw), (int) (mid + halfH), scale, yaw.value);
        }
        g.disableScissor();

        // footer: rarity and kind, rotate hint
        float fy = y + h - 13;
        Capes.Rarity r = itemRarity(selectedId());
        float fx = x + 8;
        if (r != null) {
            Draw.text(g, r.label, fx, fy + 0.8f, 0.72f, Draw.withAlpha(r.color, a));
            fx += Draw.width(r.label, 0.72f) + 6;
        }
        Draw.text(g, categoryLabel(), fx, fy + 0.8f, 0.72f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        String hint = "Drag to rotate";
        float hw = Draw.width(hint, 0.72f);
        if (fx + Draw.width(categoryLabel(), 0.72f) + 8 < x + w - 8 - hw)
            Draw.text(g, hint, x + w - 8 - hw, fy + 0.8f, 0.72f, Draw.withAlpha(Theme.TEXT_MUTED, 0.8f * a));
    }

    private void arrow(GuiGraphics g, float[] rect, float x, float y, float s, boolean left, int mx, int my, float a) {
        boolean hv = inside(mx, my, x, y, s, s);
        float e = rowHv(left ? "prev" : "next", hv);
        pointer |= hv;
        Draw.rect(g, x, y, s, s, Draw.withAlpha(Draw.lerpColor(Theme.ROW, Theme.ROW_HOVER, e), 0.95f * a));
        Draw.centered(g, left ? "‹" : "›", x + s / 2 + (left ? -e : e), y + 3, 1f, Draw.withAlpha(hv ? Theme.TEXT : Theme.TEXT_DIM, a));
        rect[0] = x;
        rect[1] = y;
        rect[2] = s;
        rect[3] = s;
    }

    /** Wears an item of the shown category ("" = none), with sound, pop and toast. */
    private void equip(String id) {
        if (id.equals(selectedId())) return;
        Cosmetics.Type type = cosType();
        if (type == null) Settings.cape = id;
        else Cosmetics.select(type, id);
        NametagSync.markDirty();
        Config.save();
        click(1.2f);
        cardPick.computeIfAbsent(type == null ? id : type + ":" + id, k -> Motion.pop(0)).velocity += 9;
        String n = itemName(id);
        toast = n == null ? categoryLabel() + " removed" : categoryLabel() + " equipped: " + n;
        toastAt = time();
    }

    /** Previous / next item of the grid, wrapping around. */
    private void step(int dir) {
        List<String> ids = cardIds.isEmpty() ? visibleIds() : cardIds;
        if (ids.isEmpty()) return;
        String cur = selectedId();
        int i = ids.indexOf(cur == null ? "" : cur);
        if (i < 0 && cosType() == Cosmetics.Type.PET) {
            // pet variant worn: find its card
            for (int k = 0; k < ids.size(); k++) if (!ids.get(k).isEmpty() && Cosmetics.family(ids.get(k)).contains(cur)) i = k;
        }
        int n = Math.floorMod((i < 0 ? 0 : i) + dir, ids.size());
        equip(ids.get(n));
    }

    private void nametag(GuiGraphics g, int mx, int my, float a, float t, float top, float bottom, float rx, float rw) {
        NametagStyle style = NametagStyle.own();
        int[] cols = colors();
        if (stop >= cols.length) selectStop(cols.length - 1);
        if (picker.dragging()) {
            int c = picker.color();
            if (c != cols[stop]) {
                cols[stop] = c;
                Settings.nametagColors = NametagStyle.toCsv(cols);
            }
        }

        // ---- droite : aperçu + sélecteur de couleur
        String name = minecraft.getUser().getName();
        var comp = net.minecraft.network.chat.Component.empty();
        if (Settings.nametagLogo) comp.append(NameStyler.logo());
        comp.append(Settings.nametagEnabled
                ? NameStyler.gradient(name, style, net.minecraft.network.chat.Style.EMPTY, NameStyler.time())
                : net.minecraft.network.chat.Component.literal(name));
        float sc = Math.min(2f, (pw - 24) / Math.max(1, Draw.width(comp, 1f)));
        float nw = Draw.width(comp, sc), nh = 9 * sc;
        float ncx = px + pw / 2, ncy = py + 14;
        Draw.glow(g, ncx - nw / 2, ncy - nh / 2, nw, nh, 14, Draw.withAlpha(style.colorAt(0.5f, NameStyler.time()), 0.18f * a));
        Draw.rect(g, ncx - nw / 2 - 5, ncy - nh / 2 - 3, nw + 10, nh + 4, Draw.withAlpha(0x000000, 0.35f * a));
        Draw.text(g, comp, ncx - nw / 2, ncy - nh / 2, sc, Draw.withAlpha(0xFFFFFF, a));

        float pkY = py + 32, pkH = ph - 32 - 24;
        picker.render(g, px + 10, pkY, pw - 20, pkH, a);
        float ib = py + ph - 16;
        Draw.rect(g, px + 10, ib, 14, 14, Draw.withAlpha(cols[stop], a));
        Draw.text(g, "Color " + (stop + 1) + "  " + picker.hex(), px + 30, ib + 3.5f, 0.85f, Draw.withAlpha(Theme.TEXT, a));
        if (inside(mx, my, px + 8, pkY - 2, pw - 16, pkH + 4)) pointer = true;

        // ---- centre : préréglages, couleurs, réglages
        Draw.text(g, "Presets", rx + 8, top + 2, 0.8f, Draw.withAlpha(Theme.TEXT_DIM, a));
        presetRects.clear();
        float pwid = (rw - 15) / 2, phei = 15;
        for (int i = 0; i < NametagStyle.PRESETS.length; i++) {
            NametagStyle.Preset pr = NametagStyle.PRESETS[i];
            float x = rx + 5 + (i % 2) * (pwid + 5), y = top + 12 + (i / 2) * (phei + 3);
            boolean hv = inside(mx, my, x, y, pwid, phei);
            boolean cur = pr.colors().equalsIgnoreCase(Settings.nametagColors);
            if (hv) pointer = true;
            int[] pc = NametagStyle.parseColors(pr.colors());
            NametagStyle ps = new NametagStyle(pc, "static", 1, false);
            Draw.rect(g, x, y, pwid, phei, Draw.withAlpha(cur || hv ? Theme.ROW_HOVER : Theme.ROW, 0.95f * a));
            // barre de dégradé
            int seg = 14;
            float bx = x + 4, bw = 22, by = y + 4.5f;
            for (int k = 0; k < seg; k++) {
                g.fill(Math.round(bx + bw * k / seg), Math.round(by), Math.round(bx + bw * (k + 1) / seg), Math.round(by + 6),
                        Draw.withAlpha(ps.sample(k / (float) (seg - 1)), a));
            }
            Draw.text(g, pr.name(), x + 30, y + 4.2f, 0.72f, Draw.withAlpha(cur ? Theme.TEXT : Theme.TEXT_DIM, a));
            if (cur) frame(g, x, y, pwid, phei, Draw.withAlpha(0xFFFFFF, 0.85f * a));
            presetRects.add(new float[]{x, y, pwid, phei});
        }

        float cy = top + 12 + 4 * (phei + 3) + 6;
        Draw.text(g, "Colors", rx + 8, cy, 0.8f, Draw.withAlpha(Theme.TEXT_DIM, a));
        cy += 10;
        chipRects.clear();
        float cs = 18;
        stopSlide.update(dt, stop);
        for (int i = 0; i < cols.length; i++) {
            float x = rx + 8 + i * (cs + 6);
            boolean hv = inside(mx, my, x, cy, cs, cs);
            if (hv) pointer = true;
            Draw.rect(g, x, cy, cs, cs, Draw.withAlpha(cols[i], a));
            chipRects.add(new float[]{x, cy, cs, cs});
        }
        float selX = rx + 8 + stopSlide.value * (cs + 6);
        frame(g, selX - 2.5f, cy - 2.5f, cs + 5, cs + 5, Draw.withAlpha(0xFFFFFF, 0.95f * a));
        float bx = rx + 8 + cols.length * (cs + 6);
        addX = delX = -1;
        if (cols.length < 4) {
            addX = bx;
            addY = cy;
            boolean hv = inside(mx, my, bx, cy, cs, cs);
            if (hv) pointer = true;
            Draw.rect(g, bx, cy, cs, cs, Draw.withAlpha(hv ? Theme.ROW_HOVER : Theme.ROW, 0.95f * a));
            Draw.centered(g, "+", bx + cs / 2, cy + 3.5f, 1.1f, Draw.withAlpha(Theme.TEXT, a));
            bx += cs + 6;
        }
        if (cols.length > 1) {
            delX = bx;
            delY = cy;
            boolean hv = inside(mx, my, bx, cy, cs, cs);
            if (hv) pointer = true;
            Draw.rect(g, bx, cy, cs, cs, Draw.withAlpha(hv ? Theme.ROW_HOVER : Theme.ROW, 0.95f * a));
            Draw.centered(g, "\u2212", bx + cs / 2, cy + 3.5f, 1.1f, Draw.withAlpha(Theme.TEXT, a));
        }
        cy += cs + 6;
        nameRows.render(g, rx, cy, rw, bottom - cy, mx, my, a);
    }

    private final AvatarRenderState avatar = new AvatarRenderState();
    private java.util.function.Supplier<net.minecraft.world.entity.player.PlayerSkin> skin;

    private net.minecraft.world.entity.player.PlayerSkin capeBase, capeSkin;
    private Capes.Cape capeFor;

    /** The account skin wearing the cape picked here (in game the player mixin does this). */
    private net.minecraft.world.entity.player.PlayerSkin withCape(net.minecraft.world.entity.player.PlayerSkin s) {
        Capes.Cape c = Capes.selected();
        if (!Settings.showCapes || s == null || c == null || !c.ready()) return s;
        if (s != capeBase || c != capeFor) {
            capeBase = s;
            capeFor = c;
            capeSkin = new net.minecraft.world.entity.player.PlayerSkin(s.body(), c.asset(), s.elytra(), s.model(), s.secure());
        }
        return capeSkin;
    }

    /** Hors partie : le personnage du compte (skin du profil), même cadrage que le joueur en jeu. */
    private void renderAvatar(GuiGraphics g, int x0, int y0, int x1, int y1, float scale, float yawDeg) {
        var gp = minecraft.getGameProfile();
        if (skin == null) skin = minecraft.getSkinManager().createLookup(gp, false);
        AvatarRenderState s = avatar;
        s.skin = withCape(skin.get());
        // Cape / Elytra toggle, as on the in-game player
        s.chestEquipment = category == 0 && Settings.elytraCape
                ? new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ELYTRA) : net.minecraft.world.item.ItemStack.EMPTY;
        s.entityType = EntityType.PLAYER;
        s.id = gg.aurora.cosmetic.CosmeticsLayer.PREVIEW_ID;
        s.showHat = s.showJacket = s.showLeftPants = s.showRightPants = s.showLeftSleeve = s.showRightSleeve = true;
        s.showCape = true;
        s.capeFlap = 0.15f;
        s.capeLean = 4f;
        s.ageInTicks = time() * 20;
        s.scale = 1;
        s.ageScale = 1;
        s.boundingBoxWidth = 0.6f;
        s.boundingBoxHeight = 1.8f;
        s.eyeHeight = 1.62f;
        s.lightCoords = 15728880;
        s.outlineColor = 0;
        s.nameTag = null;
        s.bodyRot = 180f + yawDeg;
        s.yRot = 0;
        s.xRot = 0;
        Quaternionf rot = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf cam = new Quaternionf().rotateX((float) Math.toRadians(8));
        rot.mul(cam);
        Draw.entity3d(g, s, scale, new Vector3f(0, 0.9f + 0.0625f, 0), rot, cam, x0, y0, x1, y1);
    }

    /** Joueur en 3D avec rotation libre (même principe que l'inventaire, sans suivre la souris). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void renderPlayer(GuiGraphics g, LocalPlayer player, int x0, int y0, int x1, int y1, float scale, float yawDeg) {
        EntityRenderer renderer = minecraft.getEntityRenderDispatcher().getRenderer(player);
        EntityRenderState state = renderer.createRenderState(player, 1f);
        state.lightCoords = 15728880;
        state.shadowPieces.clear();
        state.outlineColor = 0;
        if (category == 0 && Settings.elytraCape && state instanceof net.minecraft.client.renderer.entity.state.HumanoidRenderState hs) {
            hs.chestEquipment = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ELYTRA);
        }
        if (state instanceof LivingEntityRenderState ls) {
            ls.bodyRot = 180f + yawDeg;
            ls.yRot = 0;
            ls.xRot = 0;
            ls.boundingBoxWidth /= ls.scale;
            ls.boundingBoxHeight /= ls.scale;
            ls.scale = 1f;
        }
        Quaternionf rot = new Quaternionf().rotateZ((float) Math.PI);
        Quaternionf cam = new Quaternionf().rotateX((float) Math.toRadians(8));
        rot.mul(cam);
        Vector3f translation = new Vector3f(0, state.boundingBoxHeight / 2f + 0.0625f, 0);
        Draw.entity3d(g, state, scale, translation, rot, cam, x0, y0, x1, y1);
    }

    @Override
    protected boolean clickPage(double mx, double my) {
        if (backRect[2] > 0 && inside(mx, my, backRect[0], backRect[1], backRect[2], backRect[3])) {
            leave();
            return true;
        }
        if (inside(mx, my, profileCard[0], profileCard[1], profileCard[2], profileCard[3])) {
            click(1.1f);
            minecraft.setScreen(new ProfileScreen(host()));
            return true;
        }
        for (int i = 0; i < CATEGORIES.length; i++) {
            if (inside(mx, my, catX, catTop + i * catRow, catW, catRow - 2)) {
                if (i != category || tab != 0) {
                    click(1.05f);
                    debugCategory(i);
                }
                return true;
            }
        }
        for (int i = 0; i < EXTRA.length; i++) {
            float[] r = extraRects[i];
            if (inside(mx, my, r[0], r[1], r[2], r[3])) {
                if (tab != i + 1) {
                    click(1.05f);
                    tab = i + 1;
                    tabShownAt = System.nanoTime();
                    searchFocused = false;
                }
                return true;
            }
        }
        if (tab != 0) return false;
        if (category == 1) return clickNametag(mx, my);
        for (int i = 0; i < 2; i++) {
            float[] r = viewRects[i];
            if (r[2] > 0 && inside(mx, my, r[0], r[1], r[2], r[3])) {
                if (category == 0) {
                    boolean elytra = i == 1;
                    if (elytra != Settings.elytraCape) {
                        click(1.05f);
                        Settings.elytraCape = elytra;
                        Config.save();
                    }
                } else {
                    click(1.05f);
                    yaw.target = 200;
                    zoom.target = 1;
                }
                return true;
            }
        }
        if (inside(mx, my, prevRect[0], prevRect[1], prevRect[2], prevRect[3])) {
            step(-1);
            return true;
        }
        if (inside(mx, my, nextRect[0], nextRect[1], nextRect[2], nextRect[3])) {
            step(1);
            return true;
        }
        if (cosType() == null && importRect[2] > 0 && inside(mx, my, importRect[0], importRect[1], importRect[2], importRect[3])) {
            click(1.05f);
            filter = 3;
            scrollTarget = 0;
            Capes.importDialog();
            return true;
        }
        for (int i = 0; i < filterRects.size(); i++) {
            float[] r = filterRects.get(i);
            if (inside(mx, my, r[0], r[1], r[2], r[3])) {
                if (i != filter) {
                    click(1.05f);
                    filter = i;
                    scrollTarget = 0;
                }
                return true;
            }
        }
        searchFocused = inside(mx, my, sbx, sby, sbw, 14);
        if (searchFocused) return true;
        if (inside(mx, my, px, py, pw, ph)) {
            draggingPreview = true;
            return true;
        }
        if (my >= gy && my < gy + gh) {
            for (int i = 0; i < cardRects.size(); i++) {
                float[] r = cardRects.get(i);
                if (inside(mx, my, r[0], r[1], r[2], r[3])) {
                    String id = cardIds.get(i);
                    Cosmetics.Type type = cosType();
                    if (type == Cosmetics.Type.PET && !id.isEmpty() && Cosmetics.family(id).size() > 1) {
                        boolean l = mx < r[0] + 11, rr = mx > r[0] + r[2] - 11;
                        if ((l || rr) && my < r[1] + r[2]) {
                            Cosmetics.cycleVariant(id, l ? -1 : 1);
                            NametagSync.markDirty();
                            Config.save();
                            click(1.1f);
                            return true;
                        }
                    }
                    // mini skin : choisir le pseudo (au premier choix, ou en recliquant la carte déjà portée)
                    if (type == Cosmetics.Type.PET && id.equals("mini_skin") && (id.equals(selectedId()) || Settings.petSkin.isBlank())) {
                        if (!id.equals(selectedId())) {
                            Cosmetics.select(type, id);
                            NametagSync.markDirty();
                            Config.save();
                        }
                        click(1.2f);
                        minecraft.setScreen(new MiniSkinScreen(host()));
                        return true;
                    }
                    equip(id);
                    return true;
                }
            }
        }
        return true;
    }

    private boolean clickNametag(double mx, double my) {
        if (picker.click(mx, my)) return true;
        for (int i = 0; i < presetRects.size(); i++) {
            float[] r = presetRects.get(i);
            if (inside(mx, my, r[0], r[1], r[2], r[3])) {
                click(1.15f);
                setColors(NametagStyle.parseColors(NametagStyle.PRESETS[i].colors()));
                selectStop(0);
                return true;
            }
        }
        for (int i = 0; i < chipRects.size(); i++) {
            float[] r = chipRects.get(i);
            if (inside(mx, my, r[0], r[1], r[2], r[3])) {
                click(1.05f);
                selectStop(i);
                return true;
            }
        }
        int[] cols = colors();
        if (addX >= 0 && inside(mx, my, addX, addY, 18, 18)) {
            int[] n = java.util.Arrays.copyOf(cols, cols.length + 1);
            n[n.length - 1] = cols[cols.length - 1];
            click(1.2f);
            setColors(n);
            selectStop(n.length - 1);
            return true;
        }
        if (delX >= 0 && inside(mx, my, delX, delY, 18, 18)) {
            int[] n = new int[cols.length - 1];
            for (int i = 0, k = 0; i < cols.length; i++) if (i != stop) n[k++] = cols[i];
            click(0.85f);
            setColors(n);
            selectStop(Math.min(stop, n.length - 1));
            return true;
        }
        return nameRows.click(mx, my);
    }

    @Override
    public boolean typing() {
        return searchFocused;
    }

    @Override
    public boolean consumesEscape() {
        return searchFocused;
    }

    @Override
    protected boolean onDragged(MouseButtonEvent event, double dx, double dy) {
        if (category == 1 && picker.drag(event.x(), event.y())) return true;
        if (category == 1 && nameRows.drag(event.x(), event.y())) return true;
        if (draggingPreview) {
            yaw.target += (float) dx * 2.2f;
            return true;
        }
        return super.onDragged(event, dx, dy);
    }

    @Override
    protected boolean onReleased(MouseButtonEvent event) {
        if (picker.dragging()) {
            picker.release();
            styleChanged();
        }
        nameRows.release();
        draggingPreview = false;
        return super.onReleased(event);
    }

    @Override
    protected boolean onScrolled(double mx, double my, double sx, double sy) {
        if (category == 1) return nameRows.scroll(mx, my, sy);
        if (tab == 0 && inside(mx, my, px, py, pw, ph)) {
            zoom.target = Math.max(0.6f, Math.min(1.8f, zoom.target + (float) sy * 0.12f));
            return true;
        }
        scrollTarget -= (float) sy * 30;
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (searchFocused && event.isAllowedChatCharacter() && query.length() < 24) {
            query += event.codepointAsString();
            scrollTarget = 0;
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // Ctrl+V on the capes page: cape from the copied link (Tenor, or a direct image link)
        if (!searchFocused && tab == 0 && category == 0 && event.key() == GLFW.GLFW_KEY_V && (event.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0) {
            Capes.importLink(minecraft.keyboardHandler.getClipboard());
            return true;
        }
        if (searchFocused && event.key() == GLFW.GLFW_KEY_BACKSPACE) {
            if (!query.isEmpty()) query = query.substring(0, query.length() - 1);
            return true;
        }
        if (searchFocused && event.key() == GLFW.GLFW_KEY_ESCAPE) {
            searchFocused = false;
            return true;
        }
        return super.keyPressed(event);
    }
}
