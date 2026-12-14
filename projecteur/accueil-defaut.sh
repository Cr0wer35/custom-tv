#!/bin/bash
# Choisit l'accueil du vidéoprojecteur.
# maison : lanceur maison ; coupe l'accueil Google et l assistant de configuration (le composant seul est refusé par Android)
#          Surveiller le Wi-Fi après coup.
# google : remet tout comme à l'origine.
# Usage : ./accueil-defaut.sh <ip:port> maison|google
set -euo pipefail
ADB="$HOME/Library/Android/sdk/platform-tools/adb"
DEV="${1:?usage: $0 <ip:port> maison|google}"; CHOIX="${2:?maison ou google}"
tv() { "$ADB" -s "$DEV" shell "$@" </dev/null | tr -d '\r'; }
MAISON=tv.salon.accueil   # le même accueil que la télé (mode allégé automatique)
GOOGLE=com.google.android.apps.tv.launcherx
RECUP=com.google.android.tungsten.setupwraith   # assistant de config entier (Android refuse de couper RecoveryActivity seul)
accueil() { tv cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1; }
google() {
  tv pm enable --user 0 $GOOGLE >/dev/null
  tv pm enable --user 0 $RECUP >/dev/null
  tv cmd role add-role-holder android.app.role.HOME $GOOGLE
}
case "$CHOIX" in
  maison)
    tv pm list packages $MAISON | grep -q $MAISON || { echo "lanceur maison absent, je ne touche à rien"; exit 1; }
    tv cmd role add-role-holder android.app.role.HOME $MAISON
    tv pm disable-user --user 0 $GOOGLE >/dev/null
    tv pm disable-user --user 0 $RECUP >/dev/null
    case "$(accueil)" in
      $MAISON/*) ;;
      *) echo "échec : l'accueil est $(accueil) — je remets Google"; google; exit 1 ;;
    esac ;;
  google) google ;;
  *) echo "choix inconnu : $CHOIX"; exit 1 ;;
esac
echo "Accueil : $(accueil)"
