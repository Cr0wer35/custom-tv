#!/bin/bash
# Installe le lanceur sur le projecteur. Son Android refuse les installations ADB tant que la
# vérification est active : on la coupe le temps de l'install, et on la remet dans tous les cas.
# Usage : ./installer.sh <ip:port>
set -euo pipefail
cd "$(dirname "$0")"
ADB="$HOME/Library/Android/sdk/platform-tools/adb"
DEV="${1:?usage: $0 <ip:port>}"
tv() { "$ADB" -s "$DEV" shell "$@" </dev/null | tr -d '\r'; }
[ -f build/lanceur.apk ] || ./construire.sh
"$ADB" -s "$DEV" push build/lanceur.apk /data/local/tmp/lanceur.apk >/dev/null
remettre() { tv settings put global verifier_verify_adb_installs 1; tv rm -f /data/local/tmp/lanceur.apk; echo "vérification : $(tv settings get global verifier_verify_adb_installs)"; }
trap remettre EXIT
tv settings put global verifier_verify_adb_installs 0
tv pm install -r /data/local/tmp/lanceur.apk
