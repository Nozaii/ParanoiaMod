#!/bin/sh
# Installe le jar 1.21.11 dans chaque instance Paranoia qui a déjà le mod.
#
# Garde-fous :
#  - refuse si le jeu tourne (remplacer un jar ouvert par la JVM corrompt la lecture des ressources du mod :
#    Minecraft retire alors tous les packs de ressources) ;
#  - refuse si le jar en place a été compilé depuis un commit absent de celui-ci (paranoia-build.txt) :
#    l'installer ferait perdre le travail d'une autre branche (ex. un design plus récent).
# FORCE=1 passe outre le second garde-fou (jar installé sans empreinte, ou commit inconnu ici).
ROOT="/c/Users/RTX 3070/AppData/Roaming/.paranoia-client/instances"

if powershell -NoProfile -Command "if (Get-CimInstance Win32_Process -Filter \"Name='java.exe' or Name='javaw.exe'\" | Where-Object { \$_.CommandLine -like '*paranoia-client*' }) { exit 0 } else { exit 1 }"; then
  echo "Jeu en cours : ferme Minecraft avant d'installer." >&2
  exit 1
fi

JAR=$(ls -t versions/1.21.11/build/libs/ParanoiaMod-*+1.21.11.jar 2>/dev/null | grep -v sources | head -1)
[ -n "$JAR" ] || { echo "Aucun jar : lance ./gradlew :1.21.11:build" >&2; exit 1; }
NEW=$(unzip -p "$JAR" paranoia-build.txt 2>/dev/null)
[ -n "$NEW" ] || { echo "$JAR n'a pas d'empreinte de commit : recompile-le" >&2; exit 1; }

status=0
for D in "$ROOT"/*/mods; do
  OLD_JAR=$(ls "$D"/ParanoiaMod-*.jar "$D"/aurora-*.jar 2>/dev/null | head -1)
  [ -n "$OLD_JAR" ] || continue
  NAME=$(basename "$(dirname "$D")")
  if [ -z "$FORCE" ]; then
    OLD=$(unzip -p "$OLD_JAR" paranoia-build.txt 2>/dev/null)
    if [ -z "$OLD" ]; then
      echo "$NAME : ignorée, $(basename "$OLD_JAR") n'a pas d'empreinte (FORCE=1 pour remplacer)" >&2
      status=1; continue
    fi
    if ! git merge-base --is-ancestor "$OLD" "$NEW" 2>/dev/null; then
      echo "$NAME : ignorée, le jar installé ($OLD) contient des commits absents de $NEW. Fusionne sa branche d'abord." >&2
      status=1; continue
    fi
  fi
  rm -f "$D"/aurora-*.jar "$D"/ParanoiaMod-*.jar "$D/.aurora-update.jar"
  cp "$JAR" "$D/" && echo "$NAME : $(basename "$JAR")"
done
exit $status
