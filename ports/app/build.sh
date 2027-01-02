#!/bin/bash
# Builds the BlueOS app (Blue-chan and the user's own lobbies as a live wallpaper, for any phone from Android 10 on).
# Needs Java 17 or newer, python3, curl, zip — no Android Studio, no SDK: the few tools come from Google's Android
# repositories. Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
#
#   ports/app/build.sh [output folder]
#
# The key that signs the app is made once in ~/.config/blueos-app (or $BLUEOS_APP_KEY). Keep it and never publish it:
# a phone takes an update only if it is signed with the same key.
set -euo pipefail
APP=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
TOP=$(cd "$APP/../.." && pwd)
TOOLS=${BLUEOS_APP_TOOLS:-~/.cache/blueos-app}
KEY=${BLUEOS_APP_KEY:-~/.config/blueos-app/app.jks}
OUT=$(mkdir -p "${1:-$TOP/out-app}" && cd "${1:-$TOP/out-app}" && pwd)
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

fetch() { # file, sha256, repository, commit, path
    if [ ! -f "$TOOLS/$1" ] || ! echo "$2  $TOOLS/$1" | sha256sum -c --quiet 2>/dev/null; then
        echo "Getting $1"
        mkdir -p "$TOOLS"
        curl -fsSL --retry 4 "https://android.googlesource.com/platform/prebuilts/$3/+/$4/$5?format=TEXT" | base64 -d > "$TOOLS/$1.part"
        echo "$2  $TOOLS/$1.part" | sha256sum -c --quiet
        mv "$TOOLS/$1.part" "$TOOLS/$1"
    fi
}
SDK=3af7c93524be6f51e092b87b17f009f13ee98b43
R8=fc5b15d29cba468ac8f626b299727fb7dbec9512
fetch aapt2 0f4474300b737e9bf68fcb3cbb3338c958e51899e3be93c6f429b3aae0ca48df sdk "$SDK" tools/linux/bin/aapt2
fetch zipalign db322ca007a4ceac0e34688ad896a6ba95166334324c3d8c9db30c4e73d6cf1b sdk "$SDK" tools/linux/bin/zipalign
fetch libc++.so a7292b027ec262cefed580771f063f12d06bf9f40ccd50b3d1f57ffedc1d962e sdk "$SDK" tools/linux/lib64/libc++.so
fetch apksigner.jar 9469c60e5e40fc5c44a2f2338509cb6600cdf065e9b50f9fa3ca6c5be5bae6a9 sdk "$SDK" tools/linux/lib/apksigner.jar
fetch android.jar ee568219aa3754977207a8fd849fdbf3a299658dd26dd0907d39ca830587f8aa sdk "$SDK" 35/public/android.jar
fetch r8.jar 43d80449b448c7ec428fdadd10b967c0452545de9f7f9965361816dcf5022d30 r8 "$R8" r8.jar
chmod +x "$TOOLS/aapt2" "$TOOLS/zipalign"
export LD_LIBRARY_PATH="$TOOLS"

# her own files and the names of the lobbies, from the one place each of them lives
mkdir -p "$WORK"/{assets/voice,aar,gen,classes,dex}
cp "$TOP"/libs/arona/assets/bluechan/bluechan.{atlas,png,skel} "$TOP/NOTICE" "$TOP/LICENSE" "$WORK/assets/"
cp "$TOP"/media/bluechan/voice/ja/tap_*.ogg "$WORK/assets/voice/"
python3 -I - "$TOP/libs/arona/src/org/blueos/arona/BlueOSLobbyNames.kt" "$WORK/assets/lobby-names.tsv" <<'P'
import re, sys
rows = re.findall(r'^\s*"([^"]+)" to \("([^"]+)" to \d+\)', open(sys.argv[1], encoding="utf-8").read(), re.M)
assert len(rows) > 100, "the list of names looks different now"
open(sys.argv[2], "w", encoding="utf-8").write("".join(f"{k}\t{n}\n" for k, n in rows))
P

"$TOOLS/aapt2" compile --dir "$APP/res" -o "$WORK/res.zip"
"$TOOLS/aapt2" compile "$TOP/ports/zeroflte/lite/app/res/drawable-nodpi/preview.webp" -o "$WORK"
"$TOOLS/aapt2" link -I "$TOOLS/android.jar" --manifest "$APP/AndroidManifest.xml" -A "$WORK/assets" --java "$WORK/gen" \
    -o "$WORK/app.zip" "$WORK/res.zip" "$WORK"/*.flat
unzip -q "$TOP"/prebuilts/spine/spine-android-*.aar classes.jar -d "$WORK/aar"
LIBS=("$WORK/aar/classes.jar" "$TOP"/prebuilts/spine/*.jar)
mapfile -t SOURCES < <(find "$APP/src" "$WORK/gen" -name '*.java')
javac -nowarn -Xlint:-options --release 17 -encoding UTF-8 -cp "$TOOLS/android.jar:$(IFS=:; echo "${LIBS[*]}")" \
    -d "$WORK/classes" "${SOURCES[@]}"
mapfile -t CLASSES < <(find "$WORK/classes" -name '*.class')
java -cp "$TOOLS/r8.jar" com.android.tools.r8.D8 --release --min-api 29 --lib "$TOOLS/android.jar" --output "$WORK/dex" \
    "${CLASSES[@]}" "${LIBS[@]}"
(cd "$WORK/dex" && zip -q "$WORK/app.zip" classes*.dex)

if [ ! -f "$KEY" ]; then
    echo "Making a new key: $KEY"
    mkdir -p "$(dirname "$KEY")"
    (umask 077; keytool -genkeypair -keystore "$KEY" -storepass blueos-app -alias app -keyalg RSA -keysize 3072 \
        -validity 20000 -dname "CN=BlueOS app" 2>/dev/null)
fi
VERSION=$(sed -n 's/.*versionName="\([^"]*\)".*/\1/p' "$APP/AndroidManifest.xml")
"$TOOLS/zipalign" -f 4 "$WORK/app.zip" "$WORK/aligned.apk"
java -jar "$TOOLS/apksigner.jar" sign --ks "$KEY" --ks-pass pass:blueos-app --out "$OUT/BlueOS-app-$VERSION.apk" "$WORK/aligned.apk"
rm -f "$OUT/BlueOS-app-$VERSION.apk.idsig"
java -jar "$TOOLS/apksigner.jar" verify "$OUT/BlueOS-app-$VERSION.apk"
echo "Done: $OUT/BlueOS-app-$VERSION.apk"
