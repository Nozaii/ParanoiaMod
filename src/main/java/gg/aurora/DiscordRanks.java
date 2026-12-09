package gg.aurora;

import com.google.gson.JsonObject;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rang venu du serveur Discord Paranoia (boost ou rôle listé côté serveur, voir server/src/discord_roles.js),
 * pour les joueurs qui ont lié leur Discord : un badge devant le pseudo et sa couleur.
 */
public final class DiscordRanks {
    private DiscordRanks() {}

    /** @param color RGB, -1 = pas de couleur imposée */
    public record Rank(String label, int color, boolean booster) {}

    private static final Map<UUID, Rank> RANKS = new ConcurrentHashMap<>();

    /** Lit « guild » dans l'objet discord d'un profil (absent ou null = aucun rang). */
    public static void put(UUID id, JsonObject discord) {
        Rank r = null;
        try {
            if (discord != null && discord.has("guild") && discord.get("guild").isJsonObject()) {
                JsonObject g = discord.getAsJsonObject("guild");
                boolean booster = g.has("booster") && g.get("booster").getAsBoolean();
                if (g.has("rank") && g.get("rank").isJsonObject()) {
                    JsonObject k = g.getAsJsonObject("rank");
                    String label = k.has("label") ? k.get("label").getAsString() : "";
                    int color = k.has("color") && !k.get("color").isJsonNull() ? k.get("color").getAsInt() & 0xFFFFFF : -1;
                    if (!label.isBlank()) r = new Rank(label.length() > 24 ? label.substring(0, 24) : label, color, booster);
                }
            }
        } catch (RuntimeException e) {
            r = null;
        }
        if (r == null) RANKS.remove(id);
        else RANKS.put(id, r);
    }

    /** Rang affiché pour ce joueur, ou null (réglage coupé, pas de rang). */
    public static Rank of(UUID id) {
        return id == null || !Settings.showDiscordRanks ? null : RANKS.get(id);
    }
}
