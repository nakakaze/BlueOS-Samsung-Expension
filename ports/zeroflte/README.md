# BlueOS Lite on Samsung Galaxy S6 (zeroflte)

**Not tried on a phone yet.** What was checked is at the end.

For the **SM-G920F, SM-G920I and SM-G920FD**. Not for the S6 edge (SM-G925), edge+ or US models: Settings → About phone
shows the model.

## What this is
The newest Android with a maintained device tree and patches here is **Android 13 (LineageOS 20)**, by the
[Exynos7420 project](https://github.com/Exynos7420). The full BlueOS is made for Android 17: of 71 patches tried on
Android 13, 7 applied. So this is not the full BlueOS but **BlueOS Lite**, LineageOS 20 with what works without patches:
- the halo boot animation;
- **Blue-chan as a live wallpaper**: she breathes, blinks, looks at your finger and likes a pat on the head; the sky
  behind her follows the time of day;
- a BlueOS wallpaper from the first start, and the system colours taken from it;
- the lock sounds «Start».

Not in it: the BlueOS lock screen, home screen, Dynamic Island, widgets, fonts and settings. There are no files from
Blue Archive.

## Good to know about the phone
- **No VoLTE** ([LineageOS lists it as a quirk of this phone](https://wiki.lineageos.org/devices/zerofltexx/)): calls go
  over 2G/3G. Where these networks are switched off, calls don't work, **emergency calls included**.
- The phone keeps a kernel 3.10 and Samsung drivers from 2018, and the keystore patch hides some errors: don't use it
  for banking or as the only phone.
- Google Play isn't included. MindTheGapps for Android 13 (arm64) is a separate zip, installed in TWRP right after the
  ROM and before the first start; whether it fits on the system partition is not checked.

## Build
You need 64-bit Ubuntu (WSL2 is fine), about 250 GB free, 16 GB of RAM or more plus swap (32 GB together). Set up Ubuntu
as in [the Galaxy S20 port](../x1s/README.md), «Build»: the same packages.

Android 13 also needs two old libraries that Ubuntu 23.10 and later no longer have:
```
cd /tmp
curl -LO http://archive.ubuntu.com/ubuntu/pool/universe/n/ncurses/libtinfo5_6.3-2ubuntu0.4_amd64.deb
curl -LO http://archive.ubuntu.com/ubuntu/pool/universe/n/ncurses/libncurses5_6.3-2ubuntu0.4_amd64.deb
sudo apt install -y ./libtinfo5_6.3-2ubuntu0.4_amd64.deb ./libncurses5_6.3-2ubuntu0.4_amd64.deb
```
Then, from your clone of this repository:
```
ports/zeroflte/build.sh check
ports/zeroflte/build.sh
```
It downloads LineageOS 20 to `~/android/blueos-s6`, adds the S6 sources (`zeroflte.xml`), applies the three patches of the
Exynos7420 project, copies BlueOS Lite to `vendor/blueos-lite` and builds. If it stops, read the last lines and run it
again: it goes on from what is there. `LITE=0` builds plain LineageOS, a good test if BlueOS Lite is suspected of a fault.

On a rented server that builds [the Galaxy S20](../x1s/README.md) («On a rented server» there), `cloud.sh` queues this build
behind it. As root on the server:
```
curl -fsSL --retry 5 -o /usr/local/bin/blueos-s6 https://raw.githubusercontent.com/<owner>/<repository>/<branch>/ports/zeroflte/cloud.sh
chmod +x /usr/local/bin/blueos-s6
blueos-s6
blueos-s6 status
```
When the S20 build is finished and its zip is safe in `/root/blueos`, the S20's compiled files are deleted to make room. The
S6 zip ends up in `/root/blueos-s6`. Delete the server only when you have copied both.

The result: `~/android/blueos-s6/out/target/product/zeroflte/lineage-20.0-<date>-UNOFFICIAL-BlueOS-Lite-0.1-zeroflte.zip`.
It is signed with Android's public test keys: fine for your own phone.

To change the parts of BlueOS Lite, edit `lite/` here, not `vendor/blueos-lite`: the script overwrites that folder.

## Install
**This erases the phone and trips Samsung Knox for good.** Back up everything first, **remove your Google and Samsung
accounts** (or the phone stays locked to them), and bring the stock Android 7 up to date.

1. If Developer options has «OEM unlocking», turn it on.
2. Get TWRP for `zeroflte` from [dl.twrp.me/zeroflte](https://dl.twrp.me/zeroflte): the newest `.img`, not `.tar`.
3. Power off. Hold **Volume Down + Home + Power**, confirm with Volume Up, connect the USB cable, and flash it with
   [samloader-rs](https://github.com/topjohnwu/samloader-rs/releases/latest):
   ```
   samloader flash --partition RECOVERY twrp.img --no-reboot
   ```
4. Hold **Volume Down + Home + Power** until the screen goes black, then at once **Volume Up + Home + Power**: TWRP must
   start before the stock system does, which would put its own recovery back.
5. In TWRP, **Backup → EFS** (and Boot, System) first, and copy the `TWRP` folder to the computer: EFS holds the phone's
   IMEI, and nobody can give it back to you. Then **Wipe → Format Data → yes**, then **Advanced Wipe** → System, Cache, Dalvik.
6. **Advanced → ADB Sideload**, then on the computer:
   ```
   adb sideload lineage-20.0-<date>-UNOFFICIAL-BlueOS-Lite-0.1-zeroflte.zip
   ```
7. Reboot. The first start can take several minutes.

**It crashes or restarts right after starting?** Builds from before 2027-01-02 lower the CPU's voltages to values found on
the phone of the device sources' author, as soon as Android has started; another chip may need more. To switch that off
without a new build, start TWRP and run on the computer:
```
adb shell "mount /system; mount -o remount,rw /system; mount -o remount,rw /system_root; cd /system/system/vendor || cd /system_root/system/vendor || cd /system/vendor; sed s/^persist.vendor.undervolt=1/persist.vendor.undervolt=0/ build.prop > /tmp/p && cat /tmp/p > build.prop; sync; pwd; grep undervolt build.prop"
```
The last line must be `persist.vendor.undervolt=0`; messages about folders and mounts that don't exist don't matter. If it still
crashes, go to TWRP right after the crash and get the log: `adb shell cp /proc/last_kmsg /tmp/`, `adb pull /tmp/last_kmsg`.

Blue-chan: long press on the home screen → Wallpaper & style → live wallpapers.

## What was checked (2026-12-28)
- Every S6 repository downloads at the revision in `zeroflte.xml`, except Samsung's files, for which only the revision was
  looked up; the manifest merges with LineageOS 20 (1258 projects, no conflicts).
- The three patches apply on LineageOS 20.
- The wallpaper's code compiles against the Android 13 SDK. Her movements ran on a computer (idle, look, pat, 16 minutes of
  idle without drift), and pictures of them look right.

- Built to the end on 2026-12-29 (WSL2, 32 GB of RAM, commit `0edfb70`): a zip of 762 MB that passes the zip test, with the
  wallpaper app, the boot animation, the lock sounds and the wallpaper in it.

- Started on a real SM-G920F on 2027-01-02. With the lowered CPU voltages it crashed right after the boot animation; after
  they were switched off («Install» above) it stayed on.

**Not checked:** how stable it is over days, and calls, SMS, mobile data, camera and the rest of the phone's hardware.
