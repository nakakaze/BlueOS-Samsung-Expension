# Galaxy S20 Exynos (`x1s`): how to make a BlueOS build

**Status: not built and not tested on a phone yet.** What was checked, and what wasn't, is at the end.

LineageOS supports the Exynos Galaxy S20 officially on 24.0, and TheMuppets has its blobs on `lineage-24.0`, so nothing
has to be ported from older versions. BlueOS needs one change in the device tree: the screen density.

| Model | This port |
|---|---|
| SM-G981B, SM-G981B/DS (S20 5G, Exynos) | yes |
| SM-G980F, SM-G980F/DS (S20 4G, Exynos) | yes, with the same `x1s` build; see «The 4G model» below |
| SM-G981U / U1 / W / N, SM-G9810 and other Snapdragon models (`x1q`) | **no**: different hardware, and LineageOS' `x1q` tree stops at 17.1 |
| S20+ (`y2s`), S20 Ultra (`z3s`) | **no**: they have their own trees. S20 FE Snapdragon: [ports/r8q](../r8q/README.md) |

## The 4G model (SM-G980F)
LineageOS lists SM-G980F under `x1s`: there is no separate 4G build. The `dtbo` in it is made from the 5G phone's
files only (`universal9830-common/configs/kernel/x1s.cfg`), so they were compared with the 4G ones in the kernel source
(revision 21 and newer, `exynos990-x1s_eur_open_21.dts` and `exynos990-x1slte_eur_open_21.dts`):
- They include the same files: power, modem, NFC, sensors, fingerprint, battery. In the kernel, the model option only
  chooses which of these files are built.
- What differs, besides the names: the compass calibration, a temperature sensor table, two pins and a modem debug
  flag. So **the compass may be less accurate** on the 4G phone.
- The `x1s` files don't cover hardware revisions 0–4 and 6–15. Check yours on the stock system, before unlocking:
  ```
  adb shell getprop ro.boot.revision
  ```
  21 or more is the case compared above; 5 and 16–20 have a 5G file too, but it wasn't compared. If the number is 0–4 or
  6–15, or nothing is printed, install official LineageOS for `x1s` first and go on only if it boots.

The 4G phone has no 5G, but the build may still show 5G options in the network settings: leave them on LTE.

## The screen density
LineageOS sets 640 dpi, which makes the 1440×3200 screen 360×800 dp. BlueOS is laid out on a Pixel 6a, 411×914 dp (the
S10+ and S20 FE are 411 dp wide too). On 360 dp two columns of the home screen are about 172 dp, and two widgets on the
default pages fall below the size their full layout needs: the clock card hides the next alarm (from 176 dp), the date
widget uses its short version (from 185 dp).

`apply-x1s-fixes.sh` sets 560 dpi: exactly 411.4×914.3 dp, the same as the Pixel 6a. Text and icons get about 12 %
smaller than on plain LineageOS; Settings → Display → Display size makes them bigger again. The camera cutout and the
rounded corners were written in dp, so the script rewrites them in pixels at the size they had (cutout 96×140 px,
corners 128 px). The fingerprint sensor's position is in pixels already.

`build.sh` always runs this script. To keep 640 dpi, build by hand with [BUILDING.md](../../docs/BUILDING.md), `x1s.xml`
and `blueos-pinned.xml`, and don't run it.

## Build
You need 64-bit x86 Linux (Ubuntu 22.04 or 24.04) or Windows with WSL2, about 400 GB of free SSD space and 32 GB of RAM
plus 32 GB or more of swap; LineageOS recommends 64 GB of RAM. The sources take hours to download, the first build hours
more.

### Windows: prepare WSL
1. In PowerShell, `wsl -l -v` must list Ubuntu with VERSION 2.
2. WSL takes only half of the RAM unless told otherwise. In PowerShell, `notepad $env:USERPROFILE\.wslconfig`
   creates the settings file (the name must not end in `.txt`). For a computer with 32 GB, put in it:
   ```ini
   [wsl2]
   memory=26GB
   swap=40GB
   ```
   The swap file takes up to 40 GB on `C:` on top of the 400 GB.
3. In PowerShell, `wsl --shutdown`, then open Ubuntu again. `free -h` shows about 25 GB and 40 GB of swap.
4. Turn off sleep in Windows for the time of the build, and keep the Ubuntu window open: closing it stops the build.

**Not enough space on `C:`?** Keep the whole Ubuntu on another drive (NTFS, better an internal one), here `D:`. If Ubuntu
isn't installed yet, install it there, in PowerShell:
```
wsl --update
wsl --install -d Ubuntu-24.04 --location D:\WSL\Ubuntu
```
If it is installed, move it, with the name `wsl -l -v` shows, here `Ubuntu`:
```
wsl --update
wsl --shutdown
wsl --manage Ubuntu --move D:\WSL\Ubuntu
```
Back up anything important in that Ubuntu before moving it. In the Ubuntu window, tell `build.sh` which drive to check, `d` for `D:`:
`echo 'export WSL_DISK=/mnt/d' >> ~/.bashrc`, then open a new window. The swap file stays on `C:`: leave it there if that is
an SSD. On a spinning hard disk the build works, but takes much longer than on an SSD: try `JOBS=4`.

Everything below is typed in the Ubuntu window. Keep the sources in its own home folder, not under `/mnt/c`.

### Packages and git (once)
```
sudo apt update
sudo apt install bc bison build-essential ccache curl erofs-utils flex g++-multilib gcc-multilib git git-lfs gnupg gperf imagemagick kmod protobuf-compiler python3-protobuf lib32readline-dev lib32z1-dev libdw-dev libelf-dev libgnutls28-dev lz4 libsdl1.2-dev libssl-dev libxml2 libxml2-utils lzop pngcrush python-is-python3 rsync schedtool squashfs-tools unzip xsltproc xxd zip zlib1g-dev
git config --global user.name "me"
git config --global user.email "me@example.com"
```

### Build
Clone the repository and branch where you got this folder (`m89wppy/BlueOS` may not have `ports/x1s`), then run the
script from the clone:
```
git clone -b <branch> https://github.com/<owner>/<repository> ~/blueos-port
~/blueos-port/ports/x1s/build.sh check
~/blueos-port/ports/x1s/build.sh
```
`check` only looks at the computer. The second command does everything: LineageOS 24.0 in `~/android/blueos`, `x1s.xml`,
`blueos-pinned.xml`, MindTheGapps, `apply-x1s-fixes.sh`, the build. If it stops, read the last lines and run it again: it
goes on from what is there. Lines like «RPC failed» or «early EOF» are dropped connections: the script tries them again, and
gets the big projects in small pieces (`fetch-big.py`). If it gives up, turn off any VPN, use a cable instead of Wi-Fi, and run it with `SYNC_JOBS=1`. `build.sh build` only builds; the settings are at the top of the file.

`blueos-pinned.xml` is **needed**, not optional: on LineageOS 24.0 of 2026-12-25 five patches no longer apply (two in
SetupWizard, all three in Updater). On the pinned revisions all of them do. It also holds back `lineage-sdk`: the pinned
LineageParts doesn't compile with a newer one (`cannot find symbol TRUST_INTERFACE_HINTED`).

After an error the build goes on with everything that doesn't depend on it, and the script lists the errors at the end.
What is compiled is kept for the next run.

The result, in `~/android/blueos/out/target/product/x1s/`: `BlueOS-<version>-x1s-<date>.zip` and `recovery.img`. In WSL,
open the folder in Windows Explorer, copy the two files to Windows and install from there: WSL doesn't see the phone's
USB cable.
```
cd ~/android/blueos/out/target/product/x1s && explorer.exe .
```
After `git pull` in the clone, `build.sh build` also brings `vendor/blueos` up to date; a full `sync` isn't needed.

This copy of BlueOS also speaks German: menus, widgets, assistant and what the characters say. Their voices are the same as
before. The chibis' texts exist only in Russian, English and Japanese; on a German phone they are English.

### A phone with a broken screen: `MONITOR=1`
For a phone that is used on a monitor with a mouse, or from the computer with
[scrcpy](https://github.com/Genymobile/scrcpy):
```
MONITOR=1 ~/blueos-port/ports/x1s/build.sh build
```
- Your computer may use `adb` (and so scrcpy) from the first start on. Without this, Android asks on the phone's screen.
  The script puts the public key of the Windows `adb` into the build: run `adb devices` in PowerShell once before, so
  that the key exists. If it isn't found, name it: `ADB_KEY=<path of adbkey.pub>`.
- A monitor on the USB-C port shows the phone's screen as soon as it is plugged in. LineageOS would ask on the phone
  first, and then offer an empty desktop. Settings → Connected devices switches to the desktop.
- The setup preselects three navigation buttons: a mouse can't do the back gesture.

**Don't give such a build to anyone**: your computer could control their phone. A build without `MONITOR=1` takes it all
out again.

It doesn't help before BlueOS runs. What you need until then, and **unlocking erases the phone**:
- **You see the screen, but touch is dead:** it can be done. Download mode and the recovery work with the buttons (Volume
  to move, Power to choose). Stock Android, for the «OEM unlocking» switch before and after the reset, needs a USB mouse
  on the USB-C port (adapter or hub): the pointer appears on the phone's screen. Try the mouse **before** unlocking: after
  the reset, `adb` and scrcpy are off until the setup is done with it.
- **The screen is black:** don't start. Those steps are shown on the phone's own screen only, as far as known.

### On a rented server
If your own computer is too small, `cloud.sh` does all of the above on a server rented by the hour. It needs Ubuntu 24.04,
an x86 processor and 500 GB of disk or more. With 32 GB of RAM it works like a computer with 32 GB: the script adds swap and
the build is slow; 128 GB is comfortable. For example Hetzner Cloud's CPX62 (16 shared vCPU, 32 GB) or CCX53 (32 vCPU, 128 GB). **The server costs money until you delete it**, also when it is switched off.

1. In PowerShell, make an SSH key (Enter at every question), show its public part, and paste that at the provider when you
   create the server:
   ```
   ssh-keygen -t ed25519
   type $env:USERPROFILE\.ssh\id_ed25519.pub
   ```
2. The server can start the build by itself. This makes the text for it, with your public adb key in it (run `adb devices`
   once before), and puts it in the clipboard. Fill in the branch you use:
   ```
   $url = "https://raw.githubusercontent.com/<owner>/<repository>/<branch>/ports/x1s/cloud.sh"
   $k = (Get-Content "$env:USERPROFILE\.android\adbkey.pub" -Raw).Split(" ")[0].Trim()
   "#!/bin/bash`necho '$k' > /root/adbkey.pub`ncurl -fsSL --retry 5 -o /usr/local/bin/blueos $url`nchmod +x /usr/local/bin/blueos`n/usr/local/bin/blueos" | Set-Clipboard
   ```
   Paste it in the field for cloud-init (also called «user data» or «cloud config») when you create the server.
3. Look how far it is at any time, from your computer: `ssh root@<server's IP> blueos status`. After an error or a fix, run
   `ssh root@<server's IP> blueos`: it goes on from what is there. If the memory ran out: `ssh root@<server's IP> JOBS=6 blueos`.
4. At the end, `status` prints the command that copies the zip, `recovery.img` and their checksums to your computer. Compare
   the checksums (`Get-FileHash <file>`), **then delete the server**, with any volume, IP address or snapshot left over.

The build is signed with Android's public test keys: fine for your own phone. To share builds, sign them with your own
keys ([BUILDING.md](../../docs/BUILDING.md), «Signing»).

## Install
**Unlocking erases the phone and trips Samsung Knox for good** (Samsung Pay, Secure Folder and some banking apps stop
working, also after going back to stock). Back up everything, including two-factor codes, and remove your Google and
Samsung accounts first. Don't lock the bootloader while BlueOS is installed.

These are the steps of the [LineageOS page for this phone](https://wiki.lineageos.org/devices/x1s/install/), with the
BlueOS files. You need `adb`, [samloader-rs](https://github.com/topjohnwu/samloader-rs/releases/latest) and, on Windows,
the [Samsung USB Driver](https://developer.samsung.com/android-usb-driver).

1. The phone must run **stock Android 13**. Check that calls and SMS work.
2. Unlock: connect to Wi-Fi, tap «Build number» 7 times, turn on **OEM unlocking** in Developer options. Power off, hold
   **Volume Up + Volume Down** and plug the USB cable into the computer. Choose «Device unlock mode» and confirm.
3. The phone resets itself. Skip through the setup, connect to Wi-Fi, open Developer options again and check that **OEM
   unlocking** is still on.
4. Power off, enter Download mode the same way, choose «Continue», then flash the recovery:
   ```
   samloader flash --partition RECOVERY recovery.img --no-reboot
   ```
5. Hold **Volume Down + Power** for 8–10 seconds; the moment the screen goes black, hold **Volume Up + Power** with the
   cable still connected. If the stock system starts instead, it puts its own recovery back: repeat step 4.
6. In the recovery: **Factory reset → Format data / factory reset**, then **Apply update → Apply from ADB**:
   ```
   adb -d sideload BlueOS-<version>-x1s-<date>.zip
   ```
   It can stop at 47 % on the computer; the phone's screen tells whether it finished. Then **Reboot system now**.

## Check on the phone
Besides the list in [PORTING.md](../../docs/PORTING.md):
- **Density:** `adb shell wm density` says 560. The clock card on the first page shows the next alarm when one is set.
- **Dynamic Island:** the S20's cutout is a rectangle from the top edge of the screen, not a circle around the camera as
  on the Pixel 6a, so the capsule comes out taller (about 48 dp instead of 34) and may sit off the camera's centre.
  Wallpaper & style has sliders for its position and size. If you find values that fit, please share them.
- **Fingerprint:** the sensor is under the screen: check unlocking with a character or a Lobby on the lock screen.
- **eSIM:** the LineageOS wiki lists it as a known limitation of this phone.

## What was checked (2026-12-25, `MONITOR=1` on 2026-12-29)
- `cloud.sh`: its steps with stand-ins for the system's programs and the build (start, error, going on, result), and that
  Ubuntu 24.04 has all the packages. Then run for real on 2027-01-01, on a server with 32 CPU threads and 128 GB of RAM:
  2 h 40 min from the empty server to the zip (1.6 GB).
- `MONITOR=1`: the settings and the key were followed through the Android 17 sources, and the script's part was run with a
  made-up key. Then built on that server. Not tried with a monitor.
- All BlueOS 1.1.1 patches apply on the revisions in `blueos-pinned.xml` (177 of 177), and the five added after them.
- `apply-x1s-fixes.sh` on `device/samsung/x1s` `0444995`, twice in a row.
- Every repository in `x1s.xml` has the branch it asks for.
- `build.sh`: the check and the download, for a few of the repositories but with the whole LineageOS manifest (no
  conflicts); the build step only with stand-ins for Android's build tools.
- The kernel's device tree files of the 4G and the 5G phone, compared for revision 21 (see «The 4G model»).
- The device trees set none of the properties `config/blueos.mk` sets, so no «duplicate sysprop» is expected.

- A first real build (2026-12-26, WSL2) compiled 198,408 of 232,604 steps, then stopped at the `lineage-sdk` mismatch
  that is now pinned.

- Installed and started on a real SM-G980F on 2027-01-02 (hardware revision 22, stock firmware `G980FXXSNHYB1`). TWRP from
  before had left the phone in Download mode with «SVB Fail»; flashing the `recovery.img` of this build fixed that.

**Not checked:** the list in «Check on the phone», and how stable it is over days.

Revisions looked at: `x1s` `0444995`, `universal9830-common` `4d69724`, kernel `1a781d0`, blobs `x1s` `6f3d85c`,
`universal9830-common` blobs `b4d66df`.

Sharing a build? It must keep [NOTICE](../../NOTICE) and say that it is based on
[BlueOS by m89wppy](https://github.com/m89wppy/BlueOS).
