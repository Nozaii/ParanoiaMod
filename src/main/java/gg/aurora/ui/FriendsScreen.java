package gg.aurora.ui;

import gg.aurora.Config;
import gg.aurora.Friends;
import gg.aurora.Settings;
import gg.aurora.nametag.NameStyler;
import gg.aurora.nametag.NametagStyle;
import gg.aurora.nametag.NametagSync;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Page Amis connectée au serveur : demandes (accepter / ignorer), amis avec présence en ligne,
 * conversation privée, bouton Rejoindre quand l'ami partage son serveur.
 */
public class FriendsScreen extends SubScreen {
    private enum Field { NONE, ADD, CHAT }

    private Field focus = Field.ADD;
    private String addInput = "", chatInput = "";
    private boolean sending;
    private String message;
    private boolean messageError;
    private float messageAt = -10;

    private int tab; // 0 = amis, 1 = demandes
    private final Spring tabSlide = Motion.slide(0);
    private UUID selected;
    private long confirmRemoveUntil;

    private final Spring scroll = new Spring(0, 260, 1f), chatScroll = new Spring(0, 260, 1f);
    private float scrollTarget, chatScrollTarget;
    private final Map<UUID, Spring> rowHover = new HashMap<>();
    private record Hit(float x, float y, float w, float h, Runnable run) {}

    private final List<Hit> hits = new ArrayList<>();
    private final RowPanel options;
    private long shownAt = System.nanoTime();

    private float fx, fy, fw, lx, ly, lw, lh, rx, ry, rw, rh;

    public FriendsScreen(net.minecraft.client.gui.screens.Screen parent) {
        super(parent, "Friends");
        options = new RowPanel(() -> dt, new RowPanel.Callbacks() {
            public void pointer() {
                pointer = true;
            }

            public void sound(float pitch) {
                click(pitch);
            }

            public void changed() {
                Config.save();
            }
        });
        options.setRows(List.of(
                new Rows.Toggle("Share my server", "Your friends see where you play", () -> Settings.shareServer, v -> Settings.shareServer = v),
                new Rows.Toggle("Friend requests", "Notification for each request", () -> Settings.notifyRequests, v -> Settings.notifyRequests = v),
                new Rows.Toggle("Messages", "Private message notification", () -> Settings.notifyMessages, v -> Settings.notifyMessages = v),
                new Rows.Toggle("Friend online", "Notification when they connect", () -> Settings.friendNotify, v -> Settings.friendNotify = v),
                new Rows.Toggle("Star in front of friends", "Tab and nametags", () -> Settings.friendStar, v -> Settings.friendStar = v)));
        Friends.sync(false);
    }

    public void debugSelect(UUID id) {
        select(id);
    }

    @Override
    public boolean consumesEscape() {
        return selected != null || gifOpen;
    }

    @Override
    public boolean typing() {
        return focus != Field.NONE || gifOpen && gifFocus;
    }

    public void debugTab(int t) {
        tab = t;
        selected = null;
    }

    private void hit(float x, float y, float w, float h, Runnable r) {
        hits.add(new Hit(x, y, w, h, r));
    }

    private void flash(String text, boolean error) {
        message = text;
        messageError = error;
        messageAt = time();
    }

    // ======================================================================= rendu

    @Override
    protected boolean ownChrome() {
        return true;
    }

    // plein écran (marges fines), comme le Social d'Essential
    @Override
    protected float maxW() {
        return 10_000;
    }

    @Override
    protected float maxH() {
        return 10_000;
    }

    private static final float BAR = 22;
    private boolean addOpen, menuOpen, menuWasOpen;

    @Override
    protected void renderPage(GuiGraphics g, int mx, int my, float a) {
        hits.clear();
        List<Friends.Friend> friends = Friends.all();
        List<Friends.Request> in = Friends.incoming(), out = Friends.outgoing();

        // deux colonnes : barre latérale ~27 %, conversation le reste, gouttière fine
        float pad = 5, gut = 3;
        lx = wx + pad;
        lw = Math.max(150, (ww - pad * 2 - gut) * 0.27f);
        rx = lx + lw + gut;
        rw = wx + ww - pad - rx;
        float top = wy + pad, bottom = wy + wh - pad;
        ry = top;
        rh = bottom - top;

        // ---- barre latérale : en-tête
        Draw.rrect(g, lx, top, lw, BAR, 4, Draw.withAlpha(Theme.ROW, a));
        iconButton(g, Icons.ARROW_LEFT, lx + 3, top + 3, false, mx, my, a, this::leave);
        Draw.text(g, "Social", lx + 23, top + BAR / 2 - 4, 1f, Draw.withAlpha(Theme.TEXT, a));
        float ib = lx + lw - 3 - 16;
        iconButton(g, Icons.GEAR, ib, top + 3, selected == null, mx, my, a, () -> {
            click(1f);
            selected = null;
        });
        iconButton(g, Icons.PERSON, ib - 18, top + 3, addOpen, mx, my, a, () -> {
            click(1f);
            addOpen = !addOpen;
            focus = addOpen ? Field.ADD : Field.NONE;
        });
        if (Friends.connected) {
            long online = friends.stream().filter(Friends.Friend::online).count();
            String st = online + " online";
            float sw = Draw.width(st, 0.75f);
            float sx = ib - 18 - 6 - sw;
            if (sx > lx + 23 + Draw.width("Social", 1f) + 8) {
                Draw.rrect(g, sx - 6, top + BAR / 2 - 2, 4, 4, 2, Draw.withAlpha(0x5EE6A8, a));
                Draw.text(g, st, sx, top + BAR / 2 - 3.1f, 0.75f, Draw.withAlpha(Theme.TEXT_DIM, a));
            }
        }

        // ---- corps : onglets texte, champ d'ajout (repliable), liste
        float by = top + BAR + 2;
        Draw.rrect(g, lx, by, lw, bottom - by, 4, Draw.withAlpha(Theme.TILE, a));
        String[] labels = {"Friends", in.isEmpty() ? "Requests" : "Requests " + in.size()};
        float tx = lx + 8;
        for (int i = 0; i < 2; i++) {
            float w = Draw.width(labels[i], 0.88f);
            boolean hv = inside(mx, my, tx - 3, by + 3, w + 6, 14);
            pointer |= hv && i != tab;
            int col = i == tab ? Theme.accent() : hv ? Theme.TEXT : Theme.TEXT_DIM;
            if (i == 1 && !in.isEmpty() && i != tab) col = hv ? Theme.TEXT : 0xE5484D;
            Draw.text(g, labels[i], tx, by + 6.5f, 0.88f, Draw.withAlpha(col, a));
            int ii = i;
            hit(tx - 3, by + 3, w + 6, 14, () -> {
                if (tab != ii) {
                    click(1.05f);
                    tab = ii;
                    scrollTarget = 0;
                    shownAt = System.nanoTime();
                }
            });
            tx += w + 10;
        }
        float y = by + 19;
        Draw.rect(g, lx, y, lw, 0.8f, Draw.withAlpha(0xFFFFFF, 0.06f * a));
        y += 1;
        if (addOpen || message != null && time() - messageAt < 4f) {
            fx = lx + 5;
            fy = y + 4;
            float addW = Draw.width("Add", 0.8f) + 16, fh = 15;
            fw = lw - 10 - addW - 3;
            if (addOpen) {
                boolean ff = focus == Field.ADD;
                Draw.rrect(g, fx, fy, fw, fh, 3, Draw.withAlpha(Theme.ROW, a));
                if (ff) Draw.ring(g, fx, fy, fw, fh, 3, Draw.withAlpha(0xFFFFFF, 0.4f * a));
                float tyy = fy + fh / 2 - 3.3f;
                String shown = addInput;
                while (!shown.isEmpty() && Draw.width(shown, 0.8f) > fw - 12) shown = shown.substring(1);
                if (addInput.isEmpty()) Draw.text(g, "Username", fx + 6, tyy, 0.8f, Draw.withAlpha(Theme.TEXT_MUTED, a));
                else Draw.text(g, shown, fx + 6, tyy, 0.8f, Draw.withAlpha(Theme.TEXT, a));
                if (ff && caret()) Draw.rrect(g, fx + 6.5f + Draw.width(shown, 0.8f), tyy - 0.5f, 0.8f, 8, 0.4f, Draw.withAlpha(0xFFFFFF, a));
                pointer |= inside(mx, my, fx, fy, fw, fh);
                hit(fx, fy, fw, fh, () -> focus = Field.ADD);
                pill(g, sending ? "…" : "Add", fx + fw + 3, fy, addW, fh, PRIMARY, mx, my, a, this::sendRequest);
                y = fy + fh;
            } else y = fy - 4;
            if (message != null && time() - messageAt < 4f) {
                float e = Draw.clamp01(Math.min((time() - messageAt) * 6, (4f - (time() - messageAt)) * 3));
                Draw.text(g, Draw.fit(message, 0.72f, lw - 12), lx + 6, y + 3, 0.72f, Draw.withAlpha(messageError ? 0xF2545B : 0x5EE6A8, e * a));
                y += 10;
            }
            y += 4;
        }
        ly = y;
        lh = bottom - 2 - ly;
        g.enableScissor((int) lx, (int) ly, (int) Math.ceil(lx + lw), (int) Math.ceil(ly + lh));
        float content = tab == 0 ? friendList(g, friends, mx, my, a) : requestList(g, in, out, mx, my, a);
        g.disableScissor();
        float maxScroll = Math.max(0, content - lh + 4);
        scrollTarget = Math.max(0, Math.min(maxScroll, scrollTarget));
        scroll.update(dt, scrollTarget);

        // ---- colonne de droite
        Friends.Friend sel = selected == null ? null : Friends.get(selected);
        if (sel != null) conversation(g, sel, mx, my, a);
        else {
            Draw.rrect(g, rx, top, rw, BAR, 4, Draw.withAlpha(Theme.ROW, a));
            Draw.text(g, "Settings", rx + 8, top + BAR / 2 - 4, 1f, Draw.withAlpha(Theme.TEXT, a));
            float cy = top + BAR + 2;
            Draw.rrect(g, rx, cy, rw, bottom - cy, 4, Draw.withAlpha(Theme.TILE, a));
            float ow = Math.min(rw, 360);
            options.render(g, rx + (rw - ow) / 2, cy + 6, ow, bottom - cy - 10, mx, my, a);
        }
    }

    /** Bouton carré 16 : icône grise, fond au survol, blanc quand actif. */
    private void iconButton(GuiGraphics g, String icon, float x, float y, boolean on, int mx, int my, float a, Runnable run) {
        boolean h = inside(mx, my, x, y, 16, 16);
        pointer |= h;
        if (on || h) Draw.rrect(g, x, y, 16, 16, 3, Draw.withAlpha(on ? 0xFFFFFF : Theme.ROW_HOVER, a));
        Draw.icon(g, icon, x + 8, y + 8, 8, Draw.withAlpha(on ? 0x000000 : h ? Theme.TEXT : Theme.TEXT_DIM, a));
        hit(x, y, 16, 16, run);
    }

    private static final int PRIMARY = 0, SECONDARY = 1, DANGER = 2;
    private final Map<String, Spring> pillHover = new HashMap<>();

    /** Bouton DA : blanc texte noir (principal), gris (secondaire) ; DANGER = gris, rouge au survol. */
    private void pill(GuiGraphics g, String label, float x, float y, float w, float h, int kind, int mx, int my, float a, Runnable run) {
        boolean hov = run != null && inside(mx, my, x, y, w, h);
        pointer |= hov;
        Spring s = pillHover.computeIfAbsent(label, k -> Motion.hover(0));
        s.update(dt, hov ? 1 : 0);
        float e = s.value;
        int fill = kind == PRIMARY ? Draw.lerpColor(0xFFFFFF, 0xDADADA, e)
                : kind == DANGER ? Draw.lerpColor(Theme.ROW_HOVER, 0xE5484D, e) : Draw.lerpColor(Theme.ROW_HOVER, 0x3A3A3A, e);
        int fg = run == null ? Theme.TEXT_MUTED : kind == PRIMARY ? 0x000000 : kind == DANGER ? Draw.lerpColor(Theme.TEXT_DIM, 0xFFFFFF, e) : Theme.TEXT;
        Draw.rrect(g, x, y, w, h, kind == PRIMARY ? h / 2 : 3, Draw.withAlpha(fill, a));
        Draw.centered(g, label, x + w / 2, y + h / 2 - 3.3f, 0.8f, Draw.withAlpha(fg, a));
        if (run != null) hit(x, y, w, h, run);
    }

    private boolean caret() {
        return (System.currentTimeMillis() / 530) % 2 == 0;
    }

    private float rowAnim(int i) {
        float t = (System.nanoTime() - shownAt) / 1e9f;
        return animated() ? Draw.easeOutCubic((t - Math.min(i, 10) * 0.04f) / 0.35f) : 1;
    }

    private void avatar(GuiGraphics g, UUID id, String name, float x, float y, int size, float a) {
        PlayerInfo info = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(id);
        if (info != null) {
            PlayerFaceRenderer.draw(g, info.getSkin(), (int) x, (int) y, size);
        } else {
            Draw.rrect(g, x, y, size, size, 2, Draw.withAlpha(Draw.lerpColor(Theme.accent(), Theme.TILE, 0.45f), a));
            var skin = Friends.skin(id, name);
            if (skin != null) PlayerFaceRenderer.draw(g, skin, (int) x, (int) y, size);
            else Draw.centered(g, name.substring(0, 1).toUpperCase(Locale.ROOT), x + size / 2f, y + size / 2f - 4, 0.95f, Draw.withAlpha(Theme.TEXT, a));
        }
    }

    private Component styledName(UUID id, String name) {
        NametagStyle st = NametagSync.get(id);
        return st != null ? NameStyler.gradient(name, st, Style.EMPTY.withFont(Draw.UI_FONT), NameStyler.time()) : Draw.ui(name);
    }

    private float friendList(GuiGraphics g, List<Friends.Friend> list, int mx, int my, float a) {
        if (list.isEmpty()) {
            Draw.icon(g, Icons.FRIENDS, lx + lw / 2, ly + 40, 18, Draw.withAlpha(Theme.TEXT_MUTED, a));
            Draw.centered(g, "No friends yet", lx + lw / 2, ly + 56, 0.85f, Draw.withAlpha(Theme.TEXT_DIM, a));
            Draw.centered(g, "Add a player who has the mod", lx + lw / 2, ly + 67, 0.72f, Draw.withAlpha(Theme.TEXT_MUTED, a));
            return 0;
        }
        // conversations récentes d'abord, puis en ligne, puis par nom
        List<Friends.Friend> sorted = new ArrayList<>(list);
        sorted.sort((p, q) -> {
            long tp = lastAt(p.id()), tq = lastAt(q.id());
            if (tp != tq) return Long.compare(tq, tp);
            if (p.online() != q.online()) return p.online() ? -1 : 1;
            return p.name().compareToIgnoreCase(q.name());
        });
        float rowH = 30;
        for (int i = 0; i < sorted.size(); i++) {
            Friends.Friend f = sorted.get(i);
            float y = ly + i * rowH - scroll.value;
            if (y + rowH < ly || y > ly + lh) continue;
            float e = rowAnim(i), ra = a * e, x = lx, w = lw;
            boolean hv = inside(mx, my, x, y, w, rowH) && my >= ly && my < ly + lh;
            pointer |= hv;
            boolean isSel = f.id().equals(selected);
            Spring hs = rowHover.computeIfAbsent(f.id(), k -> Motion.hover(0));
            hs.update(dt, hv ? 1 : 0);
            int fill = isSel ? Theme.ROW_HOVER : Draw.lerpColor(Theme.TILE, Theme.ROW, hs.value);
            if (isSel || hs.value > 0.01f) Draw.rect(g, x, y, w, rowH, Draw.withAlpha(fill, ra));
            float hx = x + 6 + (1 - e) * 8;
            avatar(g, f.id(), f.name(), hx, y + 6, 18, ra);
            if (f.online()) {
                Draw.rrect(g, hx + 13, y + 19, 7, 7, 3.5f, Draw.withAlpha(isSel || hs.value > 0.01f ? fill : Theme.TILE, ra));
                Draw.rrect(g, hx + 14, y + 20, 5, 5, 2.5f, Draw.withAlpha(0x5EE6A8, ra));
            }
            // à droite : heure du dernier message, pastille de non-lus dessous
            Friends.Message last = lastMessage(f.id());
            float right = x + w - 6;
            String when = last != null ? when(last.created()) : "";
            if (!when.isEmpty()) {
                Draw.text(g, when, right - Draw.width(when, 0.72f), y + 7, 0.72f, Draw.withAlpha(Theme.TEXT_DIM, ra));
            }
            int unread = Friends.unread(f.id());
            float badge = 0;
            if (unread > 0) {
                String u = unread > 9 ? "9+" : String.valueOf(unread);
                badge = Math.max(11, Draw.width(u, 0.72f) + 5);
                Draw.rrect(g, right - badge, y + 16, badge, 10, 2, Draw.withAlpha(0xE5484D, ra));
                Draw.centered(g, u, right - badge / 2, y + 18.2f, 0.72f, Draw.withAlpha(0xFFFFFF, ra));
            }
            float tx = hx + 24, nameMax = right - (when.isEmpty() ? 0 : Draw.width(when, 0.72f) + 6) - tx;
            Draw.text(g, styledName(f.id(), Draw.fit(f.name(), 0.88f, nameMax)), tx, y + 6.5f, 0.88f, Draw.withAlpha(Theme.TEXT, ra));
            // dessous : dernier message, sinon l'état
            String sub;
            int subCol;
            if (last != null) {
                String body = gg.aurora.Media.imageId(last.text()) != null ? "Picture" : last.text();
                sub = (last.mine() ? "You: " : "") + body;
                subCol = unread > 0 ? Theme.TEXT : Theme.TEXT_MUTED;
            } else {
                sub = Friends.lastSeen(f);
                subCol = f.online() ? 0x5EE6A8 : Theme.TEXT_MUTED;
            }
            Draw.text(g, Draw.fit(sub, 0.72f, right - (badge > 0 ? badge + 5 : 0) - tx), tx, y + 17.5f, 0.72f, Draw.withAlpha(subCol, ra));
            UUID id = f.id();
            hit(x, y, w, rowH, () -> {
                if (my >= ly && my < ly + lh) select(id);
            });
        }
        return sorted.size() * rowH;
    }

    private static Friends.Message lastMessage(UUID id) {
        List<Friends.Message> c = Friends.chat(id);
        return c.isEmpty() ? null : c.get(c.size() - 1);
    }

    private static long lastAt(UUID id) {
        Friends.Message m = lastMessage(id);
        return m == null ? 0 : m.created();
    }

    /** Heure si aujourd'hui, « Yesterday », sinon la date courte. */
    private static String when(long ms) {
        java.time.LocalDate d = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        java.time.LocalDate today = java.time.LocalDate.now();
        if (d.equals(today)) return Friends.time(ms);
        if (d.equals(today.minusDays(1))) return "Yesterday";
        return d.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH));
    }

    /** Bouton carré d'une demande : blanc (accepter) ou gris, rouge au survol (refuser / annuler). */
    private void roundButton(GuiGraphics g, float x, float y, boolean accept, int mx, int my, float a, Runnable run) {
        boolean h = inside(mx, my, x, y, 16, 16);
        pointer |= h;
        int fill = accept ? (h ? 0xDADADA : 0xFFFFFF) : h ? 0xE5484D : Theme.ROW_HOVER;
        Draw.rrect(g, x, y, 16, 16, 3, Draw.withAlpha(fill, a));
        if (accept) Draw.icon(g, Icons.CHECK, x + 8, y + 8, 8, Draw.withAlpha(0x000000, a));
        else Draw.centered(g, "×", x + 8, y + 3.6f, 1f, Draw.withAlpha(h ? 0xFFFFFF : Theme.TEXT_DIM, a));
        hit(x, y, 16, 16, run);
    }

    private float requestList(GuiGraphics g, List<Friends.Request> in, List<Friends.Request> out, int mx, int my, float a) {
        float y = ly - scroll.value, rowH = 30;
        int i = 0;
        Draw.text(g, "Received", lx + 7, y + 4, 0.78f, Draw.withAlpha(Theme.TEXT_DIM, a));
        y += 13;
        if (in.isEmpty()) {
            Draw.text(g, "No requests received", lx + 7, y + 2, 0.75f, Draw.withAlpha(Theme.TEXT_DIM, a));
            y += 16;
        }
        for (Friends.Request r : in) {
            float e = rowAnim(i++), ra = a * e, x = lx + (1 - e) * 8, w = lw;
            avatar(g, r.id(), r.name(), x + 6, y + 6, 18, ra);
            Draw.text(g, styledName(r.id(), r.name()), x + 30, y + 6.5f, 0.88f, Draw.withAlpha(Theme.TEXT, ra));
            Draw.text(g, "Wants to be your friend", x + 30, y + 17.5f, 0.72f, Draw.withAlpha(Theme.TEXT_MUTED, ra));
            roundButton(g, x + w - 42, y + 7, true, mx, my, ra, () -> Friends.respond(r.id(), true, err -> {
                flash(err == null ? r.name() + " is now your friend" : err, err != null);
                click(err == null ? 1.3f : 0.7f);
            }));
            roundButton(g, x + w - 22, y + 7, false, mx, my, ra, () -> Friends.respond(r.id(), false, err -> {
                flash(err == null ? "Request from " + r.name() + " ignored" : err, err != null);
                click(0.85f);
            }));
            y += rowH;
        }
        y += 8;
        Draw.text(g, "Sent", lx + 7, y + 4, 0.78f, Draw.withAlpha(Theme.TEXT_DIM, a));
        y += 13;
        if (out.isEmpty()) {
            Draw.text(g, "No pending requests", lx + 7, y + 2, 0.75f, Draw.withAlpha(Theme.TEXT_DIM, a));
            y += 16;
        }
        for (Friends.Request r : out) {
            float e = rowAnim(i++), ra = a * e, x = lx + (1 - e) * 8, w = lw;
            avatar(g, r.id(), r.name(), x + 6, y + 6, 18, ra);
            Draw.text(g, r.name(), x + 30, y + 6.5f, 0.88f, Draw.withAlpha(Theme.TEXT, ra));
            Draw.text(g, "Pending", x + 30, y + 17.5f, 0.72f, Draw.withAlpha(0xF5B54A, ra));
            roundButton(g, x + w - 22, y + 7, false, mx, my, ra, () -> {
                Friends.remove(r.id());
                flash("Request to " + r.name() + " cancelled", false);
                click(0.85f);
            });
            y += rowH;
        }
        return y + scroll.value - ly;
    }

    private void conversation(GuiGraphics g, Friends.Friend f, int mx, int my, float a) {
        Friends.viewing = f.id();
        Friends.viewingAt = System.currentTimeMillis();
        Friends.markRead(f.id());
        Friends.loadHistory(f.id());
        float top = ry, bottom = ry + rh;
        // en-tête compact : tête + nom + état ; à droite l'action principale et le menu
        Draw.rrect(g, rx, top, rw, BAR, 4, Draw.withAlpha(Theme.ROW, a));
        avatar(g, f.id(), f.name(), rx + 6, top + 4, 14, a);
        Draw.text(g, styledName(f.id(), f.name()), rx + 25, top + BAR / 2 - 4, 0.95f, Draw.withAlpha(Theme.TEXT, a));
        float nx = rx + 25 + Draw.width(f.name(), 0.95f) + 8;
        String seen = Friends.lastSeen(f) + (f.discord() == null || f.discord().isEmpty() ? "" : "  ·  Discord " + f.discord());
        float bx = rx + rw - 3 - 16;
        iconButton(g, Icons.LIST, bx, top + 3, menuOpen, mx, my, a, () -> {
            click(1f);
            menuOpen = !menuWasOpen;
        });
        String main = null;
        Runnable mainRun = null;
        if (gg.aurora.Host.invitedBy(f.id())) {
            main = "Join world";
            mainRun = () -> gg.aurora.Host.join(f.id());
        } else if (f.server() != null) {
            main = "Join game";
            mainRun = () -> Friends.join(f);
        } else if (gg.aurora.Host.canHost() && f.online()) {
            boolean done = gg.aurora.Host.invited(f.id());
            main = done ? "Invited" : "Invite";
            mainRun = done ? null : () -> gg.aurora.Host.invite(f, err ->
                    flash(err == null ? f.name() + " invited to your world" : err, err != null));
        }
        float actionsX = bx;
        if (main != null) {
            float mw = Draw.width(main, 0.8f) + 18;
            actionsX = bx - 4 - mw;
            pill(g, main, actionsX, top + 3, mw, 16, PRIMARY, mx, my, a, mainRun);
        }
        Draw.text(g, Draw.fit(seen, 0.72f, actionsX - 8 - nx), nx, top + BAR / 2 - 2.6f, 0.72f, Draw.withAlpha(f.online() ? 0x5EE6A8 : Theme.TEXT_MUTED, a));

        // corps
        float body = top + BAR + 2;
        Draw.rrect(g, rx, body, rw, bottom - body, 4, Draw.withAlpha(Theme.TILE, a));
        float barH = 22, iy = bottom - 5 - barH, cy = body + 2, ch = iy - 4 - cy;
        List<Friends.Message> msgs = Friends.chat(f.id());
        float maxW = Math.min(rw * 0.62f, 260);
        // mise en page : séparateur de date au changement de jour, heure au-dessus d'un groupe (auteur ou pause > 5 min)
        List<Laid> laid = new ArrayList<>();
        float total = 0;
        for (int k = 0; k < msgs.size(); k++) {
            Friends.Message m = msgs.get(k), prev = k > 0 ? msgs.get(k - 1) : null;
            String day = prev == null || !sameDay(prev.created(), m.created()) ? dayLabel(m.created()) : null;
            boolean head = day != null || prev.mine() != m.mine() || m.created() - prev.created() > 5 * 60_000;
            float extra = (day != null ? 20 : 0) + (head ? 10 : 0);
            String img = gg.aurora.Media.imageId(m.text());
            if (img != null) {
                float[] sz = imageSize(gg.aurora.Media.image(img), maxW);
                laid.add(new Laid(m, null, img, sz, day, head));
                total += extra + sz[1] + 3;
                continue;
            }
            List<String> lines = wrap(m.text(), maxW - 14, 0.85f);
            laid.add(new Laid(m, lines, null, null, day, head));
            total += extra + lines.size() * 9 + 9 + 3;
        }
        float maxScroll = Math.max(0, total - ch + 4);
        chatScrollTarget = Math.max(0, Math.min(maxScroll, chatScrollTarget));
        chatScroll.update(dt, chatScrollTarget);
        g.enableScissor((int) rx, (int) cy, (int) Math.ceil(rx + rw), (int) Math.ceil(cy + ch));
        if (msgs.isEmpty()) {
            Draw.centered(g, "No messages with " + f.name() + " yet", rx + rw / 2, cy + ch / 2 - 4, 0.85f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        }
        float y = cy + 2 + Math.max(0, ch - total - 4) - (maxScroll - chatScroll.value);
        float left = rx + 8, right = rx + rw - 8;
        for (Laid o : laid) {
            Friends.Message m = o.m();
            if (o.day() != null) {
                float dw = Draw.width(o.day(), 0.75f), mid = rx + rw / 2, ly2 = y + 9;
                Draw.rect(g, left, ly2, mid - dw / 2 - 6 - left, 0.8f, Draw.withAlpha(0xFFFFFF, 0.08f * a));
                Draw.rect(g, mid + dw / 2 + 6, ly2, right - (mid + dw / 2 + 6), 0.8f, Draw.withAlpha(0xFFFFFF, 0.08f * a));
                Draw.centered(g, o.day(), mid, ly2 - 3.1f, 0.75f, Draw.withAlpha(Theme.TEXT_DIM, a));
                y += 20;
            }
            if (o.head()) {
                String tm = Friends.time(m.created());
                float tw = Draw.width(tm, 0.7f);
                Draw.text(g, tm, m.mine() ? right - tw : left, y + 1.5f, 0.7f, Draw.withAlpha(Theme.TEXT_DIM, a));
                y += 10;
            }
            int bg = m.mine() ? Theme.accent() : Theme.ROW_HOVER;
            if (o.lines() == null) {
                float[] sz = o.size();
                gg.aurora.Media.Image im = gg.aurora.Media.image(o.img());
                float ix = m.mine() ? right - sz[0] : left;
                if (im.texture() != null) {
                    Draw.image(g, im.at(System.currentTimeMillis()), ix, y, sz[0], sz[1], im.w(), im.h(), 0, 0, im.w(), im.h(), Draw.withAlpha(0xFFFFFF, a));
                } else {
                    Draw.rrect(g, ix, y, sz[0], sz[1], 3, Draw.withAlpha(bg, a));
                    Draw.centered(g, im.failed() ? "Picture expired" : "Loading…", ix + sz[0] / 2, y + sz[1] / 2 - 3, 0.75f,
                            Draw.withAlpha(0xFFFFFF, 0.7f * a));
                }
                y += sz[1] + 3;
                continue;
            }
            List<String> lines = o.lines();
            float w = 0;
            for (String l : lines) w = Math.max(w, Draw.width(l, 0.85f));
            w += 14;
            float h = lines.size() * 9 + 9;
            float x = m.mine() ? right - w : left;
            Draw.rrect(g, x, y, w, h, 3, Draw.withAlpha(bg, a));
            float ly2 = y + 4.5f;
            for (String l : lines) {
                Draw.text(g, l, x + 7, ly2, 0.85f, Draw.withAlpha(0xFFFFFF, a));
                ly2 += 9;
            }
            y += h + 3;
        }
        g.disableScissor();

        // saisie pleine largeur : image à gauche, GIF à droite, Entrée envoie
        float bxx = rx + 5, bw = rw - 10;
        boolean fc = focus == Field.CHAT;
        Draw.rrect(g, bxx, iy, bw, barH, 3, Draw.withAlpha(Theme.ROW, a));
        if (fc) Draw.ring(g, bxx, iy, bw, barH, 3, Draw.withAlpha(0xFFFFFF, 0.3f * a));
        float px = bxx + 3;
        boolean ph = inside(mx, my, px, iy + 3, 16, 16);
        pointer |= ph;
        Draw.rrect(g, px, iy + 3, 16, 16, 3, Draw.withAlpha(ph ? 0x3A3A3A : Theme.ROW_HOVER, a));
        if (sendingImage) Draw.centered(g, "…", px + 8, iy + 7, 0.8f, Draw.withAlpha(Theme.TEXT, a));
        else Draw.icon(g, Icons.IMAGE, px + 8, iy + 11, 8, Draw.withAlpha(ph ? Theme.TEXT : Theme.TEXT_DIM, a));
        hit(px, iy + 3, 16, 16, this::pickImage);
        float gw = Draw.width("GIF", 0.72f) + 10, gbx = bxx + bw - 3 - gw;
        boolean gh = inside(mx, my, gbx, iy + 3, gw, 16);
        pointer |= gh;
        if (gifOpen || gh) Draw.rrect(g, gbx, iy + 3, gw, 16, 3, Draw.withAlpha(gifOpen ? 0xFFFFFF : Theme.ROW_HOVER, a));
        Draw.centered(g, "GIF", gbx + gw / 2, iy + barH / 2 - 3, 0.72f, Draw.withAlpha(gifOpen ? 0x000000 : gh ? Theme.TEXT : Theme.TEXT_DIM, a));
        hit(gbx, iy + 3, gw, 16, this::toggleGifs);
        float tx = px + 16 + 8, textW = gbx - 6 - tx;
        String shown = chatInput;
        while (!shown.isEmpty() && Draw.width(shown, 0.82f) > textW) shown = shown.substring(1);
        float tyy = iy + barH / 2 - 3.5f;
        if (chatInput.isEmpty()) Draw.text(g, Draw.fit("Message " + f.name(), 0.82f, textW), tx, tyy, 0.82f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        else Draw.text(g, shown, tx, tyy, 0.82f, Draw.withAlpha(Theme.TEXT, a));
        if (fc && caret()) Draw.rrect(g, tx + 0.5f + Draw.width(shown, 0.82f), tyy - 0.5f, 0.8f, 8, 0.4f, Draw.withAlpha(0xFFFFFF, a));
        pointer |= inside(mx, my, tx - 4, iy, gbx - tx, barH);
        hit(tx - 4, iy, gbx - tx, barH, () -> focus = Field.CHAT);
        if (ph) {
            String tip = "Send a picture  ·  Ctrl+V pastes a copied picture or link";
            float tw = Draw.width(tip, 0.72f) + 10;
            Draw.rrect(g, px, iy - 15, tw, 12, 3, Draw.withAlpha(0x0A0A0A, 0.96f * a));
            Draw.text(g, tip, px + 5, iy - 12, 0.72f, Draw.withAlpha(Theme.TEXT, a));
        }
        if (gifOpen) gifPanel(g, mx, my, a, iy);

        // menu de l'en-tête (au-dessus de tout le reste, donc dessiné en dernier)
        if (menuOpen) {
            float mw = 90, mh = 2 * 16 + 4, mxx = rx + rw - 3 - mw, myy = top + BAR + 2;
            hit(mxx, myy, mw, mh, () -> {});
            Draw.rrect(g, mxx, myy, mw, mh, 4, Draw.withAlpha(Theme.ROW, a));
            Draw.ring(g, mxx, myy, mw, mh, 4, Draw.withAlpha(0xFFFFFF, 0.08f * a));
            boolean confirm = System.currentTimeMillis() < confirmRemoveUntil;
            String[] items = {"Profile", confirm ? "Confirm remove?" : "Remove friend"};
            for (int k = 0; k < 2; k++) {
                float iy2 = myy + 2 + k * 16;
                boolean h = inside(mx, my, mxx + 2, iy2, mw - 4, 16);
                pointer |= h;
                if (h) Draw.rrect(g, mxx + 2, iy2, mw - 4, 16, 3, Draw.withAlpha(k == 1 ? 0xE5484D : Theme.ROW_HOVER, a));
                int col = k == 1 ? (h ? 0xFFFFFF : 0xF2545B) : Theme.TEXT;
                Draw.text(g, items[k], mxx + 8, iy2 + 4.5f, 0.8f, Draw.withAlpha(col, a));
                if (k == 0) hit(mxx + 2, iy2, mw - 4, 16, () -> {
                    menuOpen = false;
                    minecraft.setScreen(ProfileScreen.open(host(), f.id()));
                });
                else hit(mxx + 2, iy2, mw - 4, 16, () -> {
                    if (System.currentTimeMillis() < confirmRemoveUntil) {
                        Friends.remove(f.id());
                        flash(f.name() + " removed from your friends", false);
                        selected = null;
                        menuOpen = false;
                        click(0.7f);
                    } else {
                        confirmRemoveUntil = System.currentTimeMillis() + 3000;
                        menuOpen = true;
                        click(0.9f);
                    }
                });
            }
        }
    }

    private static boolean sameDay(long a, long b) {
        java.time.ZoneId z = java.time.ZoneId.systemDefault();
        return java.time.Instant.ofEpochMilli(a).atZone(z).toLocalDate().equals(java.time.Instant.ofEpochMilli(b).atZone(z).toLocalDate());
    }

    private static String dayLabel(long ms) {
        java.time.LocalDate d = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        java.time.LocalDate today = java.time.LocalDate.now();
        if (d.equals(today)) return "Today";
        if (d.equals(today.minusDays(1))) return "Yesterday";
        return d.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH));
    }

    /** A chat message laid out for this frame: wrapped text lines or an image; day separator and time header above it. */
    private record Laid(Friends.Message m, List<String> lines, String img, float[] size, String day, boolean head) {}

    private boolean sendingImage;

    // ---- recherche de GIF (Klipy, via le serveur)
    private boolean gifOpen, gifLoading, gifFocus;
    private String gifQuery = "", gifShownQuery = null, gifError;
    private List<gg.aurora.Media.Gif> gifs = List.of();
    private float gifScroll;
    private long gifTypedAt;

    private void toggleGifs() {
        gifOpen = !gifOpen;
        gifFocus = gifOpen;
        if (gifOpen && gifShownQuery == null) runGifSearch();
        click(gifOpen ? 1.1f : 0.9f);
    }

    private void runGifSearch() {
        String q = gifQuery;
        gifShownQuery = q;
        gifLoading = true;
        gifError = null;
        gg.aurora.Media.searchGifs(q, (list, err) -> {
            if (!q.equals(gifQuery)) return; // une recherche plus récente est partie
            gifLoading = false;
            gifs = list;
            gifError = err;
            gifScroll = 0;
        });
    }

    private void gifPanel(GuiGraphics g, int mx, int my, float a, float iy) {
        // relance la recherche 400 ms après la dernière frappe
        if (!gifQuery.equals(gifShownQuery) && System.currentTimeMillis() - gifTypedAt > 400) runGifSearch();
        float pw = rw - 10, ph = Math.min(150, rh - 60), px = rx + 5, py = iy - 4 - ph;
        hit(px, py, pw, ph, () -> {});
        Draw.glow(g, px, py + 3, pw, ph, 10, Draw.withAlpha(0x000000, 0.45f * a));
        Draw.rrect(g, px, py, pw, ph, 8, Draw.withAlpha(Theme.PANEL, 0.98f * a));
        Draw.ring(g, px, py, pw, ph, 8, Draw.withAlpha(0xFFFFFF, 0.08f * a));
        // recherche
        float sx = px + 6, sy = py + 6, sw = pw - 12;
        Draw.rrect(g, sx, sy, sw, 14, 5, Draw.withAlpha(0x000000, 0.3f * a));
        Draw.ring(g, sx, sy, sw, 14, 5, Draw.withAlpha(0xFFFFFF, (gifFocus ? 0.45f : 0.1f) * a));
        Draw.icon(g, Icons.SEARCH, sx + 9, sy + 7, 7, Draw.withAlpha(Theme.TEXT_MUTED, a));
        if (gifQuery.isEmpty()) Draw.text(g, "Search GIFs (Klipy)", sx + 17, sy + 3.6f, 0.78f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        else Draw.text(g, gifQuery + (gifFocus && caret() ? "|" : ""), sx + 17, sy + 3.6f, 0.78f, Draw.withAlpha(Theme.TEXT, a));
        hit(sx, sy, sw, 14, () -> gifFocus = true);
        // grille
        float gy = sy + 19, gh = py + ph - 5 - gy;
        if (gifError != null) {
            Draw.centered(g, gifError, px + pw / 2, gy + gh / 2 - 4, 0.8f, Draw.withAlpha(0xF07878, a));
            return;
        }
        if (gifLoading && gifs.isEmpty()) {
            Draw.centered(g, "Loading…", px + pw / 2, gy + gh / 2 - 4, 0.8f, Draw.withAlpha(Theme.TEXT_MUTED, a));
            return;
        }
        if (gifs.isEmpty()) {
            Draw.centered(g, "No GIF found", px + pw / 2, gy + gh / 2 - 4, 0.8f, Draw.withAlpha(Theme.TEXT_MUTED, a));
            return;
        }
        int cols = Math.max(2, (int) ((pw - 12) / 62));
        float cw = (pw - 12 - (cols - 1) * 4) / cols, chh = cw * 0.7f;
        float content = ((gifs.size() + cols - 1) / cols) * (chh + 4);
        gifScroll = Math.max(0, Math.min(Math.max(0, content - gh), gifScroll));
        g.enableScissor((int) px + 6, (int) gy, (int) (px + pw - 6), (int) (gy + gh));
        long now = System.currentTimeMillis();
        for (int i = 0; i < gifs.size(); i++) {
            gg.aurora.Media.Gif gf = gifs.get(i);
            float cx = px + 6 + (i % cols) * (cw + 4), cy = gy + (i / cols) * (chh + 4) - gifScroll;
            if (cy + chh < gy || cy > gy + gh) continue;
            boolean hv = inside(mx, my, cx, cy, cw, chh) && my >= gy && my < gy + gh;
            pointer |= hv;
            Draw.rrect(g, cx, cy, cw, chh, 4, Draw.withAlpha(Theme.ROW, a));
            var im = gg.aurora.PlayerPages.remoteImage(gf.preview());
            if (im != null && !im.failed() && !im.frames().isEmpty()) {
                float k = Math.max(cw / im.w(), chh / im.h()), iw = im.w() * k, ih = im.h() * k;
                g.enableScissor((int) Math.max(cx, px + 6), (int) Math.max(cy, gy), (int) Math.min(cx + cw, px + pw - 6), (int) Math.min(cy + chh, gy + gh));
                Draw.image(g, im.at(now), cx + (cw - iw) / 2, cy + (chh - ih) / 2, iw, ih, im.w(), im.h(), 0, 0, im.w(), im.h(), Draw.withAlpha(0xFFFFFF, a));
                g.disableScissor();
                g.enableScissor((int) px + 6, (int) gy, (int) (px + pw - 6), (int) (gy + gh));
            }
            if (hv) Draw.ring(g, cx, cy, cw, chh, 4, Draw.withAlpha(0xFFFFFF, 0.8f * a));
            hit(cx, Math.max(gy, cy), cw, Math.min(chh, gy + gh - cy), () -> sendGif(gf));
        }
        g.disableScissor();
        Draw.text(g, "Powered by KLIPY", px + pw - 8 - Draw.width("Powered by KLIPY", 0.6f), py + ph + 2 - 9, 0.6f, Draw.withAlpha(Theme.TEXT_MUTED, 0.8f * a));
    }

    private void sendGif(gg.aurora.Media.Gif gf) {
        if (selected == null || sendingImage) return;
        sendingImage = true;
        gifOpen = false;
        gifFocus = false;
        click(1.2f);
        gg.aurora.Media.sendGifUrl(selected, gf.url(), this::imageDone);
    }

    /** Taille d'affichage d'une image de message : dans maxW x 110, sans agrandir. */
    private static float[] imageSize(gg.aurora.Media.Image im, float maxW) {
        if (im.texture() == null) return new float[]{90, 34};
        float k = Math.min(1f, Math.min(maxW / im.w(), 110f / im.h()));
        // unités GUI : une image de 512 px ne doit pas remplir l'écran
        k = Math.min(k, 160f / Math.max(im.w(), im.h()));
        return new float[]{Math.max(8, im.w() * k), Math.max(8, im.h() * k)};
    }

    private void imageDone(String err) {
        sendingImage = false;
        if (err != null) flash(err, true);
        else chatScrollTarget = 0;
    }

    private void pickImage() {
        if (selected == null || sendingImage) return;
        click(1.1f);
        UUID to = selected;
        gg.aurora.Media.pickAndSend(to, this::imageDone);
    }

    /** Ctrl+V : image copiée (capture d'écran…) ou lien d'image -> envoyée ; sinon vrai texte collé. */
    private boolean pasteImage(String clip) {
        if (selected == null || sendingImage) return false;
        UUID to = selected;
        String link = clip == null ? "" : clip.trim();
        boolean looksImage = gg.aurora.Capes.looksLikeImageLink(link);
        if (looksImage) {
            sendingImage = true;
            gg.aurora.Media.sendLink(to, link, this::imageDone);
            return true;
        }
        if (link.isEmpty()) {
            var frames = gg.aurora.Media.clipboardImage();
            if (frames == null) return false;
            sendingImage = true;
            gg.aurora.Media.sendImage(to, frames.w(), frames.h(), frames.argb().get(0), this::imageDone);
            return true;
        }
        return false;
    }

    private static List<String> wrap(String text, float max, float scale) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String test = line.isEmpty() ? word : line + " " + word;
            if (Draw.width(test, scale) <= max || line.isEmpty()) {
                line.setLength(0);
                line.append(test);
                while (Draw.width(line.toString(), scale) > max && line.length() > 1) {
                    int cut = line.length() - 1;
                    while (cut > 1 && Draw.width(line.substring(0, cut), scale) > max) cut--;
                    out.add(line.substring(0, cut));
                    line.delete(0, cut);
                }
            } else {
                out.add(line.toString());
                line.setLength(0);
                line.append(word);
            }
        }
        if (!line.isEmpty()) out.add(line.toString());
        return out;
    }

    // ======================================================================= actions

    private void select(UUID id) {
        click(1.05f);
        selected = id.equals(selected) ? null : id;
        chatScrollTarget = 0;
        chatScroll.set(0);
        focus = selected != null ? Field.CHAT : Field.ADD;
        confirmRemoveUntil = 0;
    }

    private void sendRequest() {
        if (sending || addInput.isBlank()) {
            focus = Field.ADD;
            return;
        }
        sending = true;
        String name = addInput.trim();
        Friends.add(name, err -> {
            sending = false;
            if (err == null) {
                flash("Request sent to " + name, false);
                addInput = "";
                click(1.25f);
            } else {
                flash(err, true);
                click(0.7f);
            }
        });
    }

    private void sendChat() {
        if (selected == null || chatInput.isBlank()) return;
        String text = chatInput;
        chatInput = "";
        gg.aurora.module.Live.stoppedTyping();
        chatScrollTarget = 0;
        Friends.send(selected, text, err -> {
            if (err != null) flash(err, true);
        });
        click(1.15f);
    }

    @Override
    protected boolean clickPage(double mx, double my) {
        Field before = focus;
        focus = Field.NONE;
        // un clic referme le menu de l'en-tête ; son bouton et « Remove » le rouvrent
        menuWasOpen = menuOpen;
        menuOpen = false;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (inside(mx, my, h.x(), h.y(), h.w(), h.h())) {
                h.run().run();
                if (focus == Field.NONE && before == Field.CHAT && selected != null) focus = Field.CHAT;
                return true;
            }
        }
        if (selected == null && options.click(mx, my)) return true;
        if (selected != null) focus = Field.CHAT;
        return false;
    }

    @Override
    protected boolean onScrolled(double mx, double my, double sx, double sy) {
        if (gifOpen && inside(mx, my, rx, ry, rw, rh - 24)) {
            gifScroll -= (float) sy * 24;
            return true;
        }
        if (inside(mx, my, rx, ry, rw, rh)) {
            if (selected != null) chatScrollTarget += (float) sy * 24;
            else options.scroll(mx, my, sy);
        } else {
            scrollTarget -= (float) sy * 28;
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        String c = event.codepointAsString();
        if (gifOpen && gifFocus && event.isAllowedChatCharacter() && gifQuery.length() < 40) {
            gifQuery += c;
            gifTypedAt = System.currentTimeMillis();
            return true;
        }
        if (focus == Field.ADD && addInput.length() < 16 && c.matches("[A-Za-z0-9_]")) {
            addInput += c;
            return true;
        }
        if (focus == Field.CHAT && event.isAllowedChatCharacter() && chatInput.length() < 256) {
            chatInput += c;
            // « en train d'écrire » visible au-dessus de ma tête pour les autres joueurs du client
            gg.aurora.module.Live.typed();
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        boolean ctrl = (event.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0;
        if (gifOpen) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                gifOpen = false;
                gifFocus = false;
                return true;
            }
            if (gifFocus && key == GLFW.GLFW_KEY_BACKSPACE) {
                if (!gifQuery.isEmpty()) gifQuery = ctrl ? "" : gifQuery.substring(0, gifQuery.length() - 1);
                gifTypedAt = System.currentTimeMillis();
                return true;
            }
            if (gifFocus && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
                if (!gifs.isEmpty()) sendGif(gifs.get(0));
                return true;
            }
        }
        if (focus != Field.NONE) {
            if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (focus == Field.ADD && !addInput.isEmpty()) addInput = ctrl ? "" : addInput.substring(0, addInput.length() - 1);
                if (focus == Field.CHAT && !chatInput.isEmpty()) chatInput = ctrl ? "" : chatInput.substring(0, chatInput.length() - 1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                if (focus == Field.ADD) sendRequest();
                else sendChat();
                return true;
            }
            if (key == GLFW.GLFW_KEY_V && ctrl) {
                String clip = minecraft.keyboardHandler.getClipboard();
                if (focus == Field.CHAT && pasteImage(clip)) return true;
                if (focus == Field.CHAT && clip != null) chatInput = (chatInput + clip.replace('\n', ' ')).substring(0, Math.min(256, chatInput.length() + clip.length()));
                return true;
            }
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && menuOpen) {
            menuOpen = false;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && selected != null) {
            selected = null;
            focus = Field.ADD;
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void removed() {
        gg.aurora.module.Live.stoppedTyping();
        super.removed();
    }
}
