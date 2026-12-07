#!/bin/sh
# Publie les jars compilés comme mise à jour automatique (serveur Paranoia, Cloudflare KV), un par version de Minecraft.
# Usage : sh tools/publish_update.sh   (après ./gradlew build ; nécessite « npx wrangler login »)
# Clés : update:manifest:<mc> et update:jar:<mc>. Les anciennes clés sans <mc> restent figées pour les clients <= 1.9.22.
set -e
cd "$(dirname "$0")/.."
# versions actives = celles de settings.gradle.kts (versions/ peut garder des dossiers d'anciennes cibles)
MCS="1.21.11 26.2 26.3"
VERSION=$(grep '^mod.version' stonecutter.properties.toml | cut -d'"' -f2)
for MC in $MCS; do
  JAR="versions/$MC/build/libs/ParanoiaMod-$VERSION+$MC.jar"
  [ -f "$JAR" ] || { echo "Manquant : $JAR (lancer ./gradlew build)"; exit 1; }
done
for MC in $MCS; do
  JAR="versions/$MC/build/libs/ParanoiaMod-$VERSION+$MC.jar"
  SHA=$(sha256sum "$JAR" | cut -d' ' -f1)
  SIZE=$(wc -c < "$JAR" | tr -d ' ')
  printf '{"version":"%s","sha256":"%s","size":%s}' "$VERSION+$MC" "$SHA" "$SIZE" > "build/update-manifest-$MC.json"
  # jar d'abord : un client qui lit le nouveau manifeste trouve déjà le bon jar
  (cd server && npx --yes wrangler kv key put --binding PROFILES --remote "update:jar:$MC" --path "../$JAR")
  (cd server && npx --yes wrangler kv key put --binding PROFILES --remote "update:manifest:$MC" --path "../build/update-manifest-$MC.json")
  echo "Publié : $VERSION+$MC ($SIZE octets, sha256 $SHA)"
done
