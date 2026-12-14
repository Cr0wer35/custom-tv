# custom-tv

Accueils maison pour Google TV, sans pub et sans superflu, pilotés depuis un Mac par ADB sans fil.

| Dossier | Appareil | Ce que c'est |
|---|---|---|
| `accueil/` | Télé (TCL) et vidéoprojecteur (JMGO PicoFlix), Google TV | Accueil en verre (OpenGL), veille « tableau » avec ~1 200 œuvres, photos envoyées depuis l'iPhone par QR code. La même appli sur les deux ; sous 2,2 Go de RAM (le projecteur), elle rend sa mémoire graphique dès qu'une appli passe devant. |
| `projecteur/lanceur/` | Vidéoprojecteur | Ancien accueil léger (une vue dessinée, sans OpenGL), gardé comme secours ; plus installé. |
| `telecommande/` | Téléphone | Télécommande web sans pub pour le projecteur : le Mac relaie les touches par ADB. |
| `bibliotheque/` | — | Scripts qui construisent le catalogue d'œuvres depuis Wikidata et Wikimedia Commons. |
| racine, `projecteur/` | — | Scripts réversibles : choisir l'accueil, alléger, écran de veille, vitesse des animations, sauvegarde. |

La télécommande web reprend le même style que l'accueil : police, cartes, tableau en fond.

## Prérequis

- Android SDK : `build-tools/33.0.2`, `platforms/android-33`, `platform-tools` dans `~/Library/Android/sdk`.
- Un JDK (pour `javac` et `keytool`).
- Sur l'appareil : options pour les développeurs → **Débogage sans fil**, puis `adb pair` une fois avec le code affiché.

## Construire et installer

Pas de Gradle : chaque appli se construit avec un script.

```sh
accueil/construire.sh [ip:port]            # construit ; installe sur la télé si une adresse est donnée
projecteur/installer.sh <ip:port>          # projecteur : installe accueil/build/accueil.apk
                                           # (coupe puis remet la vérification des installs ADB)
```

Le port ADB change à chaque redémarrage et à chaque réactivation du débogage sans fil. Pour le retrouver :

```sh
dns-sd -B _adb-tls-connect._tcp local.          # liste les appareils
dns-sd -L <nom-trouvé> _adb-tls-connect._tcp local.
```

### Clés de signature

Chaque `construire.sh` crée sa clé (`cle.jks`) la première fois. **Elles ne sont pas dans ce dépôt et doivent être sauvegardées à part.** Sans la même clé, Android refuse la mise à jour : il faut désinstaller, ce qui efface les réglages et les photos de la télé.

## Mettre l'accueil sur la touche Accueil

```sh
./accueil-defaut.sh <ip:port> maison|google              # télé
projecteur/accueil-defaut.sh <ip:port> maison|google     # projecteur
```

`maison` désactive l'accueil Google et l'assistant de configuration, seul moyen pour qu'Android laisse la touche Accueil à une appli tierce. `google` remet tout comme avant.

⚠️ Sur les deux appareils, désactiver l'assistant de configuration a fait oublier le Wi-Fi une fois. Gardez une télécommande physique fonctionnelle pour le reconnecter.

## Télécommande web

```sh
cp telecommande/projecteur.exemple.json telecommande/projecteur.local.json   # puis remplir ip et mdns
telecommande/lancer.sh
```

Ouvrez ensuite `http://<ip-du-mac>:8765` sur le téléphone, et dans Safari choisissez « Sur l'écran d'accueil » pour l'utiliser comme une appli. Elle fonctionne tant que le Mac est allumé.

## Crédits

Œuvres et photos de Wikimedia Commons, police Hanken Grotesk (OFL). Le détail est dans [CREDITS.md](CREDITS.md).
