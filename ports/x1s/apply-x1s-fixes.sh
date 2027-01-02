#!/bin/bash
# Part of BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
# Galaxy S20 Exynos (x1s): the screen density BlueOS' home screen is laid out for (560 instead of 640), with the
# camera cutout and the rounded corners kept at the same physical size. See README.md next to this file.
# Run from the top of the tree after `repo sync`. Idempotent; commits locally in device/samsung/x1s (a `repo sync`
# may drop the commit: run the script again).
set -e
cd "${ANDROID_BUILD_TOP:-$PWD}"
D=device/samsung/x1s
[ -d $D ] || { echo "run from the top of the tree, with $D synced"; exit 1; }
[ -z "$(git -C $D status --porcelain)" ] || { echo "$D has uncommitted changes: commit or stash them first"; exit 1; }

python3 - <<'PY'
D = 'device/samsung/x1s/'
RES = D + 'rro_overlays/FrameworkResOverlayDevice/res/values/'
# (file, LineageOS' value, ours): dp at 640 dpi are 4 px each
CHANGES = [
    (D + 'BoardConfig.mk', 'TARGET_SCREEN_DENSITY := 640', 'TARGET_SCREEN_DENSITY := 560'),
    (RES + 'config.xml',
     '<string name="config_mainBuiltInDisplayCutout">M 0,0 H -12 V 35 H 12 V 0 H 0 Z @dp</string>',
     '<string name="config_mainBuiltInDisplayCutout">M 0,0 H -48 V 140 H 48 V 0 H 0 Z</string>'),
    (RES + 'dimens.xml', '<dimen name="rounded_corner_radius_top">32.0dip</dimen>',
     '<dimen name="rounded_corner_radius_top">128px</dimen>'),
    (RES + 'dimens.xml', '<dimen name="rounded_corner_radius_bottom">32.0dip</dimen>',
     '<dimen name="rounded_corner_radius_bottom">128px</dimen>'),
]
# Check everything before writing anything: half of this would misplace the cutout
text = {}
for path, old, new in CHANGES:
    s = text.setdefault(path, open(path).read())
    if s.count(new) == 1 and old not in s:
        continue
    if s.count(old) != 1:
        raise SystemExit(f'{path}: LineageOS changed this line, look at it by hand:\n  {old}')
    text[path] = s.replace(old, new)
for path, s in text.items():
    if s != open(path).read():
        open(path, 'w').write(s)
        print('changed', path)
PY

if [ -n "$(git -C $D status --porcelain)" ]; then
  git -C $D add -A
  git -C $D -c user.name=BlueOS -c user.email=blueos@localhost \
    commit -q -m 'x1s: BlueOS: density 560, cutout and rounded corners in pixels'
fi
git -C $D log --oneline -n 1
