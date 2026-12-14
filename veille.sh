#!/bin/bash
# Écran de veille : le tableau du salon, ou celui de Google d'origine.
# Usage : ./veille.sh <ip:port> tableau|google
set -euo pipefail
ADB="$HOME/Library/Android/sdk/platform-tools/adb"
DEV="${1:?usage: $0 <ip:port> tableau|google}"; CHOIX="${2:?tableau ou google}"
tv() { "$ADB" -s "$DEV" shell "$@" </dev/null | tr -d '\r'; }
case "$CHOIX" in
  tableau) C=tv.salon.accueil/tv.salon.accueil.VeilleService; ARRET=3600000 ;;                    # extinction après 1 h
  google)  C=com.google.android.apps.tv.dreamx/.service.Backdrop; ARRET=1139000 ;;                # valeurs d'origine
  *) echo "choix inconnu : $CHOIX"; exit 1 ;;
esac
tv settings put secure screensaver_components "$C"
tv settings put secure screensaver_default_component "$C"
tv settings put secure screensaver_enabled 1
tv settings put secure sleep_timeout "$ARRET"
echo "Veille : $(tv settings get secure screensaver_components) — extinction après $(( $(tv settings get secure sleep_timeout) / 60000 )) min"
