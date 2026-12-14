#!/bin/bash
# Durée des animations d'Android. Usage : ./vitesse.sh <ip:port> rapide|origine   (origine = valeurs relevées avant tout changement)
set -euo pipefail
A="$HOME/Library/Android/sdk/platform-tools/adb"; T="$1"
case "$2" in
  rapide) for k in window_animation_scale transition_animation_scale animator_duration_scale; do "$A" -s "$T" shell settings put global $k 0.5; done ;;
  origine) for k in window_animation_scale transition_animation_scale; do "$A" -s "$T" shell settings put global $k 1.0; done; "$A" -s "$T" shell settings delete global animator_duration_scale ;;
  *) echo "rapide ou origine"; exit 1 ;;
esac
for k in window_animation_scale transition_animation_scale animator_duration_scale; do echo "$k $("$A" -s "$T" shell settings get global $k)"; done
