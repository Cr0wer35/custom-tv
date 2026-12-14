#!/bin/bash
# Met l'accueil maison sur la touche Accueil, ou rend la main à Google TV.
# Usage : ./accueil-defaut.sh <ip:port> maison|google
set -euo pipefail
ADB="$HOME/Library/Android/sdk/platform-tools/adb"
DEV="${1:?usage: $0 <ip:port> maison|google}"; CHOIX="${2:?maison ou google}"
tv() { "$ADB" -s "$DEV" shell "$@" </dev/null | tr -d '\r'; }
GOOGLE=com.google.android.apps.tv.launcherx       # accueil Google TV, priorité 2
SECOURS=com.google.android.tungsten.setupwraith   # assistant de démarrage, priorité 1, rétablit l'accueil Google
google() {
  tv pm enable --user 0 $SECOURS; tv pm enable --user 0 $GOOGLE
  tv cmd role add-role-holder android.app.role.HOME $SECOURS
}
accueil() { tv cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1; }
case "$CHOIX" in
  maison)
    tv pm list packages -e tv.salon.accueil | grep -q tv.salon.accueil || { echo "accueil maison absent, je ne touche à rien"; exit 1; }
    tv cmd role add-role-holder android.app.role.HOME tv.salon.accueil
    tv pm disable-user --user 0 $SECOURS; tv pm disable-user --user 0 $GOOGLE
    [ "$(accueil)" = tv.salon.accueil/.HomeActivity ] || { echo "échec, je rends la main à Google : $(accueil)"; google; exit 1; } ;;
  google) google ;;
  *) echo "choix inconnu : $CHOIX"; exit 1 ;;
esac
echo "Accueil : $(accueil)"
