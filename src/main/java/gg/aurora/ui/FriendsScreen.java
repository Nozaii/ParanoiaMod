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
import net.minecraft.client.Minecraft;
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

    /** Ouvre directement la conversation avec cet ami. */
    public FriendsScreen(net.minecraft.client.gui.screens.Screen parent, UUID chatWith) {
        this(parent);
        selected = chatWith;
        if (chatWith != null) focus = Field.CHAT;
    }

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
    protected void renderPage(GuiGraphics g, int mx, int my, float a) {
        hits.clear();
        List<Friends.Friend> friends = Friends.all();
        List<Friends.Request> in = Friends.incoming(), out = Friends.outgoing();
        long online = friends.stream().filter(Friends.Friend::online).count();

        // en-tête : titre centré, état à droite (point + texte, sans cadre)
        float tx = wx + ww / 2;
        Draw.icon(g, Icons.FRIENDS, tx - Draw.width("Friends", 1.1f) / 2 - 9, wy + 16, 10, Draw.withAlpha(Theme.TEXT_DIM, a));
        Draw.centered(g, "Friends", tx + 3, wy + 11, 1.1f, Draw.withAlpha(Theme.TEXT, a));
        String st = Friends.connected ? online + " online" : Friends.status;
        int stc = Friends.connected ? 0x5EE6A8 : 0xF5B54A;
        float sw = Draw.width(st, 0.82f), sx = wx + ww - 14 - sw;
        Draw.rrect(g, sx - 9, wy + 14.5f, 5, 5, 2.5f, Draw.withAlpha(stc, a));
        Draw.text(g, st, sx, wy + 13, 0.82f, Draw.withAlpha(Theme.TEXT_DIM, a));
        Draw.rrect(g, wx + 10, wy + 31, ww - 20, 0.8f, 0.4f, Draw.withAlpha(0xFFFFFF, 0.08f * a));

        float top = wy + 38;
        lx = wx + 10;
        lw = Math.min(200, ww * 0.44f);
        rx = lx + lw + 8;
        rw = wx + ww - 10 - rx;
        ry = top;
        rh = wy + wh - 10 - top;

        // ---- ajout par pseudo : champ gris + pilule blanche
        fx = lx;
        fy = top;
        float addW = Draw.width("Add", 0.85f) + 22, fh = 18;
        fw = lw - addW - 4;
        boolean ff = focus == Field.ADD;
        Draw.rrect(g, fx, fy, fw, fh, fh / 2, Draw.withAlpha(Theme.ROW, a));
        if (ff) Draw.ring(g, fx, fy, fw, fh, fh / 2, Draw.withAlpha(0xFFFFFF, 0.45f * a));
        Draw.icon(g, Icons.PERSON, fx + 10, fy + fh / 2, 8, Draw.withAlpha(Theme.TEXT_MUTED, a));
        float tyy = fy + fh / 2 - 3.5f;
        if (addInput.isEmpty()) Draw.text(g, "Add a username…", fx + 19, tyy, 0.85f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        else Draw.text(g, addInput, fx + 19, tyy, 0.85f, Draw.withAlpha(Theme.TEXT, a));
        if (ff && caret()) Draw.rrect(g, fx + 19.5f + Draw.width(addInput, 0.85f), tyy - 0.5f, 0.8f, 8, 0.4f, Draw.withAlpha(0xFFFFFF, a));
        pointer |= inside(mx, my, fx, fy, fw, fh);
        hit(fx, fy, fw, fh, () -> focus = Field.ADD);
        pill(g, sending ? "…" : "Add", fx + fw + 4, fy, addW, fh, PRIMARY, mx, my, a, this::sendRequest);
        if (message != null && time() - messageAt < 4f) {
            float e = Draw.clamp01(Math.min((time() - messageAt) * 6, (4f - (time() - messageAt)) * 3));
            Draw.text(g, message, fx + 4, fy + fh + 3, 0.75f, Draw.withAlpha(messageError ? 0xF2545B : 0x5EE6A8, e * a));
        }

        // ---- onglets : piste grise, sélection en pilule blanche (comme SubScreen.tabs)
        float ty = top + 32, tw = lw / 2, th = 18;
        tabSlide.update(dt, tab);
        Draw.rrect(g, lx, ty, lw, th, th / 2, Draw.withAlpha(Theme.ROW, a));
        Draw.rrect(g, lx + 2 + tabSlide.value * (tw - 2), ty + 2, tw - 2, th - 4, (th - 4) / 2, Draw.withAlpha(0xFFFFFF, 0.95f * a));
        String[] labels = {"Friends  " + friends.size(), "Requests"};
        for (int i = 0; i < 2; i++) {
            float x = lx + i * tw;
            boolean hv = inside(mx, my, x, ty, tw, th);
            pointer |= hv && i != tab;
            float off = i == 1 && !in.isEmpty() ? 6 : 0;
            Draw.centered(g, labels[i], x + tw / 2 - off, ty + th / 2 - 3.5f, 0.82f,
                    Draw.withAlpha(i == tab ? 0x000000 : hv ? Theme.TEXT : Theme.TEXT_DIM, a));
            if (i == 1 && !in.isEmpty()) {
                // demandes reçues en attente : pastille rouge (état réel)
                float bxx = x + tw / 2 + Draw.width(labels[i], 0.82f) / 2 - 2;
                Draw.rrect(g, bxx, ty + th / 2 - 5, 10, 10, 5, Draw.withAlpha(0xE5484D, a));
                Draw.centered(g, String.valueOf(in.size()), bxx + 5, ty + th / 2 - 3, 0.65f, Draw.withAlpha(0xFFFFFF, a));
            }
            int ii = i;
            hit(x, ty, tw, th, () -> {
                if (tab != ii) {
                    click(1.05f);
                    tab = ii;
                    scrollTarget = 0;
                    shownAt = System.nanoTime();
                }
            });
        }

        // ---- liste : lignes à plat, sans cadre
        ly = ty + th + 6;
        lh = wy + wh - 10 - ly;
        g.enableScissor((int) lx, (int) ly, (int) Math.ceil(lx + lw), (int) Math.ceil(ly + lh));
        float content = tab == 0 ? friendList(g, friends, mx, my, a) : requestList(g, in, out, mx, my, a);
        g.disableScissor();
        float maxScroll = Math.max(0, content - lh + 6);
        scrollTarget = Math.max(0, Math.min(maxScroll, scrollTarget));
        scroll.update(dt, scrollTarget);

        // ---- panneau de droite : bloc plat
        Draw.rrect(g, rx, ry, rw, rh, 10, Draw.withAlpha(Theme.TILE, a));
        Friends.Friend sel = selected == null ? null : Friends.get(selected);
        if (sel != null) conversation(g, sel, mx, my, a);
        else {
            Draw.text(g, "Settings", rx + 10, ry + 9, 0.85f, Draw.withAlpha(Theme.TEXT_DIM, a));
            options.render(g, rx, ry + 18, rw, rh - 22, mx, my, a);
        }
    }

    private static final int PRIMARY = 0, SECONDARY = 1, DANGER = 2;
    private final Map<String, Spring> pillHover = new HashMap<>();

    /** Pilule DA : blanche texte noir (principale), grise (secondaire) ; DANGER = grise, rouge au survol. */
    private void pill(GuiGraphics g, String label, float x, float y, float w, float h, int kind, int mx, int my, float a, Runnable run) {
        boolean hov = run != null && inside(mx, my, x, y, w, h);
        pointer |= hov;
        Spring s = pillHover.computeIfAbsent(label, k -> Motion.hover(0));
        s.update(dt, hov ? 1 : 0);
        float e = s.value;
        int fill = kind == PRIMARY ? Draw.lerpColor(0xFFFFFF, 0xDADADA, e)
                : kind == DANGER ? Draw.lerpColor(Theme.ROW_HOVER, 0xE5484D, e) : Draw.lerpColor(Theme.ROW_HOVER, 0x3A3A3A, e);
        int fg = run == null ? Theme.TEXT_MUTED : kind == PRIMARY ? 0x000000 : kind == DANGER ? Draw.lerpColor(Theme.TEXT_DIM, 0xFFFFFF, e) : Theme.TEXT;
        Draw.rrect(g, x, y, w, h, h / 2, Draw.withAlpha(fill, a));
        Draw.centered(g, label, x + w / 2, y + h / 2 - 3.5f, 0.82f, Draw.withAlpha(fg, a));
        if (run != null) hit(x, y, w, h, run);
    }

    private boolean caret() {
        return (System.currentTimeMillis() / 530) % 2 == 0;
    }

    private float rowAnim(int i) {
        float t = (System.nanoTime() - shownAt) / 1e9f;
        return animated() ? Draw.easeOutCubic((t - Math.min(i, 10) * 0.04f) / 0.35f) : 1;
    }

    private void avatar(GuiGraphics g, UUID id, String name, float x, float y, float a) {
        face(g, id, name, x, y, 16, a);
    }

    /** Tête du joueur (skin de la partie, sinon celui du service), ou son initiale sur l'accent tant qu'on ne l'a pas. */
    static void face(GuiGraphics g, UUID id, String name, float x, float y, int size, float a) {
        Minecraft mc = Minecraft.getInstance();
        PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(id);
        if (info != null) {
            PlayerFaceRenderer.draw(g, info.getSkin(), (int) x, (int) y, size);
        } else {
            Draw.rrect(g, x, y, size, size, size * 0.3f, Draw.withAlpha(Draw.lerpColor(Theme.accent(), Theme.TILE, 0.45f), a));
            var skin = Friends.skin(id, name);
            if (skin != null) PlayerFaceRenderer.draw(g, skin, (int) x, (int) y, size);
            else Draw.centered(g, name.substring(0, 1).toUpperCase(Locale.ROOT), x + size / 2f, y + size / 2f - 4, 0.95f, Draw.withAlpha(Theme.TEXT, a));
        }
    }

    static Component styledName(UUID id, String name) {
        NametagStyle st = NametagSync.get(id);
        return st != null ? NameStyler.gradient(name, st, Style.EMPTY.withFont(Draw.UI_FONT), NameStyler.time()) : Draw.ui(name);
    }

    private float friendList(GuiGraphics g, List<Friends.Friend> list, int mx, int my, float a) {
        if (list.isEmpty()) {
            Draw.icon(g, Icons.FRIENDS, lx + lw / 2, ly + lh / 2 - 16, 20, Draw.withAlpha(Theme.TEXT_MUTED, a));
            Draw.centered(g, "No friends yet", lx + lw / 2, ly + lh / 2 + 2, 0.85f, Draw.withAlpha(Theme.TEXT_DIM, a));
            Draw.centered(g, "Add a player who has the mod", lx + lw / 2, ly + lh / 2 + 13, 0.75f, Draw.withAlpha(Theme.TEXT_MUTED, a));
            return 0;
        }
        List<Friends.Friend> sorted = new ArrayList<>(list);
        sorted.sort((p, q) -> p.online() != q.online() ? (p.online() ? -1 : 1) : p.name().compareToIgnoreCase(q.name()));
        float rowH = 32, gap = 4;
        for (int i = 0; i < sorted.size(); i++) {
            Friends.Friend f = sorted.get(i);
            float y = ly + i * (rowH + gap) - scroll.value;
            if (y + rowH < ly || y > ly + lh) continue;
            float e = rowAnim(i), ra = a * e, x = lx + (1 - e) * 12, w = lw;
            boolean hv = inside(mx, my, x, y, w, rowH) && my >= ly && my < ly + lh;
            pointer |= hv;
            boolean isSel = f.id().equals(selected);
            Spring hs = rowHover.computeIfAbsent(f.id(), k -> Motion.hover(0));
            hs.update(dt, hv ? 1 : 0);
            // chaque ami = panneau plein incrusté (comme la carte de l'écran titre) ; survol / sélection = liseré clair
            int fill = isSel ? Theme.ROW_HOVER : Draw.lerpColor(Theme.ROW, Theme.ROW_HOVER, hs.value);
            Draw.rrect(g, x, y, w, rowH, 10, Draw.withAlpha(fill, ra));
            float ring = isSel ? 0.55f : 0.4f * hs.value;
            if (ring > 0.01f) Draw.ring(g, x, y, w, rowH, 10, Draw.withAlpha(0xFFFFFF, ring * ra));
            float s = 20, hx = x + 6, hy = y + (rowH - s) / 2;
            face(g, f.id(), f.name(), hx, hy, (int) s, ra);
            if (f.online()) {
                Draw.rrect(g, hx + s - 6, hy + s - 6, 9, 9, 4.5f, Draw.withAlpha(fill, ra));
                Draw.rrect(g, hx + s - 5, hy + s - 5, 7, 7, 3.5f, Draw.withAlpha(0x5EE6A8, ra));
            }
            float tx = hx + s + 9;
            int unread = Friends.unread(f.id());
            String u = unread > 9 ? "9+" : String.valueOf(unread);
            float uw = unread > 0 ? Math.max(12, Draw.width(u, 0.72f) + 7) : 0;
            float tw = x + w - tx - 8 - (unread > 0 ? uw + 6 : 0);
            Component nm = styledName(f.id(), f.name());
            Draw.text(g, Draw.width(nm, 1f) <= tw ? nm : Draw.ui(Draw.fit(f.name(), 1f, tw)), tx, y + rowH / 2 - 9.5f, 1f, Draw.withAlpha(Theme.TEXT, ra));
            // sous-titre : le serveur s'il est partagé, sinon l'état
            String sub = f.online() ? (f.server() != null && !f.server().isEmpty() ? f.server() : "Online") : Friends.lastSeen(f);
            int subCol = f.online() ? (f.server() != null && !f.server().isEmpty() ? Theme.TEXT_DIM : 0x5EE6A8) : Theme.TEXT_MUTED;
            Draw.text(g, Draw.fit(sub, 0.85f, tw), tx, y + rowH / 2 + 1.5f, 0.85f, Draw.withAlpha(subCol, ra));
            if (unread > 0) {
                Draw.rrect(g, x + w - 8 - uw, y + rowH / 2 - 5.5f, uw, 11, 5.5f, Draw.withAlpha(Theme.accent(), ra));
                Draw.centered(g, u, x + w - 8 - uw / 2, y + rowH / 2 - 3.3f, 0.72f, Draw.withAlpha(0xFFFFFF, ra));
            }
            UUID id = f.id();
            hit(x, y, w, rowH, () -> {
                if (my >= ly && my < ly + lh) select(id);
            });
        }
        return sorted.size() * (rowH + gap);
    }

    /** Bouton rond d'une demande : blanc (accepter) ou gris, rouge au survol (refuser / annuler). */
    private void roundButton(GuiGraphics g, float x, float y, boolean accept, int mx, int my, float a, Runnable run) {
        boolean h = inside(mx, my, x, y, 16, 16);
        pointer |= h;
        int fill = accept ? (h ? 0xDADADA : 0xFFFFFF) : h ? 0xE5484D : Theme.ROW_HOVER;
        Draw.rrect(g, x, y, 16, 16, 8, Draw.withAlpha(fill, a));
        if (accept) Draw.icon(g, Icons.CHECK, x + 8, y + 8, 8, Draw.withAlpha(0x000000, a));
        else Draw.centered(g, "×", x + 8, y + 3.6f, 1f, Draw.withAlpha(h ? 0xFFFFFF : Theme.TEXT_DIM, a));
        hit(x, y, 16, 16, run);
    }

    private float requestList(GuiGraphics g, List<Friends.Request> in, List<Friends.Request> out, int mx, int my, float a) {
        float y = ly - scroll.value, rowH = 28;
        int i = 0;
        Draw.text(g, "Received", lx + 6, y + 3, 0.68f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        y += 14;
        if (in.isEmpty()) {
            Draw.text(g, "No requests received", lx + 6, y + 2, 0.75f, Draw.withAlpha(Theme.TEXT_DIM, a));
            y += 16;
        }
        for (Friends.Request r : in) {
            float e = rowAnim(i++), ra = a * e, x = lx + (1 - e) * 12, w = lw;
            Draw.rrect(g, x, y, w, rowH, 8, Draw.withAlpha(Theme.ROW, ra));
            avatar(g, r.id(), r.name(), x + 6, y + 6, ra);
            Draw.text(g, styledName(r.id(), r.name()), x + 29, y + 5.3f, 0.92f, Draw.withAlpha(Theme.TEXT, ra));
            Draw.text(g, "Wants to be your friend", x + 29, y + 16, 0.72f, Draw.withAlpha(Theme.TEXT_MUTED, ra));
            roundButton(g, x + w - 44, y + 6, true, mx, my, ra, () -> Friends.respond(r.id(), true, err -> {
                flash(err == null ? r.name() + " is now your friend" : err, err != null);
                click(err == null ? 1.3f : 0.7f);
            }));
            roundButton(g, x + w - 24, y + 6, false, mx, my, ra, () -> Friends.respond(r.id(), false, err -> {
                flash(err == null ? "Request from " + r.name() + " ignored" : err, err != null);
                click(0.85f);
            }));
            y += rowH + 2;
        }
        y += 8;
        Draw.text(g, "Sent", lx + 6, y + 3, 0.68f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        y += 14;
        if (out.isEmpty()) {
            Draw.text(g, "No pending requests", lx + 6, y + 2, 0.75f, Draw.withAlpha(Theme.TEXT_DIM, a));
            y += 16;
        }
        for (Friends.Request r : out) {
            float e = rowAnim(i++), ra = a * e, x = lx + (1 - e) * 12, w = lw;
            avatar(g, r.id(), r.name(), x + 6, y + 6, ra);
            Draw.text(g, r.name(), x + 29, y + 5.3f, 0.92f, Draw.withAlpha(Theme.TEXT, ra));
            Draw.text(g, "Pending", x + 29, y + 16, 0.72f, Draw.withAlpha(0xF5B54A, ra));
            roundButton(g, x + w - 24, y + 6, false, mx, my, ra, () -> {
                Friends.remove(r.id());
                flash("Request to " + r.name() + " cancelled", false);
                click(0.85f);
            });
            y += rowH + 2;
        }
        return y + scroll.value - ly;
    }

    private void conversation(GuiGraphics g, Friends.Friend f, int mx, int my, float a) {
        Friends.viewing = f.id();
        Friends.viewingAt = System.currentTimeMillis();
        Friends.markRead(f.id());
        Friends.loadHistory(f.id());
        // en-tête : avatar, nom, état ; actions à droite (une seule pilule blanche : l'action principale)
        float hx = rx + 10, hy = ry + 8;
        // tête 22 px + pastille de présence, nom, puis serveur (ou dernière connexion)
        face(g, f.id(), f.name(), hx, hy - 2, 22, a);
        if (f.online()) {
            Draw.rrect(g, hx + 16, hy + 14, 9, 9, 4.5f, Draw.withAlpha(Theme.TILE, a));
            Draw.rrect(g, hx + 17, hy + 15, 7, 7, 3.5f, Draw.withAlpha(0x5EE6A8, a));
        }
        Draw.text(g, styledName(f.id(), f.name()), hx + 29, hy - 1.5f, 1f, Draw.withAlpha(Theme.TEXT, a));
        boolean onServer = f.online() && f.server() != null && !f.server().isEmpty();
        String seen = (onServer ? f.server() : Friends.lastSeen(f)) + (f.discord() == null || f.discord().isEmpty() ? "" : "  ·  Discord " + f.discord());
        Draw.text(g, seen, hx + 29, hy + 10, 0.85f, Draw.withAlpha(onServer ? Theme.TEXT_DIM : f.online() ? 0x5EE6A8 : Theme.TEXT_MUTED, a));
        float bh = 16, by = hy + 1, bx = rx + rw - 10;
        boolean confirm = System.currentTimeMillis() < confirmRemoveUntil;
        String rl = confirm ? "Confirm?" : "Remove";
        float rwid = Draw.width(rl, 0.82f) + 18;
        bx -= rwid;
        pill(g, rl, bx, by, rwid, bh, DANGER, mx, my, a, () -> {
            if (System.currentTimeMillis() < confirmRemoveUntil) {
                Friends.remove(f.id());
                flash(f.name() + " removed from your friends", false);
                selected = null;
                click(0.7f);
            } else {
                confirmRemoveUntil = System.currentTimeMillis() + 3000;
                click(0.9f);
            }
        });
        float pw = Draw.width("Profile", 0.82f) + 18;
        bx -= pw + 4;
        pill(g, "Profile", bx, by, pw, bh, SECONDARY, mx, my, a, () -> minecraft.setScreen(ProfileScreen.open(host(), f.id())));
        // action principale : rejoindre (invité ou serveur) sinon inviter dans mon monde
        String main = null;
        Runnable mainRun = null;
        if (gg.aurora.Host.invitedBy(f.id())) {
            main = "Join world";
            mainRun = () -> gg.aurora.Host.join(f.id());
        } else if (f.server() != null) {
            main = "Join";
            mainRun = () -> Friends.join(f);
        } else if (gg.aurora.Host.canHost() && f.online()) {
            boolean done = gg.aurora.Host.invited(f.id());
            main = done ? "Invited" : "Invite";
            mainRun = done ? null : () -> gg.aurora.Host.invite(f, err ->
                    flash(err == null ? f.name() + " invited to your world" : err, err != null));
        }
        if (main != null) {
            float mw = Draw.width(main, 0.82f) + 18;
            bx -= mw + 4;
            pill(g, main, bx, by, mw, bh, PRIMARY, mx, my, a, mainRun);
        }
        Draw.rrect(g, rx + 10, ry + 32, rw - 20, 0.8f, 0.4f, Draw.withAlpha(0xFFFFFF, 0.07f * a));

        // messages : les miens en violet plein à droite, les siens en gris à gauche ; resserrés par auteur
        float iy = ry + rh - 26, cy = ry + 36, ch = iy - 4 - cy;
        List<Friends.Message> msgs = Friends.chat(f.id());
        float maxW = rw * 0.7f;
        List<Laid> laid = new ArrayList<>();
        float total = 0;
        for (int k = 0; k < msgs.size(); k++) {
            Friends.Message m = msgs.get(k);
            float gapAfter = k + 1 < msgs.size() && msgs.get(k + 1).mine() == m.mine() ? 2 : 7;
            String img = gg.aurora.Media.imageId(m.text());
            if (img != null) {
                float[] sz = imageSize(gg.aurora.Media.image(img), maxW - 8);
                laid.add(new Laid(m, null, img, sz, gapAfter));
                total += sz[1] + 14 + gapAfter;
                continue;
            }
            List<String> lines = wrap(m.text(), maxW - 16, 0.85f);
            laid.add(new Laid(m, lines, null, null, gapAfter));
            total += lines.size() * 9 + 14 + gapAfter;
        }
        float maxScroll = Math.max(0, total - ch + 4);
        chatScrollTarget = Math.max(0, Math.min(maxScroll, chatScrollTarget));
        chatScroll.update(dt, chatScrollTarget);
        g.enableScissor((int) rx, (int) cy, (int) Math.ceil(rx + rw), (int) Math.ceil(cy + ch));
        if (msgs.isEmpty()) {
            Draw.centered(g, "No messages with " + f.name() + " yet", rx + rw / 2, cy + ch / 2 - 4, 0.85f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        }
        float y = cy + 2 + Math.max(0, ch - total - 4) - (maxScroll - chatScroll.value);
        int mineBg = Theme.accent(), theirBg = Theme.ROW_HOVER;
        for (Laid o : laid) {
            Friends.Message m = o.m();
            String tm = Friends.time(m.created());
            if (o.lines() == null) {
                // image : vignette dans une bulle, heure dessous
                float[] sz = o.size();
                gg.aurora.Media.Image im = gg.aurora.Media.image(o.img());
                float bw = sz[0] + 8, bhh = sz[1] + 14;
                float ibx = m.mine() ? rx + rw - 10 - bw : rx + 10;
                Draw.rrect(g, ibx, y, bw, bhh, 9, Draw.withAlpha(m.mine() ? mineBg : theirBg, a));
                if (im.texture() != null) {
                    Draw.image(g, im.at(System.currentTimeMillis()), ibx + 4, y + 4, sz[0], sz[1], im.w(), im.h(), 0, 0, im.w(), im.h(), Draw.withAlpha(0xFFFFFF, a));
                } else {
                    Draw.centered(g, im.failed() ? "Picture expired" : "Loading…", ibx + bw / 2, y + 4 + sz[1] / 2 - 3, 0.75f,
                            Draw.withAlpha(0xFFFFFF, 0.7f * a));
                }
                Draw.text(g, tm, ibx + bw - 6 - Draw.width(tm, 0.6f), y + bhh - 7, 0.6f, Draw.withAlpha(0xFFFFFF, 0.6f * a));
                y += bhh + o.gap();
                continue;
            }
            List<String> lines = o.lines();
            float w = 0;
            for (String l : lines) w = Math.max(w, Draw.width(l, 0.85f));
            w = Math.max(w + 16, Draw.width(tm, 0.6f) + 16);
            float h = lines.size() * 9 + 14;
            float x = m.mine() ? rx + rw - 10 - w : rx + 10;
            Draw.rrect(g, x, y, w, h, 9, Draw.withAlpha(m.mine() ? mineBg : theirBg, a));
            float ly2 = y + 4.5f;
            for (String l : lines) {
                Draw.text(g, l, x + 8, ly2, 0.85f, Draw.withAlpha(0xFFFFFF, a));
                ly2 += 9;
            }
            Draw.text(g, tm, x + w - 7 - Draw.width(tm, 0.6f), y + h - 7.5f, 0.6f, Draw.withAlpha(0xFFFFFF, 0.6f * a));
            y += h + o.gap();
        }
        g.disableScissor();

        // saisie : une seule barre (texte, GIF, image) + bouton d'envoi rond blanc
        float barH = 20, sendW = 20, bxx = rx + 10, bw = rw - 20 - sendW - 4;
        boolean fc = focus == Field.CHAT;
        Draw.rrect(g, bxx, iy, bw, barH, barH / 2, Draw.withAlpha(Theme.ROW, a));
        if (fc) Draw.ring(g, bxx, iy, bw, barH, barH / 2, Draw.withAlpha(0xFFFFFF, 0.4f * a));
        // boutons intégrés à droite de la barre
        float px = bxx + bw - 4 - 16;
        boolean ph = inside(mx, my, px, iy + 2, 16, barH - 4);
        pointer |= ph;
        if (ph) Draw.rrect(g, px, iy + 2, 16, barH - 4, (barH - 4) / 2, Draw.withAlpha(Theme.ROW_HOVER, a));
        Draw.centered(g, sendingImage ? "…" : "+", px + 8, iy + barH / 2 - 4.5f, 1f, Draw.withAlpha(ph ? Theme.TEXT : Theme.TEXT_DIM, a));
        hit(px, iy + 2, 16, barH - 4, this::pickImage);
        float gw = Draw.width("GIF", 0.72f) + 10, gbx = px - 2 - gw;
        boolean gh = inside(mx, my, gbx, iy + 2, gw, barH - 4);
        pointer |= gh;
        if (gifOpen || gh) Draw.rrect(g, gbx, iy + 2, gw, barH - 4, (barH - 4) / 2, Draw.withAlpha(gifOpen ? 0xFFFFFF : Theme.ROW_HOVER, a));
        Draw.centered(g, "GIF", gbx + gw / 2, iy + barH / 2 - 3, 0.72f, Draw.withAlpha(gifOpen ? 0x000000 : gh ? Theme.TEXT : Theme.TEXT_DIM, a));
        hit(gbx, iy + 2, gw, barH - 4, this::toggleGifs);
        float textW = gbx - 4 - (bxx + 10);
        String shown = chatInput;
        while (!shown.isEmpty() && Draw.width(shown, 0.82f) > textW) shown = shown.substring(1);
        float tyy = iy + barH / 2 - 3.5f;
        if (chatInput.isEmpty()) Draw.text(g, Draw.fit("Message " + f.name(), 0.82f, textW), bxx + 10, tyy, 0.82f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        else Draw.text(g, shown, bxx + 10, tyy, 0.82f, Draw.withAlpha(Theme.TEXT, a));
        if (fc && caret()) Draw.rrect(g, bxx + 10.5f + Draw.width(shown, 0.82f), tyy - 0.5f, 0.8f, 8, 0.4f, Draw.withAlpha(0xFFFFFF, a));
        pointer |= inside(mx, my, bxx, iy, gbx - bxx, barH);
        hit(bxx, iy, gbx - bxx, barH, () -> focus = Field.CHAT);
        if (ph) {
            String tip = "Send a picture  ·  Ctrl+V pastes a copied picture or link";
            float tw = Draw.width(tip, 0.72f) + 10;
            Draw.rrect(g, px + 16 - tw, iy - 15, tw, 12, 4, Draw.withAlpha(0x0A0A0A, 0.96f * a));
            Draw.text(g, tip, px + 21 - tw, iy - 12, 0.72f, Draw.withAlpha(Theme.TEXT, a));
        }
        if (gifOpen) gifPanel(g, mx, my, a, iy);
        float sx = bxx + bw + 4;
        boolean can = !chatInput.isBlank();
        boolean sh = can && inside(mx, my, sx, iy, sendW, barH);
        pointer |= sh;
        Draw.rrect(g, sx, iy, sendW, barH, barH / 2, Draw.withAlpha(can ? (sh ? 0xDADADA : 0xFFFFFF) : Theme.ROW, a));
        Draw.icon(g, Icons.CHEVRONS, sx + sendW / 2, iy + barH / 2, 8, Draw.withAlpha(can ? 0x000000 : Theme.TEXT_MUTED, a));
        hit(sx, iy, sendW, barH, this::sendChat);
    }

    /** A chat message laid out for this frame: wrapped text lines, or an image id with its display size; gap below it. */
    private record Laid(Friends.Message m, List<String> lines, String img, float[] size, float gap) {}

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
        float pw = rw - 20, ph = Math.min(150, rh - 60), px = rx + 10, py = iy - 4 - ph;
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
