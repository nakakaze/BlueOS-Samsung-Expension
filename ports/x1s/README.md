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

To keep 640 dpi, don't run the script: everything else in this guide is the same.

## Build
You need Linux (or WSL2), about 350 GB of free SSD space and 32 GB of RAM. First do steps 1–3 of
[BUILDING.md](../../docs/BUILDING.md). In step 3, `blueos.xml` must point at the repository and branch where you got this
folder: `m89wppy/BlueOS` may not have `ports/x1s`. Then, from the top of the tree:
```
mkdir -p .repo/local_manifests
cp vendor/blueos/ports/x1s/x1s.xml vendor/blueos/manifests/blueos-pinned.xml .repo/local_manifests/
repo sync -j8 --force-sync
vendor/blueos/ports/x1s/apply-x1s-fixes.sh
source build/envsetup.sh
breakfast x1s
m bacon -j$(nproc)
```
`blueos-pinned.xml` is **needed**, not optional: on LineageOS 24.0 of 2026-12-25 five patches no longer apply (two in
SetupWizard, all three in Updater). On the pinned revisions all of them do. `source build/envsetup.sh` must not print a
single `BlueOS: FAILED`.

The result, in `out/target/product/x1s/`: `BlueOS-<version>-x1s-<date>.zip` and `recovery.img`.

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

## What was checked (2026-12-25)
- All BlueOS 1.1.1 patches apply on the revisions in `blueos-pinned.xml` (177 of 177).
- `apply-x1s-fixes.sh` on `device/samsung/x1s` `0444995`, twice in a row.
- Every repository in `x1s.xml` has the branch it asks for.
- The kernel's device tree files of the 4G and the 5G phone, compared for revision 21 (see «The 4G model»).
- The device trees set none of the properties `config/blueos.mk` sets, so no «duplicate sysprop» is expected.

**Not checked:** the build itself, booting, and everything on a real phone.

Revisions looked at: `x1s` `0444995`, `universal9830-common` `4d69724`, kernel `1a781d0`, blobs `x1s` `6f3d85c`,
`universal9830-common` blobs `b4d66df`.

Sharing a build? It must keep [NOTICE](../../NOTICE) and say that it is based on
[BlueOS by m89wppy](https://github.com/m89wppy/BlueOS).
