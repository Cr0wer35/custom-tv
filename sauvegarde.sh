#!/bin/bash
# Lecture seule : photographie l'état de la télé avant toute modification.
# Usage : ./sauvegarde.sh <ip:port>
set -euo pipefail
ADB="$HOME/Library/Android/sdk/platform-tools/adb"
DEV="${1:?usage: $0 <ip:port>}"
OUT="$(cd "$(dirname "$0")" && pwd)/sauvegarde-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$OUT"
sh_tv() { "$ADB" -s "$DEV" shell "$@" </dev/null; }
sh_tv getprop > "$OUT/proprietes.txt"
sh_tv pm list packages -f > "$OUT/paquets-tous.txt"
sh_tv pm list packages -s > "$OUT/paquets-systeme.txt"
sh_tv pm list packages -3 > "$OUT/paquets-installes.txt"
sh_tv pm list packages -d > "$OUT/paquets-desactives.txt"
sh_tv cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME > "$OUT/accueil-actuel.txt"
for n in global secure system; do sh_tv settings list "$n" > "$OUT/reglages-$n.txt"; done
sh_tv dumpsys meminfo > "$OUT/memoire.txt"
sh_tv df -h > "$OUT/stockage.txt" || true
wc -l "$OUT"/paquets-*.txt
echo "Sauvegarde : $OUT"
