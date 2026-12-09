package gg.aurora;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import gg.aurora.ui.Icons;
import gg.aurora.ui.Toasts;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.repository.PackRepository;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Resource pack profiles: a name and the enabled packs in their order (bottom to top, the vanilla pack screen's ids
 * such as "vanilla" or "file/Faithful.zip"), switched in one click. Kept in config/aurora/pack_profiles.json.
 * Profiles can be shared with the community: each pack that is also a community pack carries its id, so the
 * player who takes the profile downloads the packs they miss.
 */
public final class PackProfiles {
    private PackProfiles() {}

    public record Profile(String name, List<String> packs) {}

    /** Community profile: packs as { name, id? }. */
    public static final class Shared {
        public final String id, name, author;
        public final List<String[]> packs = new ArrayList<>();
        public final int uses;
        public final boolean mine;

        Shared(JsonObject o) {
            id = o.get("id").getAsString();
            name = o.get("name").getAsString();
            author = o.get("author").getAsString();
            uses = o.get("uses").getAsInt();
            mine = o.get("mine").getAsBoolean();
            for (JsonElement e : o.getAsJsonArray("packs")) {
                JsonObject p = e.getAsJsonObject();
                packs.add(new String[]{p.get("name").getAsString(), p.has("id") ? p.get("id").getAsString() : null});
            }
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final long MAX_BYTES = 20L << 20;
    private static List<Profile> profiles;
    /** Pack file name -> community pack id, learned from downloads and the community list. */
    private static final Map<String, String> known = new LinkedHashMap<>();

    public static volatile List<Shared> shared = List.of();
    public static volatile boolean loading, busy;
    public static volatile String error;

    private static Path file() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("aurora/pack_profiles.json");
    }

    // ------------------------------------------------------------------ local profiles

    public static synchronized List<Profile> all() {
        if (profiles == null) load();
        return List.copyOf(profiles);
    }

    private static void load() {
        profiles = new ArrayList<>();
        try {
            JsonObject o = GSON.fromJson(Files.readString(file()), JsonObject.class);
            for (JsonElement e : o.getAsJsonArray("profiles")) {
                JsonObject p = e.getAsJsonObject();
                List<String> ids = new ArrayList<>();
                for (JsonElement id : p.getAsJsonArray("packs")) ids.add(id.getAsString());
                profiles.add(new Profile(p.get("name").getAsString(), List.copyOf(ids)));
            }
            if (o.has("known")) for (var k : o.getAsJsonObject("known").entrySet()) known.put(k.getKey(), k.getValue().getAsString());
        } catch (Exception e) {
            // no file yet
        }
    }

    private static synchronized void save() {
        JsonObject o = new JsonObject();
        JsonArray list = new JsonArray();
        for (Profile p : profiles) {
            JsonObject j = new JsonObject();
            j.addProperty("name", p.name());
            JsonArray ids = new JsonArray();
            p.packs().forEach(ids::add);
            j.add("packs", ids);
            list.add(j);
        }
        o.add("profiles", list);
        JsonObject k = new JsonObject();
        known.forEach(k::addProperty);
        o.add("known", k);
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(o));
        } catch (java.io.IOException e) {
            AuroraClient.LOGGER.warn("Pack profiles not saved: {}", e.toString());
        }
    }

    /** Enabled packs right now, bottom to top. */
    public static List<String> current() {
        return List.copyOf(Minecraft.getInstance().getResourcePackRepository().getSelectedIds());
    }

    public static boolean isActive(Profile p) {
        return p.packs().equals(current());
    }

    /** Saves the enabled packs under this name (replaces a profile of the same name). */
    public static synchronized void saveCurrent(String name) {
        if (profiles == null) load();
        String n = name.trim();
        if (n.isEmpty()) n = "Profile " + (profiles.size() + 1);
        String fn = n;
        profiles.removeIf(p -> p.name().equalsIgnoreCase(fn));
        profiles.add(new Profile(n, current()));
        save();
        Toasts.push(Icons.CHECK, "Pack profile saved", n, false);
    }

    public static synchronized void delete(Profile p) {
        if (profiles == null) load();
        profiles.remove(p);
        save();
    }

    /** Enables these packs in this order and reloads the resources (only when something changed). Missing packs are skipped. */
    public static void apply(List<String> ids) {
        Minecraft mc = Minecraft.getInstance();
        PackRepository repo = mc.getResourcePackRepository();
        repo.reload();
        var available = repo.getAvailableIds();
        List<String> keep = new ArrayList<>();
        int missing = 0;
        for (String id : ids) {
            if (available.contains(id)) keep.add(id);
            else missing++;
        }
        repo.setSelected(keep);
        mc.options.updateResourcePacks(repo);
        if (missing > 0) Toasts.push(Icons.INFO, "Pack profile", missing + (missing == 1 ? " pack is missing" : " packs are missing") + ", skipped", false);
    }

    // ------------------------------------------------------------------ community

    private static HttpRequest.Builder request(String path) throws Exception {
        if (!Friends.ensureSession()) throw new IllegalStateException("session");
        return HttpRequest.newBuilder(URI.create(Friends.api() + path)).timeout(Duration.ofSeconds(60))
                .header("authorization", "Bearer " + Friends.token());
    }

    private static String message(HttpResponse<String> r) {
        try {
            return GSON.fromJson(r.body(), JsonObject.class).get("message").getAsString();
        } catch (RuntimeException e) {
            return "Error " + r.statusCode();
        }
    }

    private static void toast(String title, String text) {
        Minecraft.getInstance().execute(() -> Toasts.push(Icons.INFO, title, text, false));
    }

    /** A community pack now in the resourcepacks folder under this file name. */
    public static synchronized void remember(String fileName, String communityId) {
        if (profiles == null) load();
        known.put(fileName, communityId);
        save();
    }

    /** Community id of a pack of the resourcepacks folder ("file/Name.zip"), or null. */
    private static synchronized String communityId(String packId) {
        if (!packId.startsWith("file/")) return null;
        String file = packId.substring(5);
        if (profiles == null) load();
        String id = known.get(file);
        if (id != null) return id;
        for (CommunityPacks.Entry e : CommunityPacks.list) {
            if (CommunityPacks.fileFor(e).getFileName().toString().equals(file) || e.mine && (e.name + ".zip").equals(file)) return e.id;
        }
        return null;
    }

    public static void refresh(boolean newest) {
        if (loading) return;
        loading = true;
        CompletableFuture.runAsync(() -> {
            try {
                HttpResponse<String> r = HTTP.send(request("/v2/packs/profiles?sort=" + (newest ? "new" : "popular")).GET().build(), HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() != 200) {
                    error = r.statusCode() == 404 ? "Shared profiles are not online yet" : message(r);
                    return;
                }
                List<Shared> out = new ArrayList<>();
                for (JsonElement e : GSON.fromJson(r.body(), JsonObject.class).getAsJsonArray("profiles")) out.add(new Shared(e.getAsJsonObject()));
                shared = out;
                error = null;
            } catch (IllegalStateException e) {
                error = "Sign in with your Minecraft account to use Community";
            } catch (Exception e) {
                error = "Could not reach the community server";
            } finally {
                loading = false;
            }
        });
    }

    /** Shares a local profile; packs that are community packs carry their id so others can download them. */
    public static void publish(Profile p, Runnable done) {
        if (busy) return;
        JsonObject body = new JsonObject();
        body.addProperty("name", p.name());
        JsonArray packs = new JsonArray();
        int local = 0;
        for (String id : p.packs()) {
            JsonObject j = new JsonObject();
            j.addProperty("name", id);
            String cid = communityId(id);
            if (cid != null) j.addProperty("id", cid);
            else if (id.startsWith("file/")) local++;
            packs.add(j);
        }
        body.add("packs", packs);
        int onlyHere = local;
        busy = true;
        CompletableFuture.runAsync(() -> {
            try {
                HttpResponse<String> r = HTTP.send(request("/v2/packs/profiles").header("content-type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(body))).build(), HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() != 200) {
                    toast("Profile not shared", r.statusCode() == 404 ? "Shared profiles are not online yet" : message(r));
                    return;
                }
                Minecraft.getInstance().execute(() -> {
                    Toasts.push(Icons.CHECK, "Profile shared", onlyHere == 0 ? p.name()
                            : onlyHere + (onlyHere == 1 ? " pack is" : " packs are") + " not in Community: others need them already", false);
                    done.run();
                });
            } catch (IllegalStateException e) {
                toast("Profile not shared", "Sign in with your Minecraft account first");
            } catch (Exception e) {
                toast("Profile not shared", "Could not reach the community server");
            } finally {
                busy = false;
            }
        });
    }

    /** Downloads the community packs of this profile that are not here yet, then enables the profile. */
    public static void use(Shared s, Runnable done) {
        if (busy) return;
        busy = true;
        CompletableFuture.runAsync(() -> {
            int failed = 0;
            try {
                for (String[] p : s.packs) {
                    String name = p[0], cid = p[1];
                    if (cid == null || !name.startsWith("file/")) continue;
                    String file = name.substring(5);
                    // a plain file name in the resourcepacks folder, nothing else
                    if (file.isEmpty() || file.contains("/") || file.contains("\\") || file.contains("..") || !file.toLowerCase(Locale.ROOT).endsWith(".zip")) continue;
                    Path dest = ItemPacks.packDir().resolve(file);
                    if (Files.exists(dest)) continue;
                    HttpResponse<byte[]> r = HTTP.send(request("/v2/packs/" + cid + "/file").GET().build(), HttpResponse.BodyHandlers.ofByteArray());
                    byte[] b = r.body();
                    if (r.statusCode() != 200 || b.length < 4 || b.length > MAX_BYTES || b[0] != 'P' || b[1] != 'K') {
                        failed++;
                        continue;
                    }
                    Files.write(dest, b);
                    remember(file, cid);
                }
                HTTP.send(request("/v2/packs/profiles/" + s.id + "/use").POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding());
            } catch (Exception e) {
                failed++;
            } finally {
                busy = false;
            }
            int f = failed;
            Minecraft.getInstance().execute(() -> {
                List<String> ids = new ArrayList<>();
                for (String[] p : s.packs) ids.add(p[0]);
                apply(ids);
                Toasts.push(Icons.CHECK, "Profile enabled", f == 0 ? s.name : s.name + " (" + f + " pack" + (f == 1 ? "" : "s") + " could not be downloaded)", false);
                done.run();
            });
        });
    }

    /** Copies a community profile into the local list without enabling it. */
    public static synchronized void keep(Shared s) {
        if (profiles == null) load();
        List<String> ids = new ArrayList<>();
        for (String[] p : s.packs) ids.add(p[0]);
        profiles.removeIf(p -> p.name().equalsIgnoreCase(s.name));
        profiles.add(new Profile(s.name, List.copyOf(ids)));
        save();
    }

    public static void report(Shared s) {
        post(s, "report", () -> toast("Community", "Thanks, this profile will be reviewed"));
    }

    public static void delete(Shared s, Runnable done) {
        post(s, "delete", () -> Minecraft.getInstance().execute(done));
    }

    private static void post(Shared s, String action, Runnable ok) {
        CompletableFuture.runAsync(() -> {
            try {
                HttpResponse<String> r = HTTP.send(request("/v2/packs/profiles/" + s.id + "/" + action).POST(HttpRequest.BodyPublishers.noBody()).build(),
                        HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() == 200) ok.run();
                else toast("Community", message(r));
            } catch (Exception e) {
                toast("Community", "Could not reach the community server");
            }
        });
    }
}
