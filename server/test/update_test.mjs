// Test local des routes /v1/update avec un faux KV (aucun déploiement) :
//   node server/test/update_test.mjs
import worker from "../src/index.js";
import assert from "node:assert/strict";

const store = new Map([
  ["update:manifest", { version: "1.9.21" }],
  ["update:manifest:26.3", { version: "1.9.23+26.3" }],
  ["update:jar:26.3", new Uint8Array([1, 2, 3]).buffer],
]);
const env = {
  PROFILES: {
    get: async (k) => store.get(k) ?? null,
    list: async ({ prefix }) => ({ keys: [...store.keys()].filter((k) => k.startsWith(prefix)).map((name) => ({ name })) }),
  },
};
const get = (path) => worker.fetch(new Request("https://x" + path), env);

assert.equal((await (await get("/v1/update")).json()).version, "1.9.21"); // anciens clients : clé figée
assert.equal((await (await get("/v1/update?mc=26.3")).json()).version, "1.9.23+26.3");
assert.equal((await get("/v1/update?mc=26.2")).status, 404); // jamais de repli sur le jar d'une autre version
assert.equal((await get("/v1/update?mc=../x")).status, 400);
assert.equal((await (await get("/v1/update/jar?mc=26.3")).arrayBuffer()).byteLength, 3);
assert.equal((await get("/v1/update/jar")).status, 404);
assert.deepEqual((await (await get("/v1/update/versions")).json()).minecraft, ["26.3"]);
console.log("update_test ok");
