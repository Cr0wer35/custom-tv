#!/bin/bash
# Désactive les applis inutiles de la télé, ou les remet. Rien n'est désinstallé.
# Usage : ./alleger.sh <ip:port> desactiver|remettre [paquet…]   (sans paquet : toute la liste)
set -euo pipefail
ADB="$HOME/Library/Android/sdk/platform-tools/adb"
DEV="${1:?usage: $0 <ip:port> desactiver|remettre}"; ACTION="${2:?desactiver ou remettre}"
PAQUETS=(
  com.tcl.waterfall.overseas      # fil de contenus TCL
  com.tcl.channelplus             # chaînes gratuites TCL avec pubs
  com.tcl.messagebox              # messages promotionnels
  com.tcl.esticker                # étiquette de démo magasin
  com.tcl.logkit                  # journaux envoyés à TCL
  com.tcl.smartalexa              # Alexa
  com.tcl.ocean.instructions      # mode d'emploi
  com.tcl.repairguide             # guide de dépannage
  com.tcl.magiconnectfree         # télécommande par téléphone TCL
  com.tcl.gamebar                 # barre de jeu
  com.tcl.gallery                 # galerie TCL
  com.tcl.exhibit                 # vitrine TCL
  tv.mopa.ginga                   # télé interactive brésilienne
  com.google.android.play.games   # jeux Google
  com.google.android.youtube.tvmusic  # YouTube Music
  com.google.android.feedback     # rapports envoyés à Google
  com.android.printspooler        # impression
  com.google.android.syncadapters.calendar  # agenda
)
[ $# -le 2 ] || PAQUETS=("${@:3}")
for p in "${PAQUETS[@]}"; do
  case "$ACTION" in
    desactiver) r=$("$ADB" -s "$DEV" shell pm disable-user --user 0 "$p" </dev/null 2>&1 | tail -1) || true ;;
    remettre)   r=$("$ADB" -s "$DEV" shell pm enable --user 0 "$p" </dev/null 2>&1 | tail -1) || true ;;
    *) echo "action inconnue : $ACTION"; exit 1 ;;
  esac
  echo "$p : $r"
done
