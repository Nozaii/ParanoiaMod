package gg.aurora.ui;

import gg.aurora.Friends;
import gg.aurora.Host;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * « Invite friends » (façon Essential) : recherche, amis en ligne puis hors ligne, un bouton + par ami.
 * Le monde solo s'ouvre au premier ami invité (ou dès l'ouverture via « Host World » sur l'écran titre).
 */
public class InviteScreen extends SubScreen {
    private static final float ROW = 24, GAP = 3;

    private String query = "";
    private final Set<UUID> pending = new HashSet<>();
    private final Map<String, Spring> hover = new HashMap<>();
    private final List<Object[]> hits = new ArrayList<>(); // {x, y, w, h, Runnable}
    private final Spring scroll = new Spring(0, 260, 1f);
    private float scrollTarget, listH, contentH;
    private String error;

    public InviteScreen(Screen parent) {
        super(parent, "Invite friends");
        Friends.sync(false);
    }

    @Override
    protected boolean ownChrome() {
        return true;
    }

    @Override
    protected boolean seeThrough() {
        return true;
    }

    @Override
    protected float maxW() {
        return 280;
    }

    @Override
    protected float maxH() {
        return 330;
    }

    private float hv(String key, boolean on) {
        Spring s = hover.computeIfAbsent(key, k -> Motion.hover(0));
        s.update(dt, on ? 1 : 0);
        return s.value;
    }

    private void hit(float x, float y, float w, float h, Runnable r) {
        hits.add(new Object[]{x, y, w, h, r});
    }

    @Override
    protected void renderPage(GuiGraphics g, int mx, int my, float a) {
        hits.clear();
        float px = wx + 14, pw = ww - 28;

        Draw.text(g, Draw.title("Invite friends"), px, wy + 14 + 15.5f * 0.4f, 0.4f, Draw.withAlpha(Theme.TEXT, a));
        Draw.text(g, status(), px, wy + 34, 0.9f, Draw.withAlpha(error != null ? 0xF2545B : Theme.TEXT_DIM, a));

        // recherche
        float sy = wy + 50, sh = 20;
        Draw.rrect(g, px, sy, pw, sh, 10, Draw.withAlpha(Theme.ROW, a));
        Draw.icon(g, Icons.SEARCH, px + 12, sy + sh / 2, 9, Draw.withAlpha(Theme.TEXT_MUTED, a));
        boolean caret = (System.currentTimeMillis() / 500) % 2 == 0;
        if (query.isEmpty()) Draw.text(g, "Search", px + 22, sy + 6, 1f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        else Draw.text(g, query + (caret ? "_" : ""), px + 22, sy + 6, 1f, Draw.withAlpha(Theme.TEXT, a));

        // liste
        float ly = sy + sh + 8, by = wy + wh - 36;
        listH = by - 8 - ly;
        scrollTarget = Math.max(0, Math.min(scrollTarget, Math.max(0, contentH - listH)));
        scroll.update(dt, scrollTarget);
        g.enableScissor((int) px - 1, (int) ly, (int) Math.ceil(px + pw + 1), (int) Math.ceil(ly + listH));
        float y = ly - scroll.value, top = y;
        List<Friends.Friend> online = new ArrayList<>(), offline = new ArrayList<>();
        String q = query.toLowerCase(Locale.ROOT);
        for (Friends.Friend f : Friends.all()) {
            if (!q.isEmpty() && !f.name().toLowerCase(Locale.ROOT).contains(q)) continue;
            (f.online() ? online : offline).add(f);
        }
        boolean inList = my >= ly && my < ly + listH;
        if (!Friends.connected) {
            empty(g, Friends.status, "Your friends list will show up here", px, y, pw, a);
            y += 40;
        } else if (Friends.all().isEmpty()) {
            empty(g, "No friends yet", "Add some from the Friends page", px, y, pw, a);
            y += 40;
        } else if (online.isEmpty() && offline.isEmpty()) {
            empty(g, "Nobody named \"" + query + "\"", "Check the spelling", px, y, pw, a);
            y += 40;
        } else {
            y = section(g, "Online", online, px, y, pw, mx, my, inList, a);
            y = section(g, "Offline", offline, px, y, pw, mx, my, inList, a);
        }
        contentH = y - top;
        g.disableScissor();
        if (contentH > listH) { // barre de défilement discrète
            float th = Math.max(16, listH * listH / contentH), tt = ly + (listH - th) * (scroll.value / (contentH - listH));
            Draw.rrect(g, px + pw + 4, tt, 2.5f, th, 1.25f, Draw.withAlpha(0xFFFFFF, 0.22f * a));
        }

        // Done : bouton plein dans l'accent de la DA
        float dw = 120, dh = 22, dx = wx + (ww - dw) / 2;
        boolean don = inside(mx, my, dx, by, dw, dh);
        float e = hv("done", don);
        int acc = Theme.accent();
        Draw.rrect(g, dx, by, dw, dh, dh / 2, Draw.withAlpha(Draw.lerpColor(acc, 0xFFFFFF, 0.12f * e), a));
        Draw.centered(g, "Done", dx + dw / 2, by + 7, 1f, Draw.withAlpha(Theme.on(acc), a));
        pointer |= don;
        hit(dx, by, dw, dh, this::leave);
    }

    private String status() {
        if (error != null) return error;
        String d = Host.domain();
        if (d != null) return "Open to invited friends";
        if (Host.hosting()) return "Opening your world…";
        return "Your world opens when you invite someone";
    }

    private void empty(GuiGraphics g, String title, String sub, float x, float y, float w, float a) {
        Draw.centered(g, title, x + w / 2, y + 10, 1f, Draw.withAlpha(Theme.TEXT, a));
        Draw.centered(g, sub, x + w / 2, y + 22, 0.9f, Draw.withAlpha(Theme.TEXT_MUTED, a));
    }

    private float section(GuiGraphics g, String label, List<Friends.Friend> list, float x, float y, float w,
                          int mx, int my, boolean inList, float a) {
        if (list.isEmpty()) return y;
        // intitulé centré entre deux filets, comme dans Essential
        float lw = Draw.width(label, 0.85f);
        Draw.rect(g, x, y + 4.5f, (w - lw) / 2 - 6, 0.7f, Draw.withAlpha(0xFFFFFF, 0.12f * a));
        Draw.rect(g, x + (w + lw) / 2 + 6, y + 4.5f, (w - lw) / 2 - 6, 0.7f, Draw.withAlpha(0xFFFFFF, 0.12f * a));
        Draw.centered(g, label, x + w / 2, y + 1, 0.85f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        y += 13;
        for (Friends.Friend f : list) {
            row(g, f, x, y, w, mx, my, inList, a);
            y += ROW + GAP;
        }
        return y + 4;
    }

    private void row(GuiGraphics g, Friends.Friend f, float x, float y, float w, int mx, int my, boolean inList, float a) {
        boolean invited = Host.invited(f.id()), busy = pending.contains(f.id());
        float bs = 16, bx = x + w - bs - 5, byy = y + (ROW - bs) / 2;
        boolean onRow = inList && inside(mx, my, x, y, w, ROW);
        boolean onBtn = onRow && !invited && !busy && inside(mx, my, bx, byy, bs, bs);
        float e = hv("r" + f.id(), onRow), eb = hv("b" + f.id(), onBtn);
        Draw.rrect(g, x, y, w, ROW, 9, Draw.withAlpha(Draw.lerpColor(Theme.ROW, Theme.ROW_HOVER, e), a));

        // tête du joueur, pastille d'état
        var skin = Friends.skin(f.id(), f.name());
        float fx = x + 7, fy = y + (ROW - 12) / 2;
        if (skin != null) PlayerFaceRenderer.draw(g, skin, Math.round(fx), Math.round(fy), 12);
        else {
            Draw.rrect(g, fx, fy, 12, 12, 3, Draw.withAlpha(Draw.lerpColor(Theme.accent(), Theme.TILE, 0.45f), a));
            Draw.centered(g, f.name().substring(0, 1).toUpperCase(Locale.ROOT), fx + 6, fy + 2.5f, 0.85f, Draw.withAlpha(Theme.TEXT, a));
        }
        if (f.online()) Draw.rrect(g, fx + 9, fy + 9, 4.5f, 4.5f, 2.25f, Draw.withAlpha(0x5EE6A8, a));
        Draw.text(g, f.name(), fx + 18, y + ROW / 2 - 4, 1f, Draw.withAlpha(f.online() ? Theme.TEXT : Theme.TEXT_DIM, a));

        // + / … / ✓ : pilule blanche au survol (DA)
        if (invited) {
            Draw.icon(g, Icons.CHECK, bx + bs / 2, byy + bs / 2, 9, Draw.withAlpha(0x5EE6A8, a));
        } else if (busy) {
            Draw.centered(g, "…", bx + bs / 2, byy + 3.5f, 1f, Draw.withAlpha(Theme.TEXT_DIM, a));
        } else {
            Draw.rrect(g, bx, byy, bs, bs, bs / 2, Draw.withAlpha(Draw.lerpColor(Draw.lerpColor(Theme.ROW_HOVER, 0x363636, e), 0xFFFFFF, eb), a));
            Draw.centered(g, "+", bx + bs / 2, byy + 3.5f, 1f, Draw.withAlpha(Draw.lerpColor(Theme.TEXT, 0x000000, eb), a));
            pointer |= onBtn;
            if (inList) hit(bx, byy, bs, bs, () -> invite(f));
        }
    }

    private void invite(Friends.Friend f) {
        click(1.1f);
        error = null;
        pending.add(f.id());
        Host.invite(f, err -> {
            pending.remove(f.id());
            if (err != null) error = err;
            else Toasts.push(Icons.GLOBE, f.name() + " invited", "They can join your world from their Friends page", false);
        });
    }

    @Override
    protected boolean clickPage(double mx, double my) {
        for (Object[] h : List.copyOf(hits)) {
            if (inside(mx, my, (float) h[0], (float) h[1], (float) h[2], (float) h[3])) {
                ((Runnable) h[4]).run();
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean onScrolled(double mx, double my, double sx, double sy) {
        scrollTarget -= (float) sy * (ROW + GAP) * 2;
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        String c = event.codepointAsString();
        if (query.length() < 16 && c.matches("[A-Za-z0-9_]")) {
            query += c;
            scrollTarget = 0;
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_BACKSPACE && !query.isEmpty()) {
            boolean ctrl = (event.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0;
            query = ctrl ? "" : query.substring(0, query.length() - 1);
            return true;
        }
        if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
            leave();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean typing() {
        return true;
    }
}
