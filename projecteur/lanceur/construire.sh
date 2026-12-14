#!/bin/bash
# Construit le lanceur léger du projecteur, sans Gradle. Usage : ./construire.sh [ip:port] (installe si une adresse est donnée)
set -euo pipefail
cd "$(dirname "$0")"
SDK="$HOME/Library/Android/sdk"; BT="$SDK/build-tools/33.0.2"; JAR="$SDK/platforms/android-33/android.jar"
rm -rf build; mkdir -p build/classes build/dex
# Clé stable : sinon le projecteur refuse la mise à jour.
[ -f cle.jks ] || keytool -genkeypair -keystore cle.jks -storepass lanceur -keypass lanceur -alias lanceur -keyalg RSA -keysize 2048 -validity 12000 -dname "CN=Lanceur Salon" >/dev/null 2>&1
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml -A assets -0 jpg -0 png build/res.zip --java build/gen
javac -nowarn -source 11 -target 11 -classpath "$JAR" -d build/classes $(find src build/gen -name '*.java') 2> build/javac.log || { cat build/javac.log; exit 1; }
"$BT/d8" --release --min-api 30 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
(cd build/dex && zip -q ../base.apk classes.dex)
"$BT/zipalign" -f 4 build/base.apk build/aligne.apk
"$BT/apksigner" sign --ks cle.jks --ks-pass pass:lanceur --out build/lanceur.apk build/aligne.apk
ls -lh build/lanceur.apk
[ $# -eq 0 ] || "$SDK/platform-tools/adb" -s "$1" install --no-incremental -r build/lanceur.apk
