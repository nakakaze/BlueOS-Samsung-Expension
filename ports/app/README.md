# BlueOS Look: Teile von BlueOS als normale App

Für Telefone, deren Bootloader sich nicht entsperren lässt, z. B. das Galaxy S23 Ultra mit One UI 9
([ports/dm3q](../dm3q/README.md)). Kein Root, kein Datenverlust, Knox bleibt unberührt, jederzeit deinstallierbar.
Braucht Android 14 oder neuer. **Basiert auf [BlueOS von m89wppy](https://github.com/m89wppy/BlueOS).**

Stand 0.1, Prototyp: auf dem PC unter Android 17 (Robolectric) ausgeführt, **noch auf keinem Telefon getestet**.

## Was drin ist
- **Blue-chan**, das eigene Maskottchen von BlueOS, mit dem Originalcode aus `libs/arona`: Sie schaut dem Finger nach,
  lässt sich streicheln, antwortet auf Tippen (Text und Stimme, kein Deutsch, sonst Englisch) und reagiert auf Neigen,
  Schütteln und Fallen.
- **Live-Hintergrund** mit ihr, hell und dunkel nach dem System. Ihre Stimme ist dort zuerst aus (Optionen).
- **Widgets**: Halo-Uhr, Uhr auf Karte, Uhr als Kachel, Übersicht (Begrüßung, Datum, Wecker), Akku.
- Keine Berechtigungen, kein Internet. Keine Spieldateien.

## Wie nah kommt eine App an BlueOS?
| BlueOS | Als App |
|---|---|
| Figur, Berührung, Stimme, Bewegung | ✅ drin, gleicher Code |
| Live-Hintergrund, helles/dunkles Design | ✅ drin (eigener Himmel statt der BlueOS-Hintergründe) |
| Uhr-, Übersichts- und Akku-Widget | ✅ drin. Schrift ist die des Systems, weil Widgets keine eigenen Schriften laden. Der Akkustand ist nur live, solange der Hintergrund aktiv ist, sonst alle 30 Minuten; Kopfhörer fehlen |
| Wetter | 🔧 machbar, braucht Internet und einen Ort |
| Musik-Widget | 🔧 machbar, braucht Zugriff auf Benachrichtigungen |
| Equalizer | 🔧 machbar, braucht die Mikrofon-Berechtigung |
| Kalender in der Übersicht, Countdown, Foto-Widget | 🔧 machbar |
| Assistent mit Sprachsteuerung | 🔧 großenteils machbar, viel Arbeit |
| Chibis (3D) | 🔧 im Hintergrund machbar, auf Widgets sitzen können sie nicht |
| Schnellschalter | ⚠️ Taschenlampe ja, die übrigen nur mit Zusatzrechten oder über die Systemeinstellungen |
| Dynamic Island | ⚠️ nur nachgebaut als Fenster über anderen Apps |
| Figur und Uhr auf dem Sperrbildschirm | ❌ Uhr nein. Ob One UI den Live-Hintergrund dort zeigt, muss das Telefon zeigen |
| Milchglas, Lautstärkeregler, Statusleiste, App-Übergänge, Ordner und Symbole | ❌ gehören One UI |
| Startanimation, Systemschriften, Einstellungen, Updates | ❌ nur mit entsperrtem Bootloader |

## Bauen
```
ports/app/build.sh
```
Braucht `bash`, `curl`, `unzip`, `python3` und ein JDK ab Version 17. Lädt etwa 120 MB Werkzeuge (geprüft per SHA-256) nach
`ports/app/out` und legt dort `blueos-look.apk` ab. `out/look.jks` ist der Signaturschlüssel: aufheben, nie
veröffentlichen. Mit einem anderen Schlüssel lässt sich eine neue Version erst nach dem Deinstallieren der alten installieren.

`libs/arona` wird unverändert benutzt. `build.sh` tauscht nur zwei Stellen aus: `Settings.Secure` gegen eigene
Einstellungen (`Settings.kt`) und `/data/misc/blueos` gegen den Ordner der App.

## Installieren
1. `blueos-look.apk` aufs Telefon kopieren und antippen, oder am PC `adb install blueos-look.apk`.
2. Sperrt One UI die Installation: Einstellungen → Sicherheit und Datenschutz → **Automatische Sperre** kurz aus-, danach
   wieder einschalten.
3. App öffnen → **Hintergrund** und **Widgets**.

## Was am Telefon zu prüfen ist
Läuft der Hintergrund flüssig, und wie viel Akku braucht er? Reagiert sie auf dem Startbildschirm auf Berührung? Bietet
One UI den Hintergrund auch für den Sperrbildschirm an? Passen die Widget-Größen ins Raster?

## Lizenz
BlueOS: [LICENSE](../../LICENSE) und [NOTICE](../../NOTICE), beide liegen auch in der APK. Die Figur nutzt die
[Spine Runtimes](https://esotericsoftware.com/spine-runtimes-license): Wer die App **weitergibt**, sollte deren Bedingungen
vorher lesen, sie verlangen eine eigene Spine-Editor-Lizenz.
