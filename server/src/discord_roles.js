/**
 * Rôles du serveur Discord Paranoia, lus par un bot pour les comptes liés (live.js) : boost et rôles importants
 * donnent un badge et une couleur de pseudo dans le jeu.
 *
 * Configuration (rien n'est actif tant qu'elle manque) :
 *   secret DISCORD_BOT_TOKEN   token du bot, invité sur le serveur (aucune permission requise, intent « Server Members »
 *                              inutile : la route membre par membre n'en a pas besoin)
 *                              npx wrangler secret put DISCORD_BOT_TOKEN
 *   var DISCORD_GUILD_ID       id du serveur Discord
 *   var DISCORD_ROLES          JSON, du plus important au moins important :
 *                              [{ "id": "123…", "label": "Staff", "color": "#FF5555" }, …]
 *   var DISCORD_BOOSTER_COLOR  couleur des boosters sans autre rôle listé (défaut #F47FFF)
 *
 * Seuls les rôles listés sortent du serveur : les autres rôles d'un membre ne sont jamais exposés.
 */

const ROLES_TTL = 6 * 3600 * 1000;
const REFRESH_PER_CALL = 4;
const SNOWFLAKE = /^\d{5,25}$/;
const COLOR = /^#?[0-9a-fA-F]{6}$/;

/** Rôles configurés, nettoyés ; [] si la variable est absente ou invalide. */
export function roleConfig(env) {
  let list = [];
  try {
    list = JSON.parse(env.DISCORD_ROLES || "[]");
  } catch {
    return [];
  }
  if (!Array.isArray(list)) return [];
  return list
    .filter((r) => r && SNOWFLAKE.test(String(r.id)) && typeof r.label === "string")
    .slice(0, 16)
    .map((r) => ({ id: String(r.id), label: r.label.slice(0, 24), color: COLOR.test(String(r.color || "")) ? parseInt(String(r.color).replace("#", ""), 16) : null }));
}

export function rolesEnabled(env) {
  return !!(env.DISCORD_BOT_TOKEN && SNOWFLAKE.test(String(env.DISCORD_GUILD_ID || "")));
}

let columnsReady = false;
async function columns(env) {
  if (columnsReady) return;
  columnsReady = true;
  for (const col of ["guild_roles TEXT", "booster INTEGER NOT NULL DEFAULT 0", "roles_at INTEGER NOT NULL DEFAULT 0"]) {
    try {
      await env.DB.prepare(`ALTER TABLE discord_links ADD COLUMN ${col}`).run();
    } catch {
      // déjà présente
    }
  }
}

/**
 * Lit le membre sur le serveur Discord et garde ses rôles listés et son boost. Une erreur réseau garde
 * l'ancien état (nouvel essai au prochain passage), un compte absent du serveur n'a ni rôle ni boost.
 */
export async function refreshRoles(env, uuid, discordId) {
  if (!rolesEnabled(env) || !SNOWFLAKE.test(String(discordId))) return;
  await columns(env);
  let roles = [], booster = 0;
  try {
    const r = await fetch(`https://discord.com/api/v10/guilds/${env.DISCORD_GUILD_ID}/members/${discordId}`, {
      headers: { authorization: `Bot ${env.DISCORD_BOT_TOKEN}` },
    });
    if (r.status === 200) {
      const m = await r.json();
      const has = new Set(Array.isArray(m.roles) ? m.roles.map(String) : []);
      roles = roleConfig(env).filter((c) => has.has(c.id)).map((c) => c.id);
      booster = m.premium_since ? Date.parse(m.premium_since) || 1 : 0;
    } else if (r.status !== 404) {
      return;
    }
  } catch {
    return;
  }
  await env.DB.prepare("UPDATE discord_links SET guild_roles = ?2, booster = ?3, roles_at = ?4 WHERE uuid = ?1")
    .bind(uuid, JSON.stringify(roles), booster, Date.now()).run();
}

/**
 * Ajoute « guild » aux infos Discord publiques : { booster, rank: { label, color } | null }. Le rang est le
 * premier rôle listé que le joueur a ; un booster sans rôle listé a le rang « Booster ». Les lignes trop
 * anciennes sont relues (quelques-unes par appel).
 */
export async function decorate(env, uuids, out) {
  if (!rolesEnabled(env) || !uuids.length) return;
  await columns(env);
  const marks = uuids.map((_, i) => `?${i + 1}`).join(",");
  const rows = (await env.DB.prepare(`SELECT uuid, discord_id, guild_roles, booster, roles_at FROM discord_links WHERE uuid IN (${marks})`)
    .bind(...uuids).all()).results;
  const now = Date.now();
  let budget = REFRESH_PER_CALL;
  const config = roleConfig(env);
  for (const r of rows) {
    let { guild_roles: saved, booster, roles_at: at } = r;
    if (budget > 0 && (!at || now - at > ROLES_TTL)) {
      budget--;
      await refreshRoles(env, r.uuid, r.discord_id);
      const fresh = await env.DB.prepare("SELECT guild_roles, booster FROM discord_links WHERE uuid = ?1").bind(r.uuid).first();
      if (fresh) ({ guild_roles: saved, booster } = fresh);
    }
    let ids = [];
    try {
      ids = JSON.parse(saved || "[]");
    } catch {}
    const role = config.find((c) => ids.includes(c.id));
    const boostColor = COLOR.test(String(env.DISCORD_BOOSTER_COLOR || "")) ? parseInt(String(env.DISCORD_BOOSTER_COLOR).replace("#", ""), 16) : 0xf47fff;
    const rank = role ? { label: role.label, color: role.color } : booster ? { label: "Booster", color: boostColor } : null;
    if (out[r.uuid]) out[r.uuid].guild = { booster: !!booster, rank };
  }
}
