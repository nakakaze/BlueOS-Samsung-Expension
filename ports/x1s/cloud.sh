#!/bin/bash
# Part of BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
# Builds BlueOS for the Galaxy S20 Exynos (x1s) on a rented server: a fresh Ubuntu 22.04 or 24.04 with 500 GB or more of
# disk, as root. It can start by itself when the server is created. See README.md, «On a rented server».
# It is installed as the command «blueos»:
#
#   blueos           set the server up and start the build; after an error or a fix, run the same again
#   blueos status    is it running, how far is it, how long does the server exist
#   blueos log       watch the build (Ctrl+C only stops watching)
#   blueos stop      stop the build; what is done is kept
#
# The server costs money until it is DELETED at the provider, also when the build is finished or the server is off.
# Settings: MONITOR=0 (a normal build, without the adb key in /root/adbkey.pub),
#           REPO_URL, BRANCH (the BlueOS repository and branch), FORCE=1 (go on although the server looks too small),
#           JOBS=<parallel jobs> (fewer need less memory: JOBS=6 if the build runs out of it)
set -eo pipefail

REPO_URL=${REPO_URL:-https://github.com/nakakaze/BlueOS-Samsung-Expension}
BRANCH=${BRANCH:-claude/upbeat-carson-9eehv7}
MONITOR=${MONITOR:-1}
USR=blueos
UHOME=/home/$USR
CLONE=$UHOME/blueos-port
UNIT=blueos-build
OUT=/root/blueos
LOG=$OUT/build.log
STATE=$OUT/state

say() { printf '\n== %s\n' "$*"; }
die() { printf '\nSTOPPED: %s\n' "$*" >&2; exit 1; }
as_user() { runuser -l $USR -c "$1"; }
# Setting up holds the lock, the build is a service
running() { systemctl is-active --quiet $UNIT || { [ -e $OUT/lock ] && ! flock -n $OUT/lock true; }; }
# The log has colours and progress lines that overwrite each other
plain() { tr '\r' '\n' | sed 's/\x1b\[[0-9;]*[a-zA-Z]//g'; }
ip() { hostname -I 2>/dev/null | cut -d' ' -f1; }

results() {
    say "Finished. Copy the files to your own computer, in PowerShell there:"
    echo "scp root@$(ip):$OUT/BlueOS-*.zip root@$(ip):$OUT/recovery.img root@$(ip):$OUT/sha256.txt ."
    cat $OUT/sha256.txt
    echo "Then DELETE the server at the provider: until then it costs money."
}

status() {
    echo "The server has been on for $(uptime -p | sed 's/^up //'). It costs money until it is deleted."
    local s; s=$(cat $STATE 2>/dev/null) || true
    if running; then
        echo "RUNNING: ${s:-starting}"
        tail -c 20000 $LOG 2>/dev/null | plain | grep -v '^ *$' | tail -3 | cut -c1-200 || true
    elif [ "$s" = "done" ]; then
        results
    elif [ -n "$s" ]; then
        echo "STOPPED while: $s. The last lines:"
        tail -c 40000 $LOG | plain | grep -v '^ *$' | tail -60 | cut -c1-300 || true
    else
        echo "Nothing was started yet"
    fi
}

setup() {
    [ "$(uname -m)" = x86_64 ] || die "the server needs an Intel/AMD processor (x86), not ARM"
    command -v apt-get >/dev/null && command -v systemd-run >/dev/null || die "choose Ubuntu 24.04 as the server's system"
    local free ram swap
    free=$(df --output=avail -BG /home | tail -1 | tr -dc 0-9)
    if [ ! -d $UHOME/android/blueos/.repo ] && [ "$free" -lt 400 ] && [ "$FORCE" != 1 ]; then
        die "only $free GB of disk are free, 400 GB are needed. Delete this server and take a bigger one"
    fi
    if [ "$MONITOR" = 1 ]; then
        [ -f /root/adbkey.pub ] || die "/root/adbkey.pub is missing. Copy it from the computer that will control the phone, in PowerShell there:
scp \"\$env:USERPROFILE\\.android\\adbkey.pub\" root@$(ip):/root/
(MONITOR=0 makes a normal build without it)"
        grep -q '^QAAAA' /root/adbkey.pub || die "/root/adbkey.pub is not a public adb key. Never copy the file adbkey without .pub"
    fi

    say "Installing the programs for the build"
    export DEBIAN_FRONTEND=noninteractive
    # A new server may still be installing its own updates: wait for that
    apt-get -o DPkg::Lock::Timeout=600 update -q
    apt-get -o DPkg::Lock::Timeout=600 install -y -q bc bison build-essential ccache curl erofs-utils flex g++-multilib \
        gcc-multilib git git-lfs gnupg gperf imagemagick kmod protobuf-compiler python3-protobuf lib32readline-dev \
        lib32z1-dev libdw-dev libelf-dev libgnutls28-dev lz4 libsdl1.2-dev libssl-dev libxml2 libxml2-utils lzop \
        pngcrush python-is-python3 rsync schedtool squashfs-tools unzip xsltproc xxd zip zlib1g-dev >/dev/null

    # Ubuntu 24.04 forbids the build's own sandbox otherwise
    sysctl -q -w kernel.apparmor_restrict_unprivileged_userns=0 2>/dev/null || true

    ram=$(awk '/^MemTotal/ {printf "%d", $2/1048576 + 0.5}' /proc/meminfo)
    swap=$(awk '/^SwapTotal/ {printf "%d", $2/1048576 + 0.5}' /proc/meminfo)
    if [ $((ram + swap)) -lt 64 ] && [ ! -e /swapfile ]; then
        say "Adding $((66 - ram - swap)) GB of swap"
        fallocate -l $((66 - ram - swap))G /swapfile
        chmod 600 /swapfile; mkswap -q /swapfile; swapon /swapfile
    fi

    # Android isn't built as root
    id $USR >/dev/null 2>&1 || useradd -m -s /bin/bash $USR
    as_user 'git config --global user.name BlueOS; git config --global user.email blueos@localhost'
    say "BlueOS from $REPO_URL ($BRANCH)"
    if [ -d $CLONE/.git ]; then
        as_user "git -C $CLONE pull -q --ff-only"
    else
        as_user "git clone -q -b '$BRANCH' '$REPO_URL' $CLONE"
    fi
    if [ "$MONITOR" = 1 ]; then
        install -o $USR -m 644 /root/adbkey.pub $UHOME/adbkey.pub
    fi
}

start() {
    [ "$(id -u)" = 0 ] || die "run this as root"
    mkdir -p $OUT
    ! running || die "the build is running already: «blueos status»"
    exec 9> $OUT/lock
    flock -n 9 || die "it was started twice at the same time"
    echo "setting the server up" > $STATE
    : > $LOG
    # Into the log too: nobody is looking when the server starts this by itself
    exec > >(exec 9>&-; tee -a $LOG) 2>&1
    # without the lock in the programs it starts, or one that stays would hold it
    setup 9>&-
    ln -sfn $CLONE/ports/x1s/cloud.sh /usr/local/bin/blueos
    systemctl reset-failed $UNIT 2>/dev/null || true
    systemd-run -q --unit=$UNIT --setenv=MONITOR="$MONITOR" --setenv=FORCE="$FORCE" --setenv=JOBS="$JOBS" \
        -p StandardOutput=append:$LOG -p StandardError=append:$LOG bash $CLONE/ports/x1s/cloud.sh work
    say "The build is running on the server: you can close this window"
    echo "How far it is:  blueos status"
    echo "Watch it:       blueos log"
}

# Runs in the background, started by start()
work() {
    local env="SYNC_JOBS=8 JOBS=$JOBS FORCE=$FORCE MONITOR=$MONITOR ADB_KEY=$UHOME/adbkey.pub" b=$CLONE/ports/x1s/build.sh
    local o=$UHOME/android/blueos/out/target/product/x1s zip
    if [ ! -f $OUT/synced ]; then
        echo "downloading the sources" > $STATE
        as_user "$env $b sync"
        touch $OUT/synced
    fi
    echo "building" > $STATE
    as_user "$env $b build"
    echo "copying the result" > $STATE
    zip=$(ls -t $o/BlueOS-*-x1s-*.zip | head -1)
    rm -f $OUT/BlueOS-*.zip
    cp "$zip" $o/recovery.img $OUT/
    (cd $OUT && sha256sum BlueOS-*.zip recovery.img > sha256.txt)
    echo "done" > $STATE
}

case "${1:-start}" in
    start) start < /dev/null ;;
    status) status ;;
    log) tail -n 30 -F $LOG ;;
    stop) systemctl stop $UNIT; echo "Stopped. The server still costs money until it is deleted." ;;
    work) work ;;
    *) sed -n '3,16p' "$0"; exit 1 ;;
esac
