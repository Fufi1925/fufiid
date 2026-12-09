#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
sdk=${ANDROID_PLATFORM_JAR:?}
bt=${ANDROID_BUILD_TOOLS:?}
keys=${FUFF_SIGNING_DIR:?}
build=$(mktemp -d)
trap 'rm -rf "$build"' EXIT
mkdir -p "$build"/{gen,classes,dex} dist
zxing=${ZXING_JAR:-"$build/zxing.jar"}
r8=${R8_JAR:-"$build/r8.jar"}
if [[ ! -f "$zxing" ]]; then
    curl -fsSL https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar -o "$zxing"
fi
if [[ ! -f "$r8" ]]; then
    curl -fsSL https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.9.35/r8-8.9.35.jar -o "$r8"
fi
sha256sum --check <<CHECKSUMS
8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82  $zxing
204b2fc2b0f4e888dc0ef748b58090def1bf4185068d36abbb94841dbc7107a8  $r8
CHECKSUMS
"$bt/aapt2" compile --dir res -o "$build/res.zip"
"$bt/aapt2" link -I "$sdk" --manifest AndroidManifest.xml -A assets --java "$build/gen" --min-sdk-version 30 --target-sdk-version 34 -o "$build/base.apk" "$build/res.zip"
find src "$build/gen" -name '*.java' > "$build/sources"
javac --release 8 -encoding UTF-8 -cp "$sdk:$zxing" -d "$build/classes" @"$build/sources"
jar cf "$build/app.jar" -C "$build/classes" .
java -cp "$r8" com.android.tools.r8.D8 --min-api 30 --lib "$sdk" --output "$build/dex" "$build/app.jar" "$zxing"
(cd "$build/dex" && zip -q "$build/base.apk" classes*.dex)
"$bt/zipalign" -f 4 "$build/base.apk" "$build/aligned.apk"
java -jar "$bt/lib/apksigner.jar" sign --key "$keys/key.pkcs8" --cert "$keys/cert.pem" --out dist/Fuff-Authenticator.apk "$build/aligned.apk"
java -jar "$bt/lib/apksigner.jar" verify --verbose --print-certs dist/Fuff-Authenticator.apk
