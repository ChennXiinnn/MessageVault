#!/usr/bin/env bash
# Membangun dua aplikasi uji kecil langsung dengan alat SDK (tanpa Gradle). Pemakaian: bangun.sh <folder keluaran>
set -euo pipefail
SINI="$(cd "$(dirname "$0")" && pwd)"; OUT="$1"; mkdir -p "$OUT"
BT="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)"
JAR="$(ls -d "$ANDROID_HOME"/platforms/android-[0-9]* | sort -V | tail -1)/android.jar"
KS="$OUT/uji.keystore"
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass ujiuji -keypass ujiuji -alias uji -keyalg RSA -validity 3650 -dname CN=uji >/dev/null 2>&1
for APP in pengirim pendengar; do
  T="$(mktemp -d)"
  "$BT/aapt2" link -o "$T/a.apk" --manifest "$SINI/$APP/AndroidManifest.xml" -I "$JAR" --min-sdk-version 29 --target-sdk-version 35
  javac -nowarn -source 11 -target 11 -classpath "$JAR" -d "$T/c" "$SINI/$APP"/*.java 2>&1 | grep -v "^warning\|^Note\|warnings$" || true
  "$BT/d8" --min-api 29 --lib "$JAR" --output "$T" $(find "$T/c" -name '*.class')
  (cd "$T" && zip -q a.apk classes.dex)
  "$BT/zipalign" -f 4 "$T/a.apk" "$T/b.apk"
  "$BT/apksigner" sign --ks "$KS" --ks-pass pass:ujiuji --out "$OUT/$APP.apk" "$T/b.apk"
done
ls -la "$OUT"/*.apk
