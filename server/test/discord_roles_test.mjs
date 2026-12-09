// Test local des rôles Discord (src/discord_roles.js) : SQLite en mémoire façon D1, Discord simulé (aucun réseau) :
//   node server/test/discord_roles_test.mjs
import { DatabaseSync } from "node:sqlite";
import { decorate, refreshRoles, roleConfig } from "../src/discord_roles.js";

const sql = new DatabaseSync(":memory:");
const stmt = (q) => {
  let args = [];
  const st = {
    bind: (...a) => ((args = a), st),
    first: async () => sql.prepare(q).get(...args) ?? null,
    all: async () => ({ results: sql.prepare(q).all(...args) }),
    run: async () => ({ meta: { changes: Number(sql.prepare(q).run(...args).changes) } }),
  };
  return st;
};
sql.exec("CREATE TABLE discord_links (uuid TEXT PRIMARY KEY, discord_id TEXT NOT NULL, username TEXT NOT NULL, global_name TEXT, avatar TEXT, linked INTEGER NOT NULL)");
const env = {
  DB: { prepare: stmt },
  DISCORD_BOT_TOKEN: "test-token",
  DISCORD_GUILD_ID: "111111111111",
  DISCORD_ROLES: JSON.stringify([{ id: "900000000001", label: "Staff", color: "#FF5555" }, { id: "900000000002", label: "VIP", color: "#55FF55" }, { id: "x", label: "bad" }]),
};
const members = {
  "500000000001": { roles: ["900000000002", "900000000001", "123456789"], premium_since: null },
  "500000000002": { roles: ["123456789"], premium_since: "2026-01-01T00:00:00Z" },
};
let calls = 0, lastAuth = "";
globalThis.fetch = async (url, init) => {
  calls++;
  lastAuth = init.headers.authorization;
  const id = String(url).split("/").pop();
  return members[id] ? new Response(JSON.stringify(members[id]), { status: 200 }) : new Response("{}", { status: 404 });
};
for (const [u, d] of [["a", "500000000001"], ["b", "500000000002"], ["c", "500000000003"]])
  sql.prepare("INSERT INTO discord_links VALUES (?, ?, 'n', null, null, 0)").run(u.repeat(32), d);

let ok = 0, bad = 0;
const check = (label, cond, detail) => (cond ? ok++ : (bad++, console.log("ECHEC", label, JSON.stringify(detail))));
check("config nettoyée", roleConfig(env).length === 2 && roleConfig(env)[0].color === 0xff5555, roleConfig(env));
const ids = ["a", "b", "c"].map((c) => c.repeat(32));
const out = Object.fromEntries(ids.map((u) => [u, { name: "n" }]));
await decorate(env, ids, out);
check("bot authentifié", lastAuth === "Bot test-token", lastAuth);
check("rôle le plus important d'abord", out[ids[0]].guild.rank.label === "Staff" && out[ids[0]].guild.booster === false, out[ids[0]]);
check("booster sans rôle listé", out[ids[1]].guild.rank.label === "Booster" && out[ids[1]].guild.rank.color === 0xf47fff && out[ids[1]].guild.booster, out[ids[1]]);
check("pas sur le serveur", out[ids[2]].guild.rank === null && !out[ids[2]].guild.booster, out[ids[2]]);
check("rôles non listés jamais stockés", !sql.prepare("SELECT guild_roles FROM discord_links WHERE uuid = ?").get(ids[0]).guild_roles.includes("123456789"), "");
const before = calls;
await decorate(env, ids, Object.fromEntries(ids.map((u) => [u, {}])));
check("cache 6 h : pas de nouvel appel", calls === before, calls - before);
members["500000000001"].roles = [];
await refreshRoles(env, ids[0], "500000000001");
const o2 = { [ids[0]]: {} };
await decorate(env, [ids[0]], o2);
check("rôle retiré pris en compte", o2[ids[0]].guild.rank === null, o2);
const off = { [ids[0]]: {} };
await decorate({ ...env, DISCORD_BOT_TOKEN: "" }, [ids[0]], off);
check("sans token : rien", !("guild" in off[ids[0]]), off);

console.log(`${ok} réussis, ${bad} échecs`);
process.exit(bad ? 1 : 0);
