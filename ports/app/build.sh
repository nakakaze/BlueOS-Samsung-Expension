#!/bin/bash
# Builds BlueOS Look (blueos-look.apk) without Android Studio: needs bash, curl, unzip, python3 and a JDK 17+.
# The tools are fetched once into $BLUEOS_LOOK_WORK (default: ./out) from AOSP and JetBrains and checked by SHA-256.
# Part of BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
set -euo pipefail
APP=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
ROOT=$(cd "$APP/../.." && pwd)
W=${BLUEOS_LOOK_WORK:-$APP/out}
T=$W/tools; O=$W/obj
mkdir -p "$T"

fetch() { # <file> <sha256> <url> [b64]
    [ -f "$T/$1" ] && return
    echo "fetching $1"
    if [ "${4:-}" = b64 ]; then curl -sSfL --retry 3 "$3?format=TEXT" | base64 -d > "$T/$1.part"
    else curl -sSfL --retry 3 "$3" -o "$T/$1.part"; fi
    echo "$2  $T/$1.part" | sha256sum -c --quiet || { rm -f "$T/$1.part"; echo "wrong checksum: $1"; exit 1; }
    mv "$T/$1.part" "$T/$1"
}
SDK=https://android.googlesource.com/platform/prebuilts/sdk/+/3b7daadc4e54d51439e5ae9b4dbd96cda8b6104e
fetch android.jar 738e68485655e955b2703adfdd838f27b62a2f5fc4f95b2ad1be82ca3d7a9f46 $SDK/36/public/android.jar b64
fetch aapt2 0f4474300b737e9bf68fcb3cbb3338c958e51899e3be93c6f429b3aae0ca48df $SDK/tools/linux/bin/aapt2 b64
fetch r8.jar 2eef8356558809c8d15551823e24794514345e6e4d95b172c5957beebf29e6dd https://android.googlesource.com/platform/prebuilts/r8/+/318c3c8b381636efd5d7b00d085b07eeb5515949/r8.jar b64
fetch apksigner.jar 9469c60e5e40fc5c44a2f2338509cb6600cdf065e9b50f9fa3ca6c5be5bae6a9 $SDK/tools/linux/lib/apksigner.jar b64
fetch core.aar 36f7b8c9a783468647e447838469115ce427cabbe62f393bb6c128e7f6e36dc2 $SDK/current/androidx/m2repository/androidx/core/core/1.16.0-beta01/core-1.16.0-beta01.aar b64
fetch annotation.jar e92f33fc2832a3debf9e56afa9bdb86715d2d1ae88f61887a548515827d24cc5 $SDK/current/androidx/m2repository/androidx/annotation/annotation-jvm/1.9.0-rc01/annotation-jvm-1.9.0-rc01.jar b64
fetch collection.jar 70b35924e4babcdffa37d0e575ee039c56a2d97123342624c48b603233704341 $SDK/current/androidx/m2repository/androidx/collection/collection-jvm/1.5.0-beta03/collection-jvm-1.5.0-beta03.jar b64
fetch kotlinc.zip a623871f1cd9c938946948b70ef9170879f0758043885bbd30c32f024e511714 https://github.com/JetBrains/kotlin/releases/download/v2.2.21/kotlin-compiler-2.2.21.zip
[ -d "$T/kotlinc" ] || unzip -q "$T/kotlinc.zip" -d "$T"
chmod +x "$T/aapt2"

rm -rf "$O"; mkdir -p "$O"/{lib,res,gen,classes,dex,assets/blueos/spine,assets/blueos/bluechan}
unzip -qo "$ROOT/prebuilts/spine/spine-android-4.2.12.aar" classes.jar -d "$O"; mv "$O/classes.jar" "$O/spine-android.jar"
unzip -qo "$T/core.aar" classes.jar -d "$O"; mv "$O/classes.jar" "$O/core.jar"

# The BlueOS library as it is in the repository; only the two places an app can't reach are swapped:
# Settings.Secure -> the app's own preferences, /data/misc/blueos -> the app's own folder
cp "$ROOT"/libs/arona/src/org/blueos/arona/*.kt "$O/lib/"
sed -i 's/android\.provider\.Settings/org.blueos.look.Settings/g' "$O"/lib/*.kt
sed -i 's#const val ADDED = "/data/misc/blueos"#val ADDED: String get() = org.blueos.look.Look.mediaDir#' "$O/lib/BlueOSMedia.kt"
grep -q 'look.Look.mediaDir' "$O/lib/BlueOSMedia.kt" || { echo "BlueOSMedia.kt changed: fix the sed above"; exit 1; }

# Blue-chan, BlueOS' own mascot (model and voices are in this repository), and the notices
cp -r "$ROOT/libs/arona/assets/bluechan" "$O/assets/blueos/spine/"
cp -r "$ROOT/media/bluechan/voice" "$O/assets/blueos/bluechan/"
cp "$ROOT/NOTICE" "$ROOT/LICENSE" "$O/assets/"; cp "$ROOT/docs/NOTICE.md" "$O/assets/NOTICE-third-party.md"

echo "resources"
"$T/aapt2" compile --dir "$ROOT/libs/arona/res" -o "$O/res/arona.zip"
"$T/aapt2" compile --dir "$APP/res" -o "$O/res/app.zip"
"$T/aapt2" link -o "$O/base.apk" -I "$T/android.jar" --manifest "$APP/AndroidManifest.xml" --java "$O/gen" \
    --extra-packages org.blueos.arona --auto-add-overlay -A "$O/assets" "$O/res/arona.zip" "$O/res/app.zip"

echo "code"
LIBS=$O/spine-android.jar:$ROOT/prebuilts/spine/spine-libgdx-4.2.12.jar:$ROOT/prebuilts/spine/gdx-1.14.0.jar:$O/core.jar:$T/annotation.jar:$T/collection.jar
mkdir -p "$O/r"
javac -nowarn --release 17 -d "$O/r" $(find "$O/gen" -name '*.java') 2>&1 | grep -v JAVA_TOOL_OPTIONS || true
"$T/kotlinc/bin/kotlinc" -nowarn -jvm-target 17 -no-jdk -Xjvm-default=all -cp "$T/android.jar:$O/r:$LIBS" -d "$O/classes" \
    "$O"/lib/*.kt "$APP"/src/org/blueos/look/*.kt
(cd "$O/classes" && python3 -c "import shutil; shutil.make_archive('$O/app', 'zip', '.')") && mv "$O/app.zip" "$O/app.jar"
(cd "$O/r" && python3 -c "import shutil; shutil.make_archive('$O/r', 'zip', '.')") && mv "$O/r.zip" "$O/r.jar"
java -Xmx2g -cp "$T/r8.jar" com.android.tools.r8.R8 --release --min-api 34 --lib "$T/android.jar" \
    --pg-conf "$APP/keep.pro" --output "$O/dex" "$O/app.jar" "$O/r.jar" ${LIBS//:/ } "$T/kotlinc/lib/kotlin-stdlib.jar" 2>&1 |
    grep -vE '^(Warning|Info|Missing class)|JAVA_TOOL_OPTIONS' || true
[ -s "$O/dex/classes.dex" ] || { echo "no classes.dex"; exit 1; }

echo "package"
python3 "$APP/pack.py" "$O/base.apk" "$O/dex" "$O/aligned.apk"
KEY=${BLUEOS_LOOK_KEY:-$W/look.jks}
[ -f "$KEY" ] || keytool -genkeypair -keystore "$KEY" -storepass android -alias look -keyalg RSA -keysize 3072 \
    -validity 10000 -dname "CN=BlueOS Look" 2>/dev/null
java -jar "$T/apksigner.jar" sign --ks "$KEY" --ks-pass pass:android --out "$W/blueos-look.apk" "$O/aligned.apk"
java -jar "$T/apksigner.jar" verify --min-sdk-version 34 "$W/blueos-look.apk"
echo "done: $W/blueos-look.apk ($(du -h "$W/blueos-look.apk" | cut -f1)). Keep $KEY: updates need the same key."
