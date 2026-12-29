#!/bin/bash
# Part of BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
# Builds BlueOS for the Galaxy S20 Exynos (x1s) on Ubuntu or Ubuntu in WSL2, from nothing to the zip. See README.md.
#
#   ports/x1s/build.sh          everything: check the computer, download the sources, build
#   ports/x1s/build.sh check    only check the computer
#   ports/x1s/build.sh sync     only download/update the sources and put the BlueOS changes in place
#   ports/x1s/build.sh build    only build (after sync)
#
# Stopped halfway? Run it again: what is downloaded and compiled is kept.
# Settings: TOP=<sources folder> (~/android/blueos), JOBS=<parallel jobs>, SYNC_JOBS=<downloads at a time> (4),
#           GAPPS=0 (no Google Play),
#           FORCE=1 (go on although the computer looks too small),
#           WSL_DISK=/mnt/d (the Windows drive WSL's disk is on, if it isn't C:)
#           MONITOR=1 (for a phone with a broken screen, used on a monitor or from this computer; README.md),
#           ADB_KEY=<this computer's adbkey.pub> (with MONITOR=1, if the script doesn't find it)
set -eo pipefail

HERE=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$HERE/../.." && pwd)
TOP=${TOP:-$HOME/android/blueos}
STEP=${1:-all}
export PATH="$HOME/bin:$PATH"

say() { printf '\n== %s\n' "$*"; }
die() { printf '\nSTOPPED: %s\n' "$*" >&2; exit 1; }
too_small() { [ "$FORCE" = 1 ] && echo "WARNING: $*" || die "$* (FORCE=1 to go on anyway)"; }

case "$STEP" in all|check|sync|build) ;; *) sed -n '3,18p' "$0"; exit 1 ;; esac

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
    [ -n "$(git config --global user.name)" ] && [ -n "$(git config --global user.email)" ] ||
        die 'git needs a name (any): git config --global user.name "me"; git config --global user.email "me@example.com"'

    local free
    free=$(df --output=avail -BG "$TOP" | tail -1 | tr -dc 0-9)
    echo "RAM $ram GB + swap $swap GB, free disk $free GB, $(nproc) CPU threads"
    if [ ! -d "$TOP/.repo" ]; then
        [ "$free" -ge 350 ] || too_small "$free GB free in $TOP: about 350 GB is needed, 400 GB recommended"
    elif [ "$free" -lt 30 ]; then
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
                [ "$winfree" -ge 350 ] || too_small "Windows has only $winfree GB free on $win, where WSL keeps its disk: about 350 GB is needed, 400 GB recommended"
            elif [ "$winfree" -lt 30 ]; then
                too_small "Windows has only $winfree GB free on $win, where WSL keeps its disk"
            fi
        fi
    fi
    [ $((ram + swap)) -ge 60 ] ||
        too_small "RAM + swap is $((ram + swap)) GB: at least 64 GB together is needed, or the build runs out of memory. Add swap (README.md, «Build»)"
    [ "$ram" -ge 24 ] || echo "WARNING: with $ram GB of RAM the build will be very slow (WSL: raise memory= in .wslconfig)"
}

sync() {
    local url branch
    url=$(git -C "$REPO" config --get remote.origin.url) && branch=$(git -C "$REPO" symbolic-ref -q --short HEAD) ||
        die "run this from your own git clone of the BlueOS repository, not from vendor/blueos"
    url=${url%.git}; url=${url%/}
    case "$url" in https://*) ;; *) die "clone the BlueOS repository by its https:// address (now: $url)" ;; esac

    if ! command -v repo >/dev/null; then
        say "Installing Google's repo tool to ~/bin"
        mkdir -p ~/bin
        curl -fsSL --retry 5 https://storage.googleapis.com/git-repo-downloads/repo -o ~/bin/repo.new
        chmod +x ~/bin/repo.new && mv ~/bin/repo.new ~/bin/repo
    fi
    git lfs install --skip-repo >/dev/null

    say "LineageOS 24.0 in $TOP, BlueOS from $url ($branch)"
    cd "$TOP"
    # Without the history (--depth=1) the download is much smaller, and a dropped connection costs less. Also switches
    # over a folder that was started with the full history.
    [ "$(git config -f .repo/manifests.git/config repo.depth 2>/dev/null)" = 1 ] ||
        repo init -u https://github.com/LineageOS/android.git -b lineage-24.0 --git-lfs --no-clone-bundle --depth=1 </dev/null

    local m=.repo/local_manifests
    mkdir -p $m
    cp "$HERE/x1s.xml" "$REPO/manifests/blueos-pinned.xml" $m/
    cat > $m/blueos.xml <<XML
<?xml version="1.0" encoding="UTF-8"?>
<manifest>
  <remote name="blueos" fetch="${url%/*}" />
  <project path="vendor/blueos" name="${url##*/}" remote="blueos" revision="refs/heads/$branch" />
</manifest>
XML
    if [ "$GAPPS" = 0 ]; then
        rm -f $m/gapps.xml  # repo sync removes vendor/gapps itself
    else
        cat > $m/gapps.xml <<XML
<?xml version="1.0" encoding="UTF-8"?>
<manifest>
  <project path="vendor/gapps" name="MindTheGapps/vendor_gapps" remote="github" revision="cinnamonbun" clone-depth="1" />
</manifest>
XML
    fi

    say "Downloading the sources (hours the first time)"
    echo "Errors like «RPC failed» or «early EOF» are dropped connections: they are tried again by themselves."
    # `repo` downloads the many small projects well, but a big one starts from zero when the connection drops, and from
    # the second try on with its whole history: fetch-big.py gets those in small pieces
    local try jobs=${SYNC_JOBS:-4}
    for try in 1 2 3 4 5 6; do
        if [ -d .repo/projects ]; then
            "$HERE/fetch-big.py" "$TOP" || echo "Some big projects are not finished yet"
        fi
        repo sync -c -j"$jobs" --force-sync --retry-fetches=1 && break
        [ $try != 6 ] || die "the download failed 6 times. What is complete is kept: check the internet connection (VPN off, cable instead of Wi-Fi) and run this again"
        [ "$jobs" -le 1 ] || jobs=$((jobs / 2))
        echo "Round $try had errors. Going on in $((try * 15)) s"; sleep $((try * 15))
    done

    mkdir -p vendor/extra
    grep -qsF vendor/blueos/config/blueos.mk vendor/extra/product.mk ||
        echo '$(call inherit-product, vendor/blueos/config/blueos.mk)' >> vendor/extra/product.mk
    say "Galaxy S20 changes"
    env -u ANDROID_BUILD_TOP vendor/blueos/ports/x1s/apply-x1s-fixes.sh
}

# A newer copy of this script can come with newer BlueOS changes or pin more projects: get only those, without updating
# the rest of LineageOS
update_pins() {
    local path rev old=()
    [ "$(git -C vendor/blueos rev-parse HEAD)" = "$(git -C "$REPO" rev-parse HEAD)" ] || old+=(vendor/blueos)
    cp "$REPO/manifests/blueos-pinned.xml" .repo/local_manifests/
    while read -r path rev; do
        git -C "$path" merge-base --is-ancestor "$rev" HEAD 2>/dev/null || old+=("$path")
    done < <(sed -n 's/.*<extend-project .* path="\([^"]*\)" revision="\([^"]*\)".*/\1 \2/p' "$REPO/manifests/blueos-pinned.xml")
    [ ${#old[@]} != 0 ] || return 0
    say "Getting the right revision of: ${old[*]}"
    repo sync -c --force-sync --no-manifest-update --retry-fetches=3 "${old[@]}" ||
        die "that download failed: check the internet connection and run this again"
}

# MONITOR=1: this computer may use adb from the first start on, without the question on the phone's screen; a monitor
# shows the phone's screen as soon as it is plugged in; three navigation buttons are preselected
monitor() {
    local mk=vendor/extra/blueos-monitor.mk pub=vendor/extra/blueos-adbkey.pub key=$ADB_KEY home
    if [ "$MONITOR" != 1 ]; then
        rm -f $mk $pub
        return 0
    fi
    if [ -z "$key" ] && grep -qi microsoft /proc/version; then
        # The phone is plugged into Windows, so it is the Windows adb that needs the access
        home=$(cd "${WSL_DISK:-/mnt/c}" && cmd.exe /c 'echo %USERPROFILE%' 2>/dev/null | tr -d '\r') || true
        [ -z "$home" ] || key=$(wslpath "$home")/.android/adbkey.pub
    fi
    key=${key:-$HOME/.android/adbkey.pub}
    [ -f "$key" ] || die "MONITOR=1 needs the public adb key of the computer that will control the phone, and $key isn't there. Run «adb devices» once on that computer, or tell where the key is: ADB_KEY=<path of adbkey.pub>"
    # The public key only: one line that starts with QAAAA. The private one (adbkey) must never get into a build
    [ "$(grep -c . "$key")" = 1 ] && grep -q '^QAAAA[A-Za-z0-9+/=]\{500,\}' "$key" ||
        die "$key is not a public adb key (adbkey.pub)"
    mkdir -p vendor/extra
    cut -d' ' -f1 "$key" | tr -d '\r' | sed 's/$/ monitor/' > $pub
    cat > $mk <<'MK'
# Written by vendor/blueos/ports/x1s/build.sh (MONITOR=1); removed again by a build without it
PRODUCT_ADB_KEYS := vendor/extra/blueos-adbkey.pub
PRODUCT_PRODUCT_PROPERTIES += \
    ro.blueos.monitor=true \
    persist.sys.usb.config=adb \
    persist.sys.display.enable_on_connect.external=true
MK
    grep -qsF blueos-monitor.mk vendor/extra/product.mk ||
        echo '$(call inherit-product-if-exists, vendor/extra/blueos-monitor.mk)' >> vendor/extra/product.mk
    say "Monitor build: the computer with the key $key can control the phone. Don't give this build to anyone"
}

build() {
    [ -f "$TOP/vendor/blueos/vendorsetup.sh" ] || die "no sources in $TOP yet: run «build.sh sync» first"
    cd "$TOP"
    grep -q 'TARGET_SCREEN_DENSITY := 560' device/samsung/x1s/BoardConfig.mk ||
        env -u ANDROID_BUILD_TOP vendor/blueos/ports/x1s/apply-x1s-fixes.sh
    update_pins
    monitor

    local jobs=$JOBS
    if [ -z "$jobs" ]; then
        # About 3 GB of real RAM a job: counting swap too would make the build crawl
        jobs=$((ram / 3))
        [ $jobs -ge 4 ] || jobs=4
        [ $jobs -le "$(nproc)" ] || jobs=$(nproc)
    fi

    # WSL adds the Windows PATH, with spaces and Windows programs in it: keep it away from the build
    PATH=$(printf %s "$PATH" | tr : '\n' | grep -v '^/mnt/' | paste -sd:)

    say "BlueOS patches"
    mkdir -p out
    local log=$TOP/out/blueos-patches.log
    # Android's own shell code doesn't run under «set -e»
    set +e +o pipefail
    source build/envsetup.sh > "$log" 2>&1
    grep 'BlueOS:' "$log"
    if grep -q 'BlueOS: FAILED' "$log"; then die "a patch didn't apply. Run «build.sh sync» again; if it repeats, see docs/PORTING.md"; fi
    [ -n "$BLUEOS_VERSION" ] || { tail -20 "$log"; die "build/envsetup.sh didn't load vendor/blueos"; }

    say "Building with $jobs jobs (the first time takes hours)"
    local start; start=$(date +%s)
    breakfast x1s || die "breakfast x1s failed: the error is above"
    # -k0: after an error go on with everything that doesn't depend on it, so that one run shows all the errors
    if ! m bacon -j"$jobs" -k0; then
        say "The errors, shortened (all of it: $TOP/out/error.log)"
        # error.log can have colour codes in it
        sed 's/\x1b\[[0-9;]*[mK]//g' out/error.log | grep -aE '^(FAILED|error):|: (fatal )?error:|Killed|Out of memory|OutOfMemory|No space left' | cut -c1-300 | head -40
        die "the build failed: send the lines above, from «The errors». «Killed» or no error = out of memory: run again with JOBS=4"
    fi
    set -eo pipefail

    local out=$TOP/out/target/product/x1s zip
    zip=$(find "$out" -maxdepth 1 -name 'BlueOS-*-x1s-*.zip' -newermt "@$start" | sort | tail -1)
    [ -n "$zip" ] || zip=$(ls -t "$out"/BlueOS-*-x1s-*.zip 2>/dev/null | head -1) || true
    [ -n "$zip" ] && [ -f "$out/recovery.img" ] || die "the build finished, but there is no zip or recovery.img in $out"
    if [ "$MONITOR" = 1 ]; then
        cmp -s "$out/product/etc/security/adb_keys" vendor/extra/blueos-adbkey.pub &&
            grep -qx 'persist.sys.usb.config=adb' "$out/product/etc/build.prop" ||
            die "the build finished, but the adb key is not in it: don't install it on a phone with a broken screen"
        echo "The adb key of your computer is in the build."
    fi
    say "Done. For the phone (README.md, «Install»):"
    ls -lh "$zip" "$out/recovery.img"
}

case "$STEP" in
    all) check; sync; build ;;
    check) check ;;
    sync) check; sync ;;
    build) check; build ;;
esac
