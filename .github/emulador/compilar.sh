#!/usr/bin/env bash
# Compila la app y unas apps señuelo (la misma app con otro nombre y paquete).
set -euo pipefail
OUT=${1:?carpeta de salida}; mkdir -p "$OUT"
GRADLE=app/build.gradle.kts
TEXTOS=app/src/main/res/values/strings.xml
MANIFEST=app/src/main/AndroidManifest.xml
APK=app/build/outputs/apk/debug/app-debug.apk

restaurar() { git checkout -q -- "$GRADLE" "$TEXTOS" "$MANIFEST"; }
trap restaurar EXIT

bash ./gradlew -q assembleDebug
cp "$APK" "$OUT/app.apk"

senuelo() { # paquete, nombre en Ajustes, nombre del icono
  restaurar
  sed -i "s/applicationId = \"app.adwarecleaner\"/applicationId = \"$1\"/" "$GRADLE"
  sed -i "s|>AdWareCleaner<|>$2<|" "$TEXTOS"
  sed -i "/<activity/,/>/ s|android:label=\"@string/app_name\"|android:label=\"$3\"|" "$MANIFEST"
  bash ./gradlew -q assembleDebug
  cp "$APK" "$OUT/$1.apk"
}
senuelo com.fake.cleaner "Super Cleaner"  "Super Cleaner"
senuelo com.fake.boost   "Phone Boost"    "Phone Boost"
senuelo com.fake.clon    "Settings"       "Settings"
senuelo com.fake.doble   "Utils"          "Phone Cleaner"
senuelo com.fake.blanco  "\&#8203;"       "\&#8203;"
senuelo com.fake.lector  "PDF Editor"     "PDF Editor"
senuelo com.fake.normal  "Mi Agenda"      "Mi Agenda"
