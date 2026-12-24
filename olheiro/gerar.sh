#!/bin/bash
# Gera Olheiro.apk (Ubuntu: apt install aapt apksigner zipalign dalvik-exchange libandroid-23-java openjdk-21-jdk)
set -e; cd "$(dirname "$0")"; J=/usr/lib/android-sdk/platforms/android-23/android.jar; rm -rf build; mkdir -p build/c
V=${1:-1}
javac -nowarn --release 8 -cp $J -d build/c $(find src -name '*.java') 2>&1 | grep -vE 'Picked up|warning|^$' || true
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/c 2>&1 | grep -v 'Picked up' || true
aapt package -f -M AndroidManifest.xml -S res -A assets -I $J --min-sdk-version 29 --target-sdk-version 34 --version-code $V --version-name 0.$V -0 wasm -0 tflite -0 woff2 -0 arsc -F build/a.apk
(cd build && aapt add a.apk classes.dex >/dev/null); zipalign -p -f 4 build/a.apk build/b.apk
[ -f chave.jks ] || keytool -genkeypair -keystore chave.jks -storepass "${SENHA:?defina SENHA}" -keypass "$SENHA" -alias olheiro -keyalg RSA -keysize 2048 -validity 12000 -dname "CN=Olheiro" 2>/dev/null
apksigner sign --ks chave.jks --ks-pass pass:${SENHA:?defina SENHA} --v2-signing-enabled true --min-sdk-version 29 --out Olheiro.apk build/b.apk 2>&1 | grep -v 'Picked up' || true
rm -f Olheiro.apk.idsig
