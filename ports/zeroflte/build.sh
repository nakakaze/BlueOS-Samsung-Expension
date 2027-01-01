#!/bin/bash
# Part of BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
# Builds BlueOS Lite (LineageOS 20, Android 13) for the Galaxy S6 SM-G920F/I/FD on Ubuntu or Ubuntu in WSL2. See README.md.
#
#   ports/zeroflte/build.sh          everything: check the computer, download the sources, build
#   ports/zeroflte/build.sh check    only check the computer
#   ports/zeroflte/build.sh sync     only download/update the sources
#   ports/zeroflte/build.sh build    only build (after sync)
#
# Stopped halfway? Run it again: what is downloaded and compiled is kept.
# Settings: TOP=<sources folder> (~/android/blueos-s6), JOBS=<parallel jobs> (up to 6), SYNC_JOBS=<downloads at a time> (4),
#           LITE=0 (plain LineageOS, without BlueOS),
#           FORCE=1 (go on although the computer looks too small),
#           WSL_DISK=/mnt/d (the Windows drive WSL's disk is on, if it isn't C:)
set -eo pipefail

HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$HERE/../.." && pwd)
TOP=${TOP:-$HOME/android/blueos-s6}
STEP=${1:-all}
LITE_VERSION=0.1
PROPS=device/samsung/universal7420-common/vendor.prop # in $TOP
export PATH="$HOME/bin:$PATH"

say() { printf '\n== %s\n' "$*"; }
die() { printf '\nSTOPPED: %s\n' "$*" >&2; exit 1; }
too_small() { [ "$FORCE" = 1 ] && echo "WARNING: $*" || die "$* (FORCE=1 to go on anyway)"; }

case "$STEP" in all|check|sync|build) ;; *) sed -n '3,16p' "$0"; exit 1 ;; esac

ram=$(awk '/^MemTotal/ {printf "%d", $2/1048576 + 0.5}' /proc/meminfo)
swap=$(awk '/^SwapTotal/ {printf "%d", $2/1048576 + 0.5}' /proc/meminfo)

check() {
    say "Checking the computer"
    [ "$(uname -s)-$(uname -m)" = Linux-x86_64 ] || die "Android builds only on 64-bit x86 Linux (or WSL2)"
    [ "$(id -u)" != 0 ] || die "run this as your normal user, not with sudo"
    case "$TOP" in *' '*) die "the sources folder can't have a space in its name: $TOP" ;; esac
    mkdir -p "$TOP"
    case "$(df --output=fstype "$TOP" | tail -1)" in
        9p|drvfs|fuseblk|ntfs*|vfat|exfat) die "$TOP is on a Windows disk. Keep the sources inside Linux/WSL, for example in ~/android" ;;
    esac

    local missing=() c
    for c in git git-lfs curl python3 rsync zip unzip bison flex gperf xsltproc xxd lz4 bc; do
        command -v "$c" >/dev/null || missing+=("$c")
    done
    [ ${#missing[@]} = 0 ] || die "missing programs: ${missing[*]}. Install the packages listed in ports/x1s/README.md, «Build»"
    # tools from 2017 in Android 13 (RenderScript) need these; Ubuntu 23.10 and later don't have them any more
    local libs; libs=$(/sbin/ldconfig -p)
    grep -q 'libncurses\.so\.5.*x86-64' <<< "$libs" && grep -q 'libtinfo\.so\.5.*x86-64' <<< "$libs" ||
        die "the old libraries libncurses5 and libtinfo5 are missing. Install them with the commands in ports/zeroflte/README.md, «Build»"
    [ -n "$(git config --global user.name)" ] && [ -n "$(git config --global user.email)" ] ||
        die 'git needs a name (any): git config --global user.name "me"; git config --global user.email "me@example.com"'

    local free
    free=$(df --output=avail -BG "$TOP" | tail -1 | tr -dc 0-9)
    echo "RAM $ram GB + swap $swap GB, free disk $free GB, $(nproc) CPU threads"
    if [ ! -d "$TOP/.repo" ]; then
        [ "$free" -ge 250 ] || too_small "$free GB free in $TOP: about 250 GB is needed"
    elif [ "$free" -lt 20 ]; then
        too_small "only $free GB free in $TOP"
    fi
    if grep -qi microsoft /proc/version; then
        # df inside WSL shows the size its disk may grow to, not what Windows has left
        local win=${WSL_DISK:-/mnt/c} winfree
        winfree=$(df --output=avail -BG "$win" 2>/dev/null | tail -1 | tr -dc 0-9) || true
        if [ -z "$winfree" ]; then
            echo "WARNING: can't see how much space Windows has left on $win: check it yourself"
        else
            echo "WSL: Windows has $winfree GB free on $win"
            if [ ! -d "$TOP/.repo" ]; then
                [ "$winfree" -ge 250 ] || too_small "Windows has only $winfree GB free on $win, where WSL keeps its disk: about 250 GB is needed. If you have just deleted at least that much inside Ubuntu, it is enough: WSL uses that space again"
            elif [ "$winfree" -lt 20 ]; then
                too_small "Windows has only $winfree GB free on $win, where WSL keeps its disk. If you have just deleted a lot inside Ubuntu, it is enough: WSL uses that space again"
            fi
        fi
    fi
    [ $((ram + swap)) -ge 32 ] ||
        too_small "RAM + swap is $((ram + swap)) GB: at least 32 GB together is needed, or the build runs out of memory"
}

patches() { # apply | revert | status
    ANDROID_ROOT=$TOP bash "$TOP/vendor/exynos7420-patches/apply.sh" "$1"
}

# vendor/blueos-lite = the few parts of this repository that Android 13 understands
lite() {
    local v=$TOP/vendor/blueos-lite extra=$TOP/vendor/extra/product.mk
    local line="\$(call inherit-product, vendor/blueos-lite/blueos-lite.mk)"
    mkdir -p "$TOP/vendor/extra"
    touch "$extra"
    if [ "$LITE" = 0 ]; then
        rm -rf "$v"
        grep -vxF "$line" "$extra" > "$extra.new" || true
        mv "$extra.new" "$extra"
        return
    fi
    local new=$TOP/out/blueos-lite.new
    rm -rf "$new"
    mkdir -p "$new/app/assets" "$new/spine" "$v"
    cp -R "$HERE/lite/app" "$HERE/lite/media" "$HERE/lite/overlay" "$HERE/lite/blueos-lite.mk" "$new/"
    cp "$HERE/lite/Android.bp.txt" "$new/Android.bp"
    cp "$REPO/NOTICE" "$new/"
    python3 "$HERE/lite/strip-method-parameters.py" "$new/spine" "$REPO"/prebuilts/spine/*.jar "$REPO"/prebuilts/spine/*.aar
    cp "$REPO"/libs/arona/assets/bluechan/bluechan.{skel,atlas,png} "$new/app/assets/"
    cp "$REPO/media/bootanimation/bootanimation.zip" "$REPO"/media/audio/ui/BlueOS_{Lock,Unlock}_Start.ogg "$new/media/"
    # -c: files that are the same keep their date, so they aren't built again
    rsync -rc --delete "$new/" "$v/"
    rm -rf "$new"
    grep -qxF "$line" "$extra" || echo "$line" >> "$extra"
}

sync() {
    if ! command -v repo >/dev/null; then
        say "Installing Google's repo tool to ~/bin"
        mkdir -p ~/bin
        curl -fsSL --retry 5 https://storage.googleapis.com/git-repo-downloads/repo -o ~/bin/repo.new
        chmod +x ~/bin/repo.new && mv ~/bin/repo.new ~/bin/repo
    fi
    git lfs install --skip-repo >/dev/null

    say "LineageOS 20 in $TOP"
    cd "$TOP"
    [ "$(git config -f .repo/manifests.git/config repo.depth 2>/dev/null)" = 1 ] ||
        repo init -u https://github.com/LineageOS/android.git -b lineage-20.0 --git-lfs --no-clone-bundle --depth=1 </dev/null
    mkdir -p .repo/local_manifests
    cp "$HERE/zeroflte.xml" .repo/local_manifests/

    # repo doesn't update a project with changes in it
    if [ -d system/security ] && [ -f vendor/exynos7420-patches/apply.sh ]; then patches revert || true; fi
    [ ! -f $PROPS ] || git -C "$(dirname $PROPS)" checkout -q -- "$(basename $PROPS)"

    say "Downloading the sources (hours the first time)"
    echo "Errors like «RPC failed» or «early EOF» are dropped connections: they are tried again by themselves."
    local try jobs=${SYNC_JOBS:-4}
    for try in 1 2 3 4 5 6; do
        if [ -d .repo/projects ]; then
            "$REPO/ports/x1s/fetch-big.py" "$TOP" || echo "Some big projects are not finished yet"
        fi
        repo sync -c -j"$jobs" --force-sync --retry-fetches=1 && break
        [ $try != 6 ] || die "the download failed 6 times. What is complete is kept: check the internet connection (VPN off, cable instead of Wi-Fi) and run this again"
        [ "$jobs" -le 1 ] || jobs=$((jobs / 2))
        echo "Round $try had errors. Going on in $((try * 15)) s"; sleep $((try * 15))
    done
}

build() {
    [ -f "$TOP/vendor/exynos7420-patches/apply.sh" ] || die "no complete sources in $TOP yet: run «build.sh sync» first"
    cd "$TOP"
    mkdir -p out

    say "Patches for the Galaxy S6"
    patches apply || die "a patch didn't apply. Run «build.sh sync» again"
    # The device sources lower the CPU's voltages to what their author's own phone can take, once the phone has started.
    # Every chip is different: too low for this one means crashes and restarts
    sed -i 's/^persist\.vendor\.undervolt=1$/persist.vendor.undervolt=0/' $PROPS
    grep -qx 'persist.vendor.undervolt=0' $PROPS || die "couldn't switch the undervolting off in $PROPS"
    lite

    local jobs=$JOBS
    if [ -z "$jobs" ]; then
        # The Exynos7420 project's own advice for 32 GB of RAM is 6
        jobs=$((ram / 4))
        [ $jobs -ge 2 ] || jobs=2
        [ $jobs -le 6 ] || jobs=6
        [ $jobs -le "$(nproc)" ] || jobs=$(nproc)
    fi

    # WSL adds the Windows PATH, with spaces and Windows programs in it: keep it away from the build
    PATH=$(printf %s "$PATH" | tr : '\n' | grep -v '^/mnt/' | paste -sd:)
    [ "$LITE" = 0 ] || export TARGET_UNOFFICIAL_BUILD_ID=BlueOS-Lite-$LITE_VERSION

    say "Building with $jobs jobs (the first time takes hours)"
    local start; start=$(date +%s)
    # Android's own shell code doesn't run under «set -e»
    set +e +o pipefail
    source build/envsetup.sh > out/envsetup.log 2>&1
    breakfast zeroflte userdebug || die "breakfast zeroflte failed: the error is above"
    # -k0: after an error go on with everything that doesn't depend on it, so that one run shows all the errors
    if ! m bacon -j"$jobs" -k0; then
        say "The errors, shortened (all of it: $TOP/out/error.log)"
        # error.log has colour codes in it
        sed 's/\x1b\[[0-9;]*[mK]//g' out/error.log | grep -aE '^(FAILED|error):|: (fatal )?error:|Killed|Out of memory|OutOfMemory|No space left' | cut -c1-300 | head -40
        die "the build failed: send the lines above, from «The errors». «Killed» or no error = out of memory: run again with JOBS=2"
    fi
    set -eo pipefail

    local dir=$TOP/out/target/product/zeroflte zip
    zip=$(find "$dir" -maxdepth 1 -name 'lineage-20*-zeroflte.zip' -newermt "@$start" | sort | tail -1)
    [ -n "$zip" ] || zip=$(ls -t "$dir"/lineage-20*-zeroflte.zip 2>/dev/null | head -1) || true
    [ -n "$zip" ] || die "the build finished, but there is no zip in $dir"
    say "Done. For the phone (README.md, «Install»):"
    ls -lh "$zip"
}

case "$STEP" in
    all) check; sync; build ;;
    check) check ;;
    sync) check; sync ;;
    build) check; build ;;
esac
