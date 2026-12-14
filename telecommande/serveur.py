#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Télécommande web pour le vidéoprojecteur JMGO PicoFlix.
Sert une page sans pub, et relaie les appuis au projecteur par ADB.
Lancer :  python3 serveur.py
Puis ouvrir sur le téléphone :  http://<ip-du-mac>:8765
"""

import json, os, re, subprocess, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

HERE = os.path.dirname(os.path.abspath(__file__))
ADB = os.path.expanduser("~/Library/Android/sdk/platform-tools/adb")
PORT_WEB = 8765


def _config():
    """Adresse et nom mDNS du projecteur, propres à la maison : dans projecteur.local.json (non publié)."""
    chemin = os.path.join(HERE, "projecteur.local.json")
    try:
        with open(chemin, encoding="utf-8") as f:
            c = json.load(f)
        return c["ip"], c["mdns"]
    except (OSError, KeyError, ValueError):
        sys.exit(
            f"Il manque {chemin} : copiez projecteur.exemple.json et remplissez-le."
        )


IP, INSTANCE = _config()

_target = None  # "ip:port" courant du débogage ADB
_lock = threading.Lock()


def _sh(args, t=6):
    try:
        return subprocess.run(args, capture_output=True, text=True, timeout=t)
    except Exception:
        return None


def resolve_port():
    """Retrouve le port de débogage courant (il change à chaque redémarrage)."""
    p = subprocess.Popen(
        ["dns-sd", "-L", INSTANCE, "_adb-tls-connect._tcp", "local."],
        stdout=subprocess.PIPE,
        stderr=subprocess.DEVNULL,
        text=True,
    )
    port = None
    t0 = time.time()
    try:
        while time.time() - t0 < 6:
            line = p.stdout.readline()
            if not line:
                break
            # le port est après "can be reached at <hôte>:PORT" (ne pas confondre avec l'heure en début de ligne)
            m = re.search(r"can be reached at \S*?:(\d+)", line)
            if m:
                port = m.group(1)
                break
    finally:
        p.terminate()
    return port


def from_devices():
    """Repli fiable : lit un projecteur déjà connecté dans `adb devices`."""
    r = _sh([ADB, "devices"], 4)
    if not r or r.returncode != 0:
        return None
    for line in r.stdout.splitlines():
        m = re.match(rf"({re.escape(IP)}:\d+)\s+device\b", line.strip())
        if m:
            return m.group(1)
    return None


def connected(tgt):
    r = _sh([ADB, "-s", tgt, "get-state"], 4)
    return bool(r and r.returncode == 0 and "device" in r.stdout)


def ensure():
    """Garantit une connexion ADB vivante, en retrouvant le port si besoin."""
    global _target
    with _lock:
        if _target and connected(_target):
            return _target
        # un projecteur déjà connecté dans le daemon adb ?
        d = from_devices()
        if d and connected(d):
            _target = d
            return d
        # ré-essayer le dernier port connu
        if _target:
            _sh([ADB, "connect", _target], 5)
            if connected(_target):
                return _target
        # sinon, retrouver le port par mDNS
        port = resolve_port()
        if port:
            tgt = f"{IP}:{port}"
            _sh([ADB, "connect", tgt], 5)
            if connected(tgt):
                _target = tgt
                return tgt
        _target = None
        return None


def send_key(code):
    tgt = ensure()
    if not tgt:
        return False
    r = _sh([ADB, "-s", tgt, "shell", "input", "keyevent", str(int(code))], 6)
    return bool(r and r.returncode == 0)


def launch(pkg):
    tgt = ensure()
    if not tgt:
        return False
    r = _sh(
        [
            ADB,
            "-s",
            tgt,
            "shell",
            "monkey",
            "-p",
            pkg,
            "-c",
            "android.intent.category.LAUNCHER",
            "1",
        ],
        8,
    )
    return bool(r and r.returncode == 0)


# Page de secours à ouvrir dans le navigateur du projecteur quand plus rien ne mène aux réglages
# (accueil Google désactivé, débogage coupé) : les liens « intent: » ouvrent les écrans d'Android.
SECOURS = """<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>Réglages</title>
<style>
body{margin:0;min-height:100vh;display:flex;flex-direction:column;justify-content:center;align-items:center;gap:40px;
background:#111214;font-family:sans-serif;color:#fff}
h1{font-weight:500;font-size:44px;margin:0 0 10px}
a{display:block;width:900px;padding:38px;border-radius:24px;background:#2a2c30;color:#fff;font-size:42px;
text-align:center;text-decoration:none;outline:none;border:6px solid transparent}
a:focus,a:hover{background:#f4f4f2;color:#131415;border-color:#fff}
p{color:#b5b6b4;font-size:26px;margin:0}
</style></head><body>
<h1>Accueil du projecteur</h1>
<a href="/accueil.apk" autofocus>Installer le nouvel accueil</a>
<p>Puis : Installer. Si Android le demande, autorise TV Bro à installer des applis.</p>
</body></html>"""

# Fichiers de l'accueil réutilisés par la page (même police, mêmes logos, même tableau) : liste fermée.
FICHIERS = {
    "/police.ttf": ("../accueil/assets/police.ttf", "font/ttf"),
    "/fond.jpg": ("../projecteur/lanceur/assets/fond.jpg", "image/jpeg"),
}
for _n in ("netflix", "youtube", "canal"):
    FICHIERS[f"/logos/{_n}.png"] = (f"../accueil/assets/logos/{_n}.png", "image/png")

# touches Android
KEYS = {
    "up": 19,
    "down": 20,
    "left": 21,
    "right": 22,
    "ok": 23,
    "back": 4,
    "home": 3,
    "menu": 82,
    "volup": 24,
    "voldown": 25,
    "mute": 164,
    "power": 26,
    "playpause": 85,
    "rewind": 89,
    "forward": 90,
}
def reglages():
    """Ouvre les réglages d'Android. La touche Réglages de la télécommande physique ne marche plus :
    Android l'envoie au panneau rapide de l'accueil Google, désactivé, et ne laisse aucune autre appli la prendre."""
    tgt = ensure()
    if not tgt:
        return False
    r = _sh([ADB, "-s", tgt, "shell", "am", "start", "-a", "android.settings.SETTINGS"], 8)
    return bool(r and r.returncode == 0)


APPS = {
    "netflix": "com.netflix.ninja",
    "youtube": "com.google.android.youtube.tv",
    "canal": "com.canal.android.canal",
    "browser": "com.phlox.tvwebbrowser",
}


def page():
    with open(os.path.join(HERE, "remote.html"), "rb") as f:
        return f.read()


class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def _send(self, body, ctype="text/html; charset=utf-8", code=200):
        b = body.encode() if isinstance(body, str) else body
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(b)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(b)

    def do_GET(self):
        if self.path == "/" or self.path.startswith("/?"):
            try:
                self._send(page())
            except OSError:
                self._send("remote.html introuvable", code=500)
        elif self.path in FICHIERS:
            chemin, ctype = FICHIERS[self.path]
            try:
                with open(os.path.join(HERE, chemin), "rb") as f:
                    data = f.read()
            except OSError:
                self._send("", code=404)
                return
            self.send_response(200)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "max-age=86400")
            self.end_headers()
            self.wfile.write(data)
        elif self.path.rstrip("/") in ("/r", "/reglages"):
            self._send(SECOURS)
        elif self.path == "/accueil.apk":
            apk = os.path.join(HERE, "..", "accueil", "build", "accueil.apk")
            try:
                with open(apk, "rb") as f:
                    data = f.read()
            except OSError:
                self._send("accueil.apk introuvable : lancer accueil/construire.sh", code=404)
                return
            self.send_response(200)
            self.send_header("Content-Type", "application/vnd.android.package-archive")
            self.send_header("Content-Disposition", 'attachment; filename="accueil.apk"')
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
        else:
            self._send("", code=404)

    def do_POST(self):
        from urllib.parse import urlparse, parse_qs

        u = urlparse(self.path)
        q = parse_qs(u.query)
        ok = False
        if u.path == "/k":
            c = (q.get("c") or [""])[0]
            if c in KEYS:
                ok = send_key(KEYS[c])
        elif u.path == "/app":
            p = (q.get("p") or [""])[0]
            if p in APPS:
                ok = launch(APPS[p])
            elif p == "reglages":
                ok = reglages()
        self._send("1" if ok else "0", "text/plain")


def main():
    # la page répond tout de suite ; la connexion au projecteur se cherche à côté
    threading.Thread(target=ensure, daemon=True).start()
    srv = ThreadingHTTPServer(("0.0.0.0", PORT_WEB), H)
    ip = (
        subprocess.run(
            ["ipconfig", "getifaddr", "en0"], capture_output=True, text=True
        ).stdout.strip()
        or "<ip-du-mac>"
    )
    print(f"Télécommande prête :  http://{ip}:{PORT_WEB}")
    print(
        "Projecteur : recherche en cours (retrouvé au plus tard au 1er appui)",
        flush=True,
    )
    srv.serve_forever()


if __name__ == "__main__":
    main()
