#!/bin/bash
# Allège le vidéoprojecteur JMGO PicoFlix : désactive des applis superflues (réversible).
# Usage : ./alleger.sh <ip:port> desactiver|remettre
set -e
ADB="$HOME/Library/Android/sdk/platform-tools/adb"
T="$1"; ACT="${2:-desactiver}"
PKGS=(
  com.google.android.katniss                 # recherche / assistant vocal
  com.google.android.tts                     # synthèse vocale
  com.google.android.syncadapters.calendar   # synchro calendrier
  com.google.android.feedback                # retour d'expérience Google
  com.android.tv.feedbackconsent             # consentement retour d'expérience
  com.google.android.play.games              # Jeux Play
  com.google.android.youtube.tvmusic         # YouTube Music
  com.screen.casting.x                       # casting tiers (pub)
  fusion.android.tv.demo                     # mode démo magasin
  com.jmgo.helpcenter                        # centre d'aide JMGO
)
for p in "${PKGS[@]}"; do
  if [ "$ACT" = "remettre" ]; then
    echo "+ $p"; $ADB -s "$T" shell pm enable "$p" >/dev/null 2>&1 || true
  else
    echo "- $p"; $ADB -s "$T" shell pm disable-user --user 0 "$p" >/dev/null 2>&1 || echo "    (déjà absent/désactivé)"
  fi
done
echo "Fait."
