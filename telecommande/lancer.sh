#!/bin/bash
# Démarre la télécommande web du projecteur (arrête d'abord celle qui tournerait déjà).
cd "$(dirname "$0")"
PID=$(lsof -nP -iTCP:8765 -sTCP:LISTEN -t 2>/dev/null); [ -n "$PID" ] && kill $PID && sleep 1
python3 serveur.py
