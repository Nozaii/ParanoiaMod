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
    private enum Field { NONE, ADD, CHAT, SEARCH }

    private Field focus = Field.NONE;
    private String addInput = "", chatInput = "";
    private boolean sending;
    private String message;
    private boolean messageError;
    private float messageAt = -10;

    private int tab; // 0 = discussions, 1 = demandes, 2 = réglages
    private final Spring tabSlide = Motion.slide(0);
    private UUID selected;
    private long confirmRemoveUntil;
    private UUID confirmRemoveId;
    private boolean searchOpen;
    private String searchInput = "";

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
        focus = Field.CHAT;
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
                new Rows.Toggle("Star in front of friends", "Tab and nametags", () -> Settings.friendStar, v -> Settings.friendStar = v),
                new Rows.Button("Link my Discord account", "Friends see your Discord name", Icons.FRIENDS, Friends::linkDiscord),
                new Rows.Button("Unlink Discord", null, Icons.TRASH, Friends::unlinkDiscord)));
        Friends.sync(false);
    }

    public void debugMenu(UUID id) {
        Friends.Friend f = Friends.get(id);
        if (f != null) openMenu(f, rx + rw - 136, ry + 23);
    }

    public void debugSearch(String q) {
        searchOpen = true;
        searchInput = q;
        focus = Field.SEARCH;
    }

    public void debugSelect(UUID id) {
        select(id);
    }

    @Override
    public boolean consumesEscape() {
        return selected != null || gifOpen || menuFor != null || searchOpen;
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

    @Override
    protected float maxW() {
        return 620;
    }

    @Override
    protected float maxH() {
        return 370;
    }

    private static final float RAIL = 56;
    private static final String[] PAGES = {"Chats", "Requests", "Settings"};
    private static final String[] PAGE_ICONS = {Icons.FRIENDS, Icons.HEART, Icons.GEAR};
    private final Spring railY = Motion.slide(-1);

    @Override
    protected void renderPage(GuiGraphics g, int mx, int my, float a) {
        hits.clear();
        rowAt = null;
        List<Friends.Friend> friends = Friends.all();
        List<Friends.Request> in = Friends.incoming(), out = Friends.outgoing();

        drawRail(g, in.size(), mx, my, a);

        // proportions de la référence Essential (616 px de haut -> 370 unités, x0.6) : deux panneaux à plat,
        // bandeau d'en-tête de 26, lignes de 35, têtes de 22, saisie pleine largeur ; couleurs et polices Paranoia
        float px = wx + RAIL + 4, pw = wx + ww - 6 - px, top = wy + 6, ph = wh - 12;
        if (tab == 0) {
            lx = px;
            lw = Math.max(150, Math.min(190, ww * 0.263f));
            rx = lx + lw + 4;
            rw = px + pw - rx;
            ry = top;
            rh = ph;
            panel(g, lx, top, lw, ph, a);
            panel(g, rx, ry, rw, rh, a);
            long online = friends.stream().filter(Friends.Friend::online).count();
            // en-tête comme Essential : ajouter (accent), héberger, rechercher ; la recherche remplace le titre
            float hb = lx + lw - 6 - 16;
            iconButton(g, Icons.PERSON, hb, top + 5, ACCENT, mx, my, a, () -> {
                tab = 1;
                scrollTarget = 0;
                shownAt = System.nanoTime();
                focus = Field.ADD;
            });
            hb -= 20;
            if (gg.aurora.Host.available()) {
                iconButton(g, Icons.GLOBE, hb, top + 5, PLAIN, mx, my, a, () -> minecraft.setScreen(new HostScreen(this)));
                hb -= 20;
            }
            iconButton(g, searchOpen ? Icons.ARROW_LEFT : Icons.SEARCH, hb, top + 5, PLAIN, mx, my, a, () -> {
                searchOpen = !searchOpen;
                searchInput = "";
                focus = searchOpen ? Field.SEARCH : selected != null ? Field.CHAT : Field.NONE;
                scrollTarget = 0;
            });
            if (searchOpen) {
                float sfx = lx + 6, sfw = hb - 4 - sfx;
                boolean sf = focus == Field.SEARCH;
                Draw.rrect(g, sfx, top + 5, sfw, 16, 5, Draw.withAlpha(Theme.ROW, a));
                Draw.ring(g, sfx, top + 5, sfw, 16, 5, Draw.withAlpha(0xFFFFFF, (sf ? 0.35f : 0.08f) * a));
                Draw.icon(g, Icons.SEARCH, sfx + 9, top + 13, 7, Draw.withAlpha(Theme.TEXT_MUTED, a));
                String shownS = searchInput;
                while (!shownS.isEmpty() && Draw.width(shownS, 0.8f) > sfw - 24) shownS = shownS.substring(1);
                if (searchInput.isEmpty()) Draw.text(g, "Search friends", sfx + 17, top + 9.6f, 0.8f, Draw.withAlpha(Theme.TEXT_MUTED, a));
                else Draw.text(g, shownS, sfx + 17, top + 9.6f, 0.8f, Draw.withAlpha(Theme.TEXT, a));
                if (sf && caret()) Draw.rrect(g, sfx + 17.5f + Draw.width(shownS, 0.8f), top + 9, 0.8f, 8, 0.4f, Draw.withAlpha(0xFFFFFF, a));
                pointer |= inside(mx, my, sfx, top + 5, sfw, 16);
                hit(sfx, top + 5, sfw, 16, () -> focus = Field.SEARCH);
                Draw.rect(g, lx, top + BAND, lw, 0.5f, Draw.withAlpha(0xFFFFFF, 0.06f * a));
            } else header(g, "Friends", null, lx, top, lw, a);
            // filtres texte sous l'en-tête
            float fxx = lx + 9;
            for (int i = 0; i < 2; i++) {
                boolean on = (i == 1) == onlineOnly;
                String label = (i == 0 ? "All " : "Online ") + (i == 0 ? friends.size() : online);
                float tw = Draw.width(label, 0.8f);
                boolean hv = inside(mx, my, fxx - 3, top + 28, tw + 6, 18);
                pointer |= hv;
                Draw.text(g, label, fxx, top + 33.5f, 0.8f, Draw.withAlpha(on ? Theme.accent() : hv ? Theme.TEXT : Theme.TEXT_MUTED, a));
                boolean v = i == 1;
                hit(fxx - 3, top + 28, tw + 6, 18, () -> {
                    if (onlineOnly != v) click(1.05f);
                    onlineOnly = v;
                    scrollTarget = 0;
                });
                fxx += tw + 12;
            }
            if (!Friends.connected) Draw.text(g, Draw.fit(Friends.status, 0.7f, lx + lw - 8 - fxx), fxx, top + 34, 0.7f, Draw.withAlpha(0xF2545B, a));
            ly = top + 49;
            lh = top + ph - 4 - ly;
            g.enableScissor((int) lx, (int) ly, (int) Math.ceil(lx + lw), (int) Math.ceil(ly + lh));
            String q = searchOpen ? searchInput.toLowerCase(Locale.ROOT) : "";
            float content = friendList(g, friends.stream().filter(f -> (!onlineOnly || f.online()) && f.name().toLowerCase(Locale.ROOT).contains(q)).toList(), mx, my, a);
            g.disableScissor();
            clampListScroll(content);
            Friends.Friend sel = selected == null ? null : Friends.get(selected);
            if (sel != null) conversation(g, sel, mx, my, a);
            else emptyState(g, Icons.FRIENDS, friends.isEmpty() ? "No friends yet" : "Pick a friend",
                    friends.isEmpty() ? "Add one with the button at the top left" : "Your messages show up here", rx + rw / 2, ry + rh / 2, a);
        } else if (tab == 1) {
            panel(g, px, top, pw, ph, a);
            lx = px + 4;
            lw = pw - 8;
            header(g, "Requests", in.isEmpty() ? "Add players who have the mod" : in.size() + " waiting for your answer", px, top, pw, a);
            // ajout par pseudo, dans le bandeau
            float addW = Draw.width("Send", 0.8f) + 30, fh = 16;
            fw = Math.min(190, pw * 0.36f);
            fx = px + pw - 6 - addW - 4 - fw;
            fy = top + 5;
            boolean ff = focus == Field.ADD;
            Draw.rrect(g, fx, fy, fw, fh, fh / 2, Draw.withAlpha(Theme.ROW, a));
            Draw.ring(g, fx, fy, fw, fh, fh / 2, Draw.withAlpha(0xFFFFFF, (ff ? 0.45f : 0.08f) * a));
            Draw.icon(g, Icons.PERSON, fx + 10, fy + fh / 2, 8, Draw.withAlpha(Theme.TEXT_MUTED, a));
            float tyy = fy + fh / 2 - 3.4f;
            String shown = addInput;
            while (!shown.isEmpty() && Draw.width(shown, 0.8f) > fw - 26) shown = shown.substring(1);
            if (addInput.isEmpty()) Draw.text(g, "Add a username", fx + 19, tyy, 0.8f, Draw.withAlpha(Theme.TEXT_MUTED, a));
            else Draw.text(g, shown, fx + 19, tyy, 0.8f, Draw.withAlpha(Theme.TEXT, a));
            if (ff && caret()) Draw.rrect(g, fx + 19.5f + Draw.width(shown, 0.8f), tyy - 0.5f, 0.8f, 8, 0.4f, Draw.withAlpha(0xFFFFFF, a));
            pointer |= inside(mx, my, fx, fy, fw, fh);
            hit(fx, fy, fw, fh, () -> focus = Field.ADD);
            pill(g, sending ? "…" : "Send", Icons.CHEVRONS, fx + fw + 4, fy, addW, fh, PRIMARY, mx, my, a, this::sendRequest);
            ly = top + 30;
            lh = top + ph - 4 - ly;
            g.enableScissor((int) lx, (int) ly, (int) Math.ceil(lx + lw), (int) Math.ceil(ly + lh));
            float content = requestList(g, in, out, mx, my, a);
            g.disableScissor();
            clampListScroll(content);
        } else {
            panel(g, px, top, pw, ph, a);
            rx = px;
            rw = pw;
            ry = top + 27;
            rh = top + ph - ry;
            header(g, "Settings", "What your friends see, and what notifies you", px, top, pw, a);
            options.render(g, px, ry, pw, rh, mx, my, a);
        }
        if (menuFor != null && tab == 0) drawMenu(g, mx, my, a);
        if (message != null && time() - messageAt < 4f) {
            float e = Draw.clamp01(Math.min((time() - messageAt) * 6, (4f - (time() - messageAt)) * 3));
            String msg = Draw.fit(message, 0.75f, 260);
            float mw = Draw.width(msg, 0.75f) + 16, mxx = wx + RAIL + (ww - RAIL) / 2 - mw / 2, myy = wy + wh - 40;
            Draw.rrect(g, mxx, myy, mw, 16, 8, Draw.withAlpha(0x0A0A0A, 0.95f * e * a));
            Draw.centered(g, msg, mxx + mw / 2, myy + 4.6f, 0.75f, Draw.withAlpha(messageError ? 0xF2545B : 0x5EE6A8, e * a));
        }
    }

    // ---- menu d'actions d'un ami (« ⋯ » ou clic droit), comme le menu ≡ d'Essential
    private record Item(String label, String icon, boolean danger, Runnable run, boolean keepOpen) {}

    private UUID menuFor;
    private float menuX, menuY, menuW, menuH;
    private Hit rowAt;

    private void openMenu(Friends.Friend f, float x, float y) {
        click(1.05f);
        menuFor = f.id();
        menuX = x;
        menuY = y;
        confirmRemoveId = null;
    }

    private void invite(Friends.Friend f) {
        String where = gg.aurora.Host.serverAddress() != null ? "this server" : "your world";
        gg.aurora.Host.invite(f, err -> flash(err == null ? f.name() + " invited to " + where : err, err != null));
    }

    private List<Item> actions(Friends.Friend f) {
        List<Item> out = new ArrayList<>();
        if (!f.id().equals(selected)) out.add(new Item("Message", Icons.PENCIL, false, () -> select(f.id()), false));
        if (gg.aurora.Host.invitedBy(f.id())) out.add(new Item("Join their world", Icons.SHARE, false, () -> gg.aurora.Host.join(f.id()), false));
        else if (f.server() != null) out.add(new Item("Join game", Icons.SHARE, false, () -> Friends.join(f), false));
        if (gg.aurora.Host.canInvite() && f.online() && !gg.aurora.Host.invited(f.id()))
            out.add(new Item("Invite friend", Icons.GLOBE, false, () -> invite(f), false));
        out.add(new Item("View profile", Icons.PERSON, false, () -> minecraft.setScreen(ProfileScreen.open(host(), f.id())), false));
        out.add(new Item("Copy name", Icons.COPY, false, () -> {
            minecraft.keyboardHandler.setClipboard(f.name());
            flash("Name copied", false);
        }, false));
        boolean confirm = f.id().equals(confirmRemoveId) && System.currentTimeMillis() < confirmRemoveUntil;
        out.add(new Item(confirm ? "Click again to remove" : "Remove friend", Icons.TRASH, true, () -> {
            if (f.id().equals(confirmRemoveId) && System.currentTimeMillis() < confirmRemoveUntil) {
                Friends.remove(f.id());
                flash(f.name() + " removed from your friends", false);
                if (f.id().equals(selected)) selected = null;
                menuFor = null;
                click(0.7f);
            } else {
                confirmRemoveId = f.id();
                confirmRemoveUntil = System.currentTimeMillis() + 3000;
                click(0.9f);
            }
        }, true));
        return out;
    }

    private void drawMenu(GuiGraphics g, int mx, int my, float a) {
        Friends.Friend f = menuFor == null ? null : Friends.get(menuFor);
        if (f == null) {
            menuFor = null;
            return;
        }
        List<Item> items = actions(f);
        float ih = 18, w = 0;
        for (Item it : items) w = Math.max(w, Draw.width(it.label(), 0.85f));
        menuW = w + 34;
        menuH = items.size() * ih + 6;
        menuX = Math.max(wx + 4, Math.min(wx + ww - 4 - menuW, menuX));
        menuY = Math.max(wy + 4, Math.min(wy + wh - 4 - menuH, menuY));
        hit(menuX, menuY, menuW, menuH, () -> {});
        Draw.glow(g, menuX, menuY + 3, menuW, menuH, 10, Draw.withAlpha(0x000000, 0.45f * a));
        Draw.rrect(g, menuX, menuY, menuW, menuH, 9, Draw.withAlpha(Theme.PANEL, 0.98f * a));
        Draw.ring(g, menuX, menuY, menuW, menuH, 9, Draw.withAlpha(0xFFFFFF, 0.08f * a));
        float y = menuY + 3;
        for (Item it : items) {
            boolean h = inside(mx, my, menuX + 3, y, menuW - 6, ih);
            pointer |= h;
            if (h) Draw.rrect(g, menuX + 3, y, menuW - 6, ih, 6, Draw.withAlpha(it.danger() ? 0x3A1A1C : Theme.ROW_HOVER, a));
            int col = it.danger() ? 0xF2545B : h ? Theme.TEXT : Theme.TEXT_DIM;
            Draw.icon(g, it.icon(), menuX + 13, y + ih / 2, 8, Draw.withAlpha(col, a));
            Draw.text(g, it.label(), menuX + 23, y + ih / 2 - 3.6f, 0.85f, Draw.withAlpha(it.danger() ? 0xF2545B : Theme.TEXT, a));
            hit(menuX + 3, y, menuW - 6, ih, () -> {
                if (!it.keepOpen()) menuFor = null;
                it.run().run();
            });
            y += ih;
        }
    }

    @Override
    protected boolean onClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && tab == 0 && rowAt != null && inside(event.x(), event.y(), rowAt.x(), rowAt.y(), rowAt.w(), rowAt.h())) {
            rowAt.run().run();
            return true;
        }
        return super.onClicked(event, doubleClick);
    }

    private void clampListScroll(float content) {
        float maxScroll = Math.max(0, content - lh + 4);
        scrollTarget = Math.max(0, Math.min(maxScroll, scrollTarget));
        scroll.update(dt, scrollTarget);
    }

    private static final float BAND = 26;

    /** Panneau à plat (TILE sur le fond de la fenêtre), rayon 9 comme les lignes. */
    private void panel(GuiGraphics g, float x, float y, float w, float h, float a) {
        Draw.rrect(g, x, y, w, h, 9, Draw.withAlpha(Theme.TILE, a));
    }

    /** Bandeau d'en-tête d'un panneau : titre Space Grotesk, sous-titre sur la même ligne, filet dessous. */
    private void header(GuiGraphics g, String title, String sub, float x, float y, float w, float a) {
        Component t = Draw.title(title);
        Draw.text(g, t, x + 9, y + 13.6f, 0.36f, Draw.withAlpha(Theme.TEXT, a));
        if (sub != null) {
            float sx = x + 9 + Draw.width(t, 0.36f) + 8;
            Draw.text(g, Draw.fit(sub, 0.75f, Math.min(240, x + w * 0.55f - sx)), sx, y + 10, 0.75f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        }
        Draw.rect(g, x, y + BAND, w, 0.5f, Draw.withAlpha(0xFFFFFF, 0.06f * a));
    }

    private void emptyState(GuiGraphics g, String icon, String title, String sub, float cx, float cy, float a) {
        Draw.rrect(g, cx - 14, cy - 34, 28, 28, 14, Draw.withAlpha(Theme.ROW, a));
        Draw.icon(g, icon, cx, cy - 20, 12, Draw.withAlpha(Theme.TEXT_DIM, a));
        Draw.centered(g, title, cx, cy + 2, 0.9f, Draw.withAlpha(Theme.TEXT, a));
        Draw.centered(g, sub, cx, cy + 13, 0.75f, Draw.withAlpha(Theme.TEXT_MUTED, a));
    }

    private void drawRail(GuiGraphics g, int requests, int mx, int my, float a) {
        // pas de filet : les panneaux séparent déjà le rail du contenu
        float step = Math.min(42, (wh - 20) / 5.3f), itemH = step - 4;
        boolean labels = itemH >= 32;
        float ty = wy + 10 + tab * step;
        if (railY.value < 0) railY.set(ty);
        railY.update(dt, ty);
        Draw.rrect(g, wx + 7, railY.value, RAIL - 14, itemH, 9, Draw.withAlpha(Theme.ROW_HOVER, 0.9f * a));
        for (int i = 0; i < PAGES.length; i++) {
            int page = i;
            railItem(g, PAGES[i], PAGE_ICONS[i], wy + 10 + i * step, itemH, labels, i == tab, i == 1 && requests > 0, mx, my, a, () -> {
                if (tab != page) {
                    click(1.05f);
                    tab = page;
                    scrollTarget = 0;
                    shownAt = System.nanoTime();
                    if (page == 1) focus = Field.ADD;
                }
            });
        }
        railItem(g, "Back", Icons.ARROW_LEFT, wy + wh - 10 - itemH, itemH, labels, false, false, mx, my, a, this::leave);
    }

    private void railItem(GuiGraphics g, String label, String icon, float y, float h, boolean labels, boolean active, boolean dot,
                          int mx, int my, float a, Runnable run) {
        boolean hov = !active && inside(mx, my, wx + 7, y, RAIL - 14, h);
        Spring s = pillHover.computeIfAbsent("rail" + label, k -> Motion.hover(0));
        s.update(dt, hov ? 1 : 0);
        float e = s.value;
        if (e > 0.01f) Draw.rrect(g, wx + 7, y, RAIL - 14, h, 9, Draw.withAlpha(Theme.ROW, 0.6f * e * a));
        pointer |= hov;
        int col = active ? Theme.TEXT : Draw.lerpColor(Theme.TEXT_MUTED, Theme.TEXT_DIM, 0.4f + 0.6f * e);
        float cx = wx + RAIL / 2;
        if (labels) {
            Draw.icon(g, icon, cx, y + h / 2 - 5, 12, Draw.withAlpha(active ? Theme.accent() : col, a));
            Draw.centered(g, label, cx, y + h / 2 + 6.5f, 0.75f, Draw.withAlpha(col, a));
        } else Draw.icon(g, icon, cx, y + h / 2, 12, Draw.withAlpha(active ? Theme.accent() : col, a));
        if (dot) Draw.rrect(g, cx + 6, y + 6, 5, 5, 2.5f, Draw.withAlpha(0xE5484D, a));
        hit(wx + 7, y, RAIL - 14, h, run);
    }

    private static final int PLAIN = 0, DANGER = 1, ACCENT = 2;

    /** Bouton carré 16 (rayon 5) des bandeaux : gris, rouge au survol (DANGER) ou plein accent (ACCENT). */
    private void iconButton(GuiGraphics g, String icon, float x, float y, int kind, int mx, int my, float a, Runnable run) {
        boolean h = inside(mx, my, x, y, 16, 16);
        pointer |= h;
        Spring s = pillHover.computeIfAbsent("ib" + icon + kind, k -> Motion.hover(0));
        s.update(dt, h ? 1 : 0);
        int fill = kind == ACCENT ? Draw.lerpColor(Theme.accent(), 0xFFFFFF, 0.15f * s.value)
                : Draw.lerpColor(Theme.ROW_HOVER, kind == DANGER ? 0xE5484D : 0x3A3A3A, s.value);
        Draw.rrect(g, x, y, 16, 16, 5, Draw.withAlpha(fill, a));
        Draw.icon(g, icon, x + 8, y + 8, 8, Draw.withAlpha(h || kind == ACCENT ? 0xFFFFFF : Theme.TEXT_DIM, a));
        hit(x, y, 16, 16, run);
    }

    private static final int PRIMARY = 0, SECONDARY = 1;
    private final Map<String, Spring> pillHover = new HashMap<>();

    /** Pilule DA : blanche texte noir (principale) ou grise ; icône optionnelle à gauche du texte. */
    private void pill(GuiGraphics g, String label, String icon, float x, float y, float w, float h, int kind, int mx, int my, float a, Runnable run) {
        boolean hov = run != null && inside(mx, my, x, y, w, h);
        pointer |= hov;
        Spring s = pillHover.computeIfAbsent(label, k -> Motion.hover(0));
        s.update(dt, hov ? 1 : 0);
        float e = s.value;
        int fill = kind == PRIMARY ? Draw.lerpColor(0xFFFFFF, 0xDADADA, e) : Draw.lerpColor(Theme.ROW_HOVER, 0x3A3A3A, e);
        int fg = run == null ? Theme.TEXT_MUTED : kind == PRIMARY ? 0x000000 : Theme.TEXT;
        if (run == null && kind == PRIMARY) fill = Theme.ROW_HOVER;
        Draw.rrect(g, x, y, w, h, h / 2, Draw.withAlpha(fill, a));
        float tw = Draw.width(label, 0.8f), iw = icon == null ? 0 : 11, sx = x + w / 2 - (tw + iw) / 2;
        if (icon != null) Draw.icon(g, icon, sx + 4, y + h / 2, 8, Draw.withAlpha(fg, a));
        Draw.text(g, label, sx + iw, y + h / 2 - 3.4f, 0.8f, Draw.withAlpha(fg, a));
        if (run != null) hit(x, y, w, h, run);
    }

    private boolean caret() {
        return (System.currentTimeMillis() / 530) % 2 == 0;
    }

    private float rowAnim(int i) {
        float t = (System.nanoTime() - shownAt) / 1e9f;
        return animated() ? Draw.easeOutCubic((t - Math.min(i, 10) * 0.04f) / 0.35f) : 1;
    }

    static void avatar(GuiGraphics g, UUID id, String name, float x, float y, int size, float a) {
        var connection = net.minecraft.client.Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(id);
        if (info != null) {
            PlayerFaceRenderer.draw(g, info.getSkin(), (int) x, (int) y, size);
        } else {
            Draw.rrect(g, x, y, size, size, 2, Draw.withAlpha(Draw.lerpColor(Theme.accent(), Theme.TILE, 0.45f), a));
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
            Draw.centered(g, "Nobody here yet", lx + lw / 2, ly + 20, 0.8f, Draw.withAlpha(Theme.TEXT_MUTED, a));
            return 0;
        }
        // histories fetched up front (once per screen): opening a conversation no longer moves its row
        for (Friends.Friend f : list) if (prefetched.add(f.id())) Friends.loadHistory(f.id());
        // conversations récentes d'abord, puis en ligne, puis par nom
        List<Friends.Friend> sorted = new ArrayList<>(list);
        sorted.sort((p, q) -> {
            long tp = lastAt(p.id()), tq = lastAt(q.id());
            if (tp != tq) return Long.compare(tq, tp);
            if (p.online() != q.online()) return p.online() ? -1 : 1;
            return p.name().compareToIgnoreCase(q.name());
        });
        float rowH = 35, gap = 1;
        for (int i = 0; i < sorted.size(); i++) {
            Friends.Friend f = sorted.get(i);
            float y = ly + i * (rowH + gap) - scroll.value;
            if (y + rowH < ly || y > ly + lh) continue;
            float e = rowAnim(i), ra = a * e, x = lx + 4, w = lw - 8;
            boolean hv = inside(mx, my, x, y, w, rowH) && my >= ly && my < ly + lh;
            pointer |= hv;
            boolean isSel = f.id().equals(selected);
            Spring hs = rowHover.computeIfAbsent(f.id(), k -> Motion.hover(0));
            hs.update(dt, hv ? 1 : 0);
            int fill = isSel ? Theme.ROW_HOVER : Theme.ROW;
            float fa = isSel ? 0.9f : 0.6f * hs.value;
            if (fa > 0.01f) Draw.rrect(g, x, y, w, rowH, 9, Draw.withAlpha(fill, fa * ra));
            float hx = x + 6 + (1 - e) * 8;
            avatar(g, f.id(), f.name(), hx, y + 6.5f, 22, ra);
            if (f.online()) {
                Draw.rrect(g, hx + 16, y + 22.5f, 8, 8, 4, Draw.withAlpha(isSel ? fill : Theme.TILE, ra));
                Draw.rrect(g, hx + 17, y + 23.5f, 6, 6, 3, Draw.withAlpha(0x5EE6A8, ra));
            }
            // à droite : heure du dernier message, pastille de non-lus dessous
            Friends.Message last = lastMessage(f.id());
            float right = x + w - 7;
            String when = last != null ? when(last.created()) : "";
            boolean more = hv || menuFor != null && menuFor.equals(f.id());
            if (more) when = ""; // le bouton « ⋯ » prend la place de l'heure au survol
            if (!when.isEmpty()) {
                Draw.text(g, when, right - Draw.width(when, 0.7f), y + 9, 0.7f, Draw.withAlpha(Theme.TEXT_MUTED, ra));
            }
            int unread = Friends.unread(f.id());
            float badge = 0;
            if (unread > 0 && !more) {
                String u = unread > 9 ? "9+" : String.valueOf(unread);
                badge = Math.max(11, Draw.width(u, 0.7f) + 5);
                Draw.rrect(g, right - badge, y + 19, badge, 10, 3, Draw.withAlpha(0xE5484D, ra));
                Draw.centered(g, u, right - badge / 2, y + 21, 0.7f, Draw.withAlpha(0xFFFFFF, ra));
            }
            float tx = hx + 29, nameMax = right - (when.isEmpty() ? 0 : Draw.width(when, 0.7f) + 6) - tx;
            Draw.text(g, styledName(f.id(), Draw.fit(f.name(), 0.9f, nameMax)), tx, y + 8, 0.9f, Draw.withAlpha(Theme.TEXT, ra));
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
            float sx = tx;
            if (last != null && gg.aurora.Media.imageId(last.text()) != null) {
                Draw.icon(g, Icons.IMAGE, tx + 4, y + 23, 7, Draw.withAlpha(subCol, ra));
                sx += 11;
            }
            Draw.text(g, Draw.fit(sub, 0.75f, right - (badge > 0 ? badge + 5 : 0) - sx), sx, y + 20, 0.75f, Draw.withAlpha(subCol, ra));
            UUID id = f.id();
            hit(x, y, w, rowH, () -> {
                if (my >= ly && my < ly + lh) select(id);
            });
            if (hv) rowAt = new Hit(x, y, w, rowH, () -> openMenu(f, mx, my));
            if (more) {
                float bx = right - 16 + 2, by = y + rowH / 2 - 8;
                iconButton(g, Icons.LIST, bx, by, PLAIN, mx, my, ra, () -> openMenu(f, bx, by + 18));
            }
        }
        return sorted.size() * (rowH + gap);
    }

    private boolean onlineOnly;
    private final java.util.Set<UUID> prefetched = new java.util.HashSet<>();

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
        Draw.rrect(g, x, y, 16, 16, 5, Draw.withAlpha(fill, a));
        if (accept) Draw.icon(g, Icons.CHECK, x + 8, y + 8, 8, Draw.withAlpha(0x000000, a));
        else Draw.centered(g, "×", x + 8, y + 3.6f, 1f, Draw.withAlpha(h ? 0xFFFFFF : Theme.TEXT_DIM, a));
        hit(x, y, 16, 16, run);
    }

    private float requestList(GuiGraphics g, List<Friends.Request> in, List<Friends.Request> out, int mx, int my, float a) {
        float y = ly - scroll.value, rowH = 35;
        int i = 0;
        Draw.text(g, "Received", lx + 5, y + 4, 0.72f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        y += 13;
        if (in.isEmpty()) {
            Draw.text(g, "No requests right now", lx + 5, y + 2, 0.75f, Draw.withAlpha(Theme.TEXT_DIM, a));
            y += 16;
        }
        for (Friends.Request r : in) {
            float e = rowAnim(i++), ra = a * e, x = lx + (1 - e) * 8, w = lw;
            Draw.rrect(g, x, y, w, rowH, 9, Draw.withAlpha(Theme.ROW, 0.8f * ra));
            avatar(g, r.id(), r.name(), x + 6, y + 6.5f, 22, ra);
            Draw.text(g, styledName(r.id(), r.name()), x + 35, y + 8, 0.9f, Draw.withAlpha(Theme.TEXT, ra));
            Draw.text(g, "Wants to be your friend", x + 35, y + 20, 0.75f, Draw.withAlpha(Theme.TEXT_MUTED, ra));
            roundButton(g, x + w - 46, y + 9.5f, true, mx, my, ra, () -> Friends.respond(r.id(), true, err -> {
                flash(err == null ? r.name() + " is now your friend" : err, err != null);
                click(err == null ? 1.3f : 0.7f);
            }));
            roundButton(g, x + w - 26, y + 9.5f, false, mx, my, ra, () -> Friends.respond(r.id(), false, err -> {
                flash(err == null ? "Request from " + r.name() + " ignored" : err, err != null);
                click(0.85f);
            }));
            y += rowH + 1;
        }
        y += 8;
        Draw.text(g, "Sent", lx + 5, y + 4, 0.72f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        y += 13;
        if (out.isEmpty()) {
            Draw.text(g, "No pending requests", lx + 5, y + 2, 0.75f, Draw.withAlpha(Theme.TEXT_DIM, a));
            y += 16;
        }
        for (Friends.Request r : out) {
            float e = rowAnim(i++), ra = a * e, x = lx + (1 - e) * 8, w = lw;
            avatar(g, r.id(), r.name(), x + 6, y + 6.5f, 22, ra);
            Draw.text(g, r.name(), x + 35, y + 8, 0.9f, Draw.withAlpha(Theme.TEXT, ra));
            Draw.text(g, "Pending", x + 35, y + 20, 0.75f, Draw.withAlpha(0xF5B54A, ra));
            roundButton(g, x + w - 26, y + 9.5f, false, mx, my, ra, () -> {
                Friends.remove(r.id());
                flash("Request to " + r.name() + " cancelled", false);
                click(0.85f);
            });
            y += rowH + 1;
        }
        return y + scroll.value - ly;
    }

    private void conversation(GuiGraphics g, Friends.Friend f, int mx, int my, float a) {
        Friends.viewing = f.id();
        Friends.viewingAt = System.currentTimeMillis();
        Friends.markRead(f.id());
        Friends.loadHistory(f.id());
        float top = ry, bottom = ry + rh;
        // bandeau 26 comme Essential : tête + nom + état sur une ligne ; à droite action principale, profil, retirer
        avatar(g, f.id(), f.name(), rx + 8, top + 5, 16, a);
        float nameW = Draw.width(f.name(), 0.9f);
        Draw.text(g, styledName(f.id(), f.name()), rx + 30, top + 9.4f, 0.9f, Draw.withAlpha(Theme.TEXT, a));
        float bx = rx + rw - 6 - 16, by = top + 5;
        float mbx = bx;
        iconButton(g, Icons.LIST, bx, by, PLAIN, mx, my, a, () -> openMenu(f, mbx + 16 - 130, by + 18));
        bx -= 20;
        iconButton(g, Icons.PERSON, bx, by, PLAIN, mx, my, a, () -> minecraft.setScreen(ProfileScreen.open(host(), f.id())));
        String main = null, mainIcon = Icons.SHARE;
        Runnable mainRun = null;
        if (gg.aurora.Host.invitedBy(f.id())) {
            main = "Join world";
            mainRun = () -> gg.aurora.Host.join(f.id());
        } else if (f.server() != null) {
            main = "Join game";
            mainRun = () -> Friends.join(f);
        } else if (gg.aurora.Host.canInvite() && f.online()) {
            boolean done = gg.aurora.Host.invited(f.id());
            main = done ? "Invited" : "Invite friend";
            mainIcon = done ? Icons.CHECK : Icons.GLOBE;
            mainRun = done ? null : () -> invite(f);
        }
        float actionsX = bx;
        if (main != null) {
            float mw = Draw.width(main, 0.8f) + 30;
            actionsX = bx - 6 - mw;
            pill(g, main, mainIcon, actionsX, by, mw, 16, PRIMARY, mx, my, a, mainRun);
        }
        String seen = Friends.lastSeen(f) + (f.discord() == null || f.discord().isEmpty() ? "" : "  ·  Discord " + f.discord());
        float sx0 = rx + 30 + nameW + 8;
        if (sx0 < actionsX - 30) Draw.text(g, Draw.fit(seen, 0.75f, actionsX - 8 - sx0), sx0, top + 10, 0.75f, Draw.withAlpha(f.online() ? 0x5EE6A8 : Theme.TEXT_MUTED, a));
        Draw.rect(g, rx, top + BAND, rw, 0.5f, Draw.withAlpha(0xFFFFFF, 0.06f * a));

        // messages ; en tête du fil, le début de la conversation (remplit l'espace quand il y a peu de messages)
        float barH = 24, iy = bottom - 6 - barH, cy = top + BAND + 1, ch = iy - 4 - cy;
        List<Friends.Message> msgs = Friends.chat(f.id());
        float maxW = Math.min(rw * 0.6f, 250);
        List<Laid> laid = new ArrayList<>();
        float intro = 58, total = intro;
        for (int k = 0; k < msgs.size(); k++) {
            Friends.Message m = msgs.get(k), prev = k > 0 ? msgs.get(k - 1) : null;
            String day = prev == null || !sameDay(prev.created(), m.created()) ? dayLabel(m.created()) : null;
            boolean head = day != null || prev.mine() != m.mine() || m.created() - prev.created() > 5 * 60_000;
            float extra = (day != null ? 20 : 0) + (head ? 11 : 0);
            String img = gg.aurora.Media.imageId(m.text());
            if (img != null) {
                float[] sz = imageSize(gg.aurora.Media.image(img), maxW);
                laid.add(new Laid(m, null, img, sz, day, head));
                total += extra + sz[1] + 3;
                continue;
            }
            List<String> lines = wrap(m.text(), maxW - 16, 0.85f);
            laid.add(new Laid(m, lines, null, null, day, head));
            total += extra + lines.size() * 9 + 12 + 3;
        }
        float maxScroll = Math.max(0, total - ch + 4);
        chatScrollTarget = Math.max(0, Math.min(maxScroll, chatScrollTarget));
        chatScroll.update(dt, chatScrollTarget);
        g.enableScissor((int) rx, (int) cy, (int) Math.ceil(rx + rw), (int) Math.ceil(cy + ch));
        float y = cy + 2 + Math.max(0, ch - total - 4) - (maxScroll - chatScroll.value);
        float left = rx + 8, right = rx + rw - 8;
        // début de la conversation
        avatar(g, f.id(), f.name(), left, y + 6, 28, a);
        Draw.text(g, Draw.title(f.name()), left + 36, y + 8 + 15.5f * 0.36f, 0.36f, Draw.withAlpha(Theme.TEXT, a));
        Draw.text(g, msgs.isEmpty() ? "No messages yet. Say hi!" : "This is the start of your messages with " + f.name(),
                left + 36, y + 24, 0.75f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        y += intro;
        for (Laid o : laid) {
            Friends.Message m = o.m();
            if (o.day() != null) {
                float dw = Draw.width(o.day(), 0.75f), mid = rx + rw / 2, ly2 = y + 9;
                Draw.rect(g, left, ly2, mid - dw / 2 - 8 - left, 0.5f, Draw.withAlpha(0xFFFFFF, 0.08f * a));
                Draw.rect(g, mid + dw / 2 + 8, ly2, right - (mid + dw / 2 + 8), 0.5f, Draw.withAlpha(0xFFFFFF, 0.08f * a));
                Draw.centered(g, o.day(), mid, ly2 - 3.2f, 0.75f, Draw.withAlpha(Theme.TEXT_DIM, a));
                y += 20;
            }
            if (o.head()) {
                String tm = Friends.time(m.created());
                float tw = Draw.width(tm, 0.7f);
                Draw.text(g, tm, m.mine() ? right - 2 - tw : left + 2, y + 1.5f, 0.7f, Draw.withAlpha(Theme.TEXT_MUTED, a));
                y += 11;
            }
            int bg = m.mine() ? Theme.accent() : Theme.ROW_HOVER;
            if (o.lines() == null) {
                float[] sz = o.size();
                gg.aurora.Media.Image im = gg.aurora.Media.image(o.img());
                float ix = m.mine() ? right - sz[0] : left;
                if (im.texture() != null) {
                    Draw.image(g, im.at(System.currentTimeMillis()), ix, y, sz[0], sz[1], im.w(), im.h(), 0, 0, im.w(), im.h(), Draw.withAlpha(0xFFFFFF, a));
                } else {
                    Draw.rrect(g, ix, y, sz[0], sz[1], 8, Draw.withAlpha(bg, a));
                    Draw.centered(g, im.failed() ? "Picture expired" : "Loading…", ix + sz[0] / 2, y + sz[1] / 2 - 3, 0.75f,
                            Draw.withAlpha(0xFFFFFF, 0.7f * a));
                }
                y += sz[1] + 3;
                continue;
            }
            List<String> lines = o.lines();
            float w = 0;
            for (String l : lines) w = Math.max(w, Draw.width(l, 0.85f));
            w += 18;
            float h = lines.size() * 9 + 12;
            float x = m.mine() ? right - w : left;
            Draw.rrect(g, x, y, w, h, 7, Draw.withAlpha(bg, a));
            float ly2 = y + 6;
            for (String l : lines) {
                Draw.text(g, l, x + 9, ly2, 0.85f, Draw.withAlpha(0xFFFFFF, a));
                ly2 += 9;
            }
            y += h + 3;
        }
        g.disableScissor();

        // saisie pleine largeur comme Essential : carré image à gauche, GIF et envoi à droite, dans la barre
        float bxx = left, bw = right - left;
        boolean fc = focus == Field.CHAT;
        Draw.rrect(g, bxx, iy, bw, barH, 9, Draw.withAlpha(Theme.ROW, a));
        Draw.ring(g, bxx, iy, bw, barH, 9, Draw.withAlpha(0xFFFFFF, (fc ? 0.35f : 0.06f) * a));
        float px = bxx + 4, by2 = iy + 4;
        boolean ph = inside(mx, my, px, by2, 16, 16);
        pointer |= ph;
        Draw.rrect(g, px, by2, 16, 16, 5, Draw.withAlpha(ph ? 0x3A3A3A : Theme.ROW_HOVER, a));
        if (sendingImage) Draw.centered(g, "…", px + 8, by2 + 4, 0.8f, Draw.withAlpha(Theme.TEXT, a));
        else Draw.icon(g, Icons.IMAGE, px + 8, by2 + 8, 8, Draw.withAlpha(ph ? Theme.TEXT : Theme.TEXT_DIM, a));
        hit(px, by2, 16, 16, this::pickImage);
        float sx = bxx + bw - 4 - 16;
        boolean can = !chatInput.isBlank();
        boolean sh = can && inside(mx, my, sx, by2, 16, 16);
        pointer |= sh;
        Draw.rrect(g, sx, by2, 16, 16, 5, Draw.withAlpha(can ? (sh ? 0xDADADA : 0xFFFFFF) : Theme.ROW_HOVER, a));
        Draw.icon(g, Icons.CHEVRONS, sx + 8, by2 + 8, 8, Draw.withAlpha(can ? 0x000000 : Theme.TEXT_MUTED, a));
        hit(sx, by2, 16, 16, this::sendChat);
        float gw = Draw.width("GIF", 0.72f) + 12, gbx = sx - 4 - gw;
        boolean gh = inside(mx, my, gbx, by2, gw, 16);
        pointer |= gh;
        Draw.rrect(g, gbx, by2, gw, 16, 5, Draw.withAlpha(gifOpen ? 0xFFFFFF : gh ? 0x3A3A3A : Theme.ROW_HOVER, a));
        Draw.centered(g, "GIF", gbx + gw / 2, by2 + 5, 0.72f, Draw.withAlpha(gifOpen ? 0x000000 : gh ? Theme.TEXT : Theme.TEXT_DIM, a));
        hit(gbx, by2, gw, 16, this::toggleGifs);
        float tx = px + 16 + 7, textW = gbx - 6 - tx;
        String shown = chatInput;
        while (!shown.isEmpty() && Draw.width(shown, 0.85f) > textW) shown = shown.substring(1);
        float tyy = iy + barH / 2 - 3.6f;
        if (chatInput.isEmpty()) Draw.text(g, Draw.fit("Message " + f.name(), 0.85f, textW), tx, tyy, 0.85f, Draw.withAlpha(Theme.TEXT_MUTED, a));
        else Draw.text(g, shown, tx, tyy, 0.85f, Draw.withAlpha(Theme.TEXT, a));
        if (fc && caret()) Draw.rrect(g, tx + 0.5f + Draw.width(shown, 0.85f), tyy - 0.5f, 0.8f, 8.5f, 0.4f, Draw.withAlpha(0xFFFFFF, a));
        pointer |= inside(mx, my, tx - 3, iy, gbx - tx, barH);
        hit(tx - 3, iy, gbx - tx, barH, () -> focus = Field.CHAT);
        if (ph) {
            String tip = "Send a picture  ·  Ctrl+V pastes a copied picture or link";
            float tw = Draw.width(tip, 0.72f) + 10;
            Draw.rrect(g, px, iy - 15, tw, 12, 6, Draw.withAlpha(0x0A0A0A, 0.96f * a));
            Draw.text(g, tip, px + 5, iy - 12, 0.72f, Draw.withAlpha(Theme.TEXT, a));
        }
        if (gifOpen) gifPanel(g, mx, my, a, iy);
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
        float pw = rw - 16, ph = Math.min(150, rh - 70), px = rx + 8, py = iy - 4 - ph;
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
        focus = selected != null ? Field.CHAT : Field.NONE;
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
        if (menuFor != null && !inside(mx, my, menuX, menuY, menuW, menuH)) {
            menuFor = null;
            return true;
        }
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
        if (tab == 2 && options.click(mx, my)) return true;
        if (selected != null) focus = Field.CHAT;
        return false;
    }

    @Override
    protected boolean onScrolled(double mx, double my, double sx, double sy) {
        if (gifOpen && inside(mx, my, rx, ry, rw, rh - 24)) {
            gifScroll -= (float) sy * 24;
            return true;
        }
        if (tab == 2) options.scroll(mx, my, sy);
        else if (tab == 0 && selected != null && inside(mx, my, rx, ry, rw, rh)) chatScrollTarget += (float) sy * 24;
        else scrollTarget -= (float) sy * 28;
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
        if (focus == Field.SEARCH && searchInput.length() < 16 && c.matches("[A-Za-z0-9_]")) {
            searchInput += c;
            scrollTarget = 0;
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
                if (focus == Field.SEARCH && !searchInput.isEmpty()) searchInput = ctrl ? "" : searchInput.substring(0, searchInput.length() - 1);
                if (focus == Field.ADD && !addInput.isEmpty()) addInput = ctrl ? "" : addInput.substring(0, addInput.length() - 1);
                if (focus == Field.CHAT && !chatInput.isEmpty()) chatInput = ctrl ? "" : chatInput.substring(0, chatInput.length() - 1);
                return true;
            }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                if (focus == Field.ADD) sendRequest();
                else if (focus == Field.SEARCH) {
                    if (!searchInput.isBlank()) for (Friends.Friend f : Friends.all())
                        if (f.name().toLowerCase(Locale.ROOT).contains(searchInput.toLowerCase(Locale.ROOT))) {
                            select(f.id());
                            break;
                        }
                } else sendChat();
                return true;
            }
            if (key == GLFW.GLFW_KEY_V && ctrl) {
                String clip = minecraft.keyboardHandler.getClipboard();
                if (focus == Field.CHAT && pasteImage(clip)) return true;
                if (focus == Field.CHAT && clip != null) chatInput = (chatInput + clip.replace('\n', ' ')).substring(0, Math.min(256, chatInput.length() + clip.length()));
                return true;
            }
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && menuFor != null) {
            menuFor = null;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && searchOpen) {
            searchOpen = false;
            searchInput = "";
            focus = selected != null ? Field.CHAT : Field.NONE;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && selected != null) {
            selected = null;
            focus = Field.NONE;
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
