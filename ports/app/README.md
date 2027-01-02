# BlueOS app — Blue-chan and the lobbies on any phone

For phones that can't get BlueOS itself, for example because their bootloader can't be unlocked. It is an ordinary app:
no root, no unlocking, no permissions, nothing goes online. Android 10 or newer.

Based on BlueOS by m89wppy — https://github.com/m89wppy/BlueOS. If you share the app or your own version of it, keep
that line where its users see it (here: the end of the list) and keep [NOTICE](../../NOTICE).

## What it does

- A live wallpaper for the home screen and, where the phone allows it, the lock screen.
- **Blue-chan** comes with the app. She breathes, blinks, looks at your finger and likes a pat on the head.
- **Arona, Plana and the lobbies** are your own files: the app has none of them. Pick the folder you would give to
  BlueOS ([docs/ASSETS.md](../../docs/ASSETS.md)); the app lists who is in it and copies only the one you tap, with her
  voice. Hold a name to delete the copy. Your folder is only read.
- Position and zoom for each character, her voice on a tap (off at first), 30 or 60 pictures a second.

Not here: music, the 3D chibis, the lock screen clock, landscape by turning the phone.

## Build

Java 17 or newer, `python3`, `curl`, `unzip` and `zip` are enough; the Android tools (about 50 MB) are fetched from
Google's repositories, at a fixed version and checked.

```bash
ports/app/build.sh
```

The app lands in `out-app/`. The first build makes a signing key, `~/.config/blueos-app/app.jks`. Back it up and never
publish it: a phone takes an update only from the same key.

## State

Tried on a computer only, with Android 14's own graphics code: finding and copying characters, refusing broken files,
both screens, touches, the camera (never outside the painted room). Not yet seen on a phone: speed, sound, the
lock screen, and the lobbies of the game themselves.
