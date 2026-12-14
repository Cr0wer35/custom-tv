#!/bin/bash
# Installe une de nos applis sur le projecteur. Son Android refuse les installations ADB tant que la
# vérification est active : on la coupe le temps de l'install, et on la remet dans tous les cas.
# Usage : ./installer.sh <ip:port> [fichier.apk]   (par défaut : l'accueil, accueil/build/accueil.apk)
set -euo pipefail
cd "$(dirname "$0")"
ADB="$HOME/Library/Android/sdk/platform-tools/adb"
DEV="${1:?usage: $0 <ip:port> [fichier.apk]}"
APK="${2:-../accueil/build/accueil.apk}"
[ -f "$APK" ] || { echo "introuvable : $APK (lancer le construire.sh correspondant)"; exit 1; }
tv() { "$ADB" -s "$DEV" shell "$@" </dev/null | tr -d '\r'; }
"$ADB" -s "$DEV" push "$APK" /data/local/tmp/appli.apk >/dev/null
remettre() { tv settings put global verifier_verify_adb_installs 1; tv rm -f /data/local/tmp/appli.apk; echo "vérification : $(tv settings get global verifier_verify_adb_installs)"; }
trap remettre EXIT
tv settings put global verifier_verify_adb_installs 0
tv pm install -r /data/local/tmp/appli.apk
