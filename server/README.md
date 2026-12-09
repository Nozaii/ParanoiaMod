# Serveur des nametags Paranoia (Cloudflare, gratuit)

Le mod y publie ton dégradé de nametag et y récupère celui des autres joueurs du mod.
L'identité est vérifiée par Mojang (`hasJoined`) : ton token Minecraft n'est jamais envoyé ici.

## Déploiement (une seule fois, ~5 min)

1. Crée un compte gratuit sur https://dash.cloudflare.com
2. Dans ce dossier `server/` :

```bash
npx wrangler login
```

```bash
npx wrangler kv namespace create PROFILES
```

3. Copie l'`id` affiché dans `wrangler.toml` (à la place de `REMPLACE_PAR_TON_ID_KV`).
4. Déploie :

```bash
npx wrangler deploy
```

5. Le serveur officiel est déployé sur `https://paranoia-nametags.paranoiaclient-fr.workers.dev`.
   Cette adresse est intégrée au mod (`NametagSync.DEFAULT_API`) : rien à configurer pour les joueurs.
   Pour redéployer après une modification de `src/index.js` : `npx wrangler deploy`.

## Limites du plan gratuit

100 000 requêtes et 1 000 écritures par jour. Le mod ne publie qu'au démarrage et quand
tu modifies ton nametag, et ne cherche les autres joueurs qu'une fois toutes les 3 minutes.

## Rôles Discord (badge et couleur de pseudo)

Les joueurs qui ont lié leur Discord peuvent avoir un badge et une couleur de pseudo dans le jeu
selon leur boost ou leurs rôles sur le serveur Discord Paranoia (`src/discord_roles.js`).

1. Sur https://discord.com/developers/applications, dans l'application déjà utilisée pour la liaison :
   onglet **Bot**, crée le bot et copie son token. Invite-le sur le serveur (scope `bot`, aucune permission).
2. Token en secret (jamais dans le dépôt) :

```bash
npx wrangler secret put DISCORD_BOT_TOKEN
```

3. Dans `wrangler.toml`, décommente le bloc `[vars]` des rôles et remplis l'id du serveur et des rôles
   (clic droit > Copier l'identifiant, mode développeur de Discord activé), du plus important au moins important.
4. `npx wrangler deploy`. Les rôles sont relus à la liaison puis toutes les 6 heures au plus.
   Seuls les rôles listés sortent du serveur.
