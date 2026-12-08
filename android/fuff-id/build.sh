#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
sdk=${ANDROID_PLATFORM_JAR:?}
bt=${ANDROID_BUILD_TOOLS:?}
keys=${FUFF_SIGNING_DIR:?}
build=$(mktemp -d)
trap 'rm -rf "$build"' EXIT
mkdir -p "$build"/{gen,classes,dex} dist
aar=${WEBKIT_AAR:-"$build/webkit.aar"}
if [[ ! -f "$aar" ]]; then
    curl -fsSL https://dl.google.com/dl/android/maven2/androidx/webkit/webkit/1.14.0/webkit-1.14.0.aar -o "$aar"
fi
echo "265604786ea1c9679e3f860f7f13072375c141f46db9092ed8ef5ecd599a516d  $aar" | sha256sum --check
unzip -p "$aar" classes.jar > "$build/webkit.jar"
"$bt/aapt2" compile --dir res -o "$build/res.zip"
"$bt/aapt2" link -I "$sdk" --manifest AndroidManifest.xml -A assets --java "$build/gen" --min-sdk-version 30 --target-sdk-version 34 -o "$build/base.apk" "$build/res.zip"
find src "$build/gen" -name '*.java' > "$build/sources"
javac --release 8 -encoding UTF-8 -cp "$sdk:$build/webkit.jar" -d "$build/classes" @"$build/sources"
jar cf "$build/app.jar" -C "$build/classes" .
r8=${R8_JAR:-"$build/r8.jar"}
if [[ ! -f "$r8" ]]; then
    curl -fsSL https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.9.35/r8-8.9.35.jar -o "$r8"
fi
echo "204b2fc2b0f4e888dc0ef748b58090def1bf4185068d36abbb94841dbc7107a8  $r8" | sha256sum --check
java -cp "$r8" com.android.tools.r8.D8 --min-api 30 --lib "$sdk" --output "$build/dex" "$build/app.jar" "$build/webkit.jar"
(cd "$build/dex" && zip -q "$build/base.apk" classes.dex)
# Keep the requested decimal 10 MB download size without adding runtime code.
min_apk_bytes=10000000
apk_bytes=$(stat -c %s "$build/base.apk")
if (( apk_bytes < min_apk_bytes )); then
    truncate -s "$(( min_apk_bytes - apk_bytes ))" "$build/package-size"
    (cd "$build" && zip -0q base.apk package-size)
fi
"$bt/zipalign" -f 4 "$build/base.apk" "$build/aligned.apk"
java -jar "$bt/lib/apksigner.jar" sign --key "$keys/key.pkcs8" --cert "$keys/cert.pem" --out dist/Fuff-ID.apk "$build/aligned.apk"
java -jar "$bt/lib/apksigner.jar" verify --verbose --print-certs dist/Fuff-ID.apk
python3 - <<'PY'
import hashlib
import json
from pathlib import Path
from xml.etree import ElementTree

manifest = ElementTree.parse("AndroidManifest.xml").getroot()
android = "{http://schemas.android.com/apk/res/android}"
apk = Path("dist/Fuff-ID.apk")
metadata = {
    "versionCode": int(manifest.attrib[android + "versionCode"]),
    "versionName": manifest.attrib[android + "versionName"],
    "size": apk.stat().st_size,
    "sha256": hashlib.sha256(apk.read_bytes()).hexdigest(),
}
temporary = Path("dist/update.json.tmp")
temporary.write_text(json.dumps(metadata, indent=2) + "\n", encoding="utf-8")
temporary.replace("dist/update.json")
PY
