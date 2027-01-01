#!/bin/bash
# Part of BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
# Queues BlueOS Lite for the Galaxy S6 (zeroflte) on a rented server that ports/x1s/cloud.sh has set up: it starts as soon
# as the Galaxy S20 build there has ended, and doesn't touch it. As root. Installed as the command «blueos-s6»:
#
#   blueos-s6           queue the build; after an error or a fix, run the same again
#   blueos-s6 status    is it waiting or running, how far is it
#   blueos-s6 log       watch it (Ctrl+C only stops watching)
#   blueos-s6 stop      take it out of the queue or stop it; what is done is kept
#
# When the S20 build is finished and its result is safe in /root/blueos, its compiled files are deleted to make room.
# Settings: JOBS=<parallel jobs>
set -eo pipefail

UHOME=/home/blueos
CLONE=$UHOME/blueos-port
UNIT=blueos-s6-build
S20_UNIT=blueos-build
S20=/root/blueos
OUT=/root/blueos-s6
LOG=$OUT/build.log
STATE=$OUT/state
DEBS=http://archive.ubuntu.com/ubuntu/pool/universe/n/ncurses
TINFO=ced0914b02b9ea9b1a221c1d273eb454dbb2630a9a2976043044a99be5495a28
NCURSES=8f6b2c20b89e6e55bb3592cba2eab77fcb654a8f1485ed595bebc697863de9fc

say() { printf '\n== %s\n' "$*"; }
die() { printf '\nSTOPPED: %s\n' "$*" >&2; exit 1; }
as_user() { runuser -l blueos -c "$1"; }
running() { systemctl is-active --quiet $UNIT; }
plain() { tr '\r' '\n' | sed 's/\x1b\[[0-9;]*[a-zA-Z]//g'; }
ip() { hostname -I 2>/dev/null | cut -d' ' -f1; }

status() {
    local s; s=$(cat $STATE 2>/dev/null) || true
    if running; then
        echo "Galaxy S6: RUNNING: ${s:-starting}"
        tail -c 20000 $LOG 2>/dev/null | plain | grep -v '^ *$' | tail -3 | cut -c1-200 || true
    elif [ "$s" = "done" ]; then
        say "Galaxy S6: finished. Copy it to your own computer, in PowerShell there:"
        echo "scp root@$(ip):$OUT/lineage-*.zip root@$(ip):$OUT/sha256.txt ."
        cat $OUT/sha256.txt
        echo "Got the files of both phones? Then DELETE the server at the provider: until then it costs money."
    elif [ -n "$s" ]; then
        echo "Galaxy S6: STOPPED while: $s. The last lines:"
        tail -c 40000 $LOG 2>/dev/null | plain | grep -v '^ *$' | tail -60 | cut -c1-300 || true
    else
        echo "Galaxy S6: not in the queue yet"
    fi
}

queue() {
    [ "$(id -u)" = 0 ] || die "run this as root"
    [ -x $CLONE/ports/zeroflte/build.sh ] || die "set the server up with ports/x1s/cloud.sh («blueos») first"
    ! running || die "it is in the queue already: «blueos-s6 status»"
    mkdir -p $OUT
    # Now and not in the night, so that an error shows while somebody is looking
    if ! /sbin/ldconfig -p | grep 'libncurses\.so\.5' >/dev/null; then
        say "Installing two old libraries Android 13 needs"
        local d; d=$(mktemp -d)
        chmod 755 "$d"
        curl -fsSL --retry 5 -o "$d/libtinfo5.deb" $DEBS/libtinfo5_6.3-2ubuntu0.4_amd64.deb
        curl -fsSL --retry 5 -o "$d/libncurses5.deb" $DEBS/libncurses5_6.3-2ubuntu0.4_amd64.deb
        printf '%s  %s\n' $TINFO "$d/libtinfo5.deb" $NCURSES "$d/libncurses5.deb" | sha256sum -c --quiet
        DEBIAN_FRONTEND=noninteractive apt-get -o DPkg::Lock::Timeout=600 install -y -q "$d/libtinfo5.deb" "$d/libncurses5.deb" >/dev/null
        rm -r "$d"
    fi
    echo "waiting for the Galaxy S20 build to end" > $STATE
    : > $LOG
    # A copy: downloading this file again must not change the one that runs
    install -m 755 "$0" $OUT/run.sh
    systemctl reset-failed $UNIT 2>/dev/null || true
    systemd-run -q --unit=$UNIT --setenv=JOBS="$JOBS" -p StandardOutput=append:$LOG -p StandardError=append:$LOG \
        bash $OUT/run.sh work
    say "The Galaxy S6 is in the queue: you can close this window"
    echo "How far it is:  blueos-s6 status"
}

# Runs in the background, started by queue()
work() {
    while systemctl is-active --quiet $S20_UNIT; do sleep 20; done
    if [ "$(cat $S20/state 2>/dev/null)" = "done" ] && (cd $S20 && sha256sum -c --quiet sha256.txt); then
        echo "making room" > $STATE
        rm -rf $UHOME/android/blueos/out
    else
        say "The Galaxy S20 build did not finish: its files are kept"
    fi
    as_user "git -C $CLONE pull -q --ff-only" || echo "WARNING: couldn't look for a newer version of the scripts"

    local b=$CLONE/ports/zeroflte/build.sh o=$UHOME/android/blueos-s6/out/target/product/zeroflte ram jobs=$JOBS zip
    if [ -z "$jobs" ]; then
        # build.sh stays at 6 jobs, meant for a computer with 32 GB
        ram=$(awk '/^MemTotal/ {printf "%d", $2/1048576 + 0.5}' /proc/meminfo)
        jobs=$((ram / 4))
        [ $jobs -le "$(nproc)" ] || jobs=$(nproc)
        [ $jobs -ge 2 ] || jobs=2
    fi
    if [ ! -f $OUT/synced ]; then
        echo "downloading the sources" > $STATE
        as_user "SYNC_JOBS=8 $b sync"
        touch $OUT/synced
    fi
    echo "building" > $STATE
    as_user "JOBS=$jobs $b build"
    zip=$(ls -t $o/lineage-20*-zeroflte.zip | head -1)
    rm -f $OUT/lineage-*.zip
    cp "$zip" $OUT/
    (cd $OUT && sha256sum lineage-*.zip > sha256.txt)
    echo "done" > $STATE
}

case "${1:-queue}" in
    queue) queue < /dev/null ;;
    status) status ;;
    log) tail -n 30 -F $LOG ;;
    stop) systemctl stop $UNIT; echo "Stopped. The server still costs money until it is deleted." ;;
    work) work ;;
    *) sed -n '3,13p' "$0"; exit 1 ;;
esac
