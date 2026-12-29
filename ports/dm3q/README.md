# Galaxy S23 Ultra (`dm3q`): Bootloader entsperren, BlueOS bauen und installieren, wieder sperren

Stand: 29.12.2026. Nur für **SM-S918B** und **SM-S918B/DS**.

**Kurzfassung**

| Frage | Antwort |
|---|---|
| Läuft BlueOS auf dem S23 Ultra? | Die Grundlage ist da: LineageOS 24.0 unterstützt `dm3q` offiziell. Ein fertiges BlueOS gibt es nicht, man muss es selbst bauen. **Noch niemand hat diesen Port gebaut oder auf einem Gerät getestet.** |
| Bootloader entsperren? | Hängt vom **Binary** («Bit») der Firmware ab. Bis Binary 8 ja, ab Binary 9 mit gesperrtem Bootloader ist kein zuverlässiger Weg bekannt. |
| Mit BlueOS wieder sperren? | **Nein.** Das Telefon würde nicht mehr starten. |
| Mit Samsung-Firmware wieder sperren? | Ja. Knox bleibt aber für immer ausgelöst, und nach einem Update auf One UI 8 oder neuer geht das Entsperren nicht mehr. |

> **Jetzt sofort:** Automatische Updates ausschalten (Entwickleroptionen → «Automatisches Systemupdate» aus, und unter
> Softwareupdate den automatischen Download). Ein Update auf Binary 9 oder höher lässt sich nicht rückgängig machen.

## 1. Geht es mit meinem Gerät?
USB-Debugging einschalten, Kabel anschließen und das Prüfskript starten. Es liest nur und ändert nichts:
```
ports/dm3q/check-s23u.sh
```
Ohne Skript: Einstellungen → Telefoninfo → Softwareinformationen → Buildnummer/Basisband, zum Beispiel `S918BXXS`**`8`**`DYI4`.
Das 9. Zeichen ist das Binary, das 10. die Hauptversion (`D` = One UI 7 / Android 15, `E` = One UI 8, `F` = 8.5, `G` = 9).

| Firmware | Zustand | Weg |
|---|---|---|
| Binary ≤ 8, Version `D` oder älter | gesperrt | Direkt entsperren (Abschnitt 2). Bei älter als `D` vor BlueOS noch Android 15 mit Binary 8 per Odin |
| Binary 8, Version `E`/`F` | gesperrt | Erst zurück auf Android 15 mit Binary 8 (Abschnitt 2a), dann entsperren |
| Binary 9, `A` (= 10) oder höher | gesperrt | **Kein Weg.** Das Gerät lehnt Firmware mit niedrigerem Binary ab, und der neue Bootloader kann nicht mehr entsperren |
| beliebig | schon entsperrt | Keine neuere Samsung-Firmware aufspielen: One UI 8 hat laut Berichten Geräte dabei wieder gesperrt. Mit Binary ≥ 9 ist keine Android-15-Firmware bekannt, die LineageOS verlangt |
| SM-S918U / U1 / W (USA, Kanada) | gesperrt | Kein Weg |

Was bei Binary 9 oder höher **nicht** hilft: Root über Sicherheitslücken (öffnet den Bootloader nicht, ein anderes System
startet damit nicht), «EDL-Dateien» und fremde Bootloader aus Foren (kein bestätigter Erfolg, das Telefon kann dabei
endgültig kaputtgehen), bezahlte «Unlock-Dienste».

**Kein Weg offen?** Figur, Live-Hintergrund und Widgets von BlueOS gibt es auch als normale App, ohne Entsperren:
[ports/app](../app/README.md).

## 2. Bootloader entsperren
**Vorher wissen:** Alles auf dem Telefon wird gelöscht, mehrmals. Knox wird **dauerhaft** ausgelöst: Samsung Wallet/Pay,
Sicherer Ordner und manche Banking-Apps gehen nie wieder, auch nicht mit Original-Firmware. Fotos, Chats und
2FA-Codes sichern, Google- und Samsung-Konto vom Telefon abmelden.

### 2a. Nur bei One UI 8/8.5 mit Binary 8: zurück auf Android 15
Dieser Schritt stützt sich auf Berichte aus Foren (XDA), nicht auf eine offizielle Anleitung.
1. Original-Firmware für **SM-S918B**, Android 15, Binary **8** besorgen, möglichst die neueste für die eigene Region (CSC).
   Gesehen wurden unter anderem `S918BXXS8DYI3` und `S918BXXS8DYI4` (September 2025). Vor dem Flashen das
   9. Zeichen (`8`) und das 10. (`D`) im Dateinamen von **BL** und **AP** prüfen.
2. Download-Modus: ausschalten, **Lauter + Leiser** halten, USB-Kabel zum PC einstecken, mit Lauter bestätigen.
3. In Odin **BL, AP, CP und CSC** (nicht `HOME_CSC`) laden. «Re-Partition» bleibt aus. Starten.
4. Lehnt Odin mit `SW REV CHECK FAIL` ab, ist das Binary im Telefon höher. Dann hier aufhören, nichts erzwingen.

### 2b. Entsperren
1. WLAN verbinden. Einstellungen → Telefoninfo → Softwareinformationen → 7× auf «Buildnummer».
2. Entwickleroptionen → **OEM-Entsperrung** einschalten. Fehlt der Schalter: Datum und WLAN prüfen und neu starten. Auf
   One UI 8 und neuer gibt es ihn nicht mehr, siehe Tabelle oben.
3. Download-Modus (wie oben), auf dem Warnbildschirm **Lauter lange drücken** → «Unlock bootloader» bestätigen. Das Telefon löscht sich.
4. Einrichten, WLAN verbinden, Entwickleroptionen wieder einschalten und prüfen, dass «OEM-Entsperrung» noch **an** ist.
5. Kontrolle: `check-s23u.sh` meldet «Bootloader ist offen».

## 3. BlueOS bauen
Braucht einen Linux-PC (oder WSL2) mit etwa 350 GB freiem SSD-Platz und 32 GB RAM. Allgemeine Anleitung:
[BUILDING.md](../../docs/BUILDING.md).

**Zuerst nur LineageOS:** Das fertige offizielle LineageOS von `download.lineageos.org/devices/dm3q` nach Abschnitt 4
installieren. Startet es und gehen Anrufe, Kamera und S Pen, sind Telefon und Firmware in Ordnung, bevor der
stundenlange Build beginnt. Der Wechsel zu BlueOS löscht die Daten noch einmal.

```
repo init -u https://github.com/LineageOS/android.git -b lineage-24.0 --git-lfs --no-clone-bundle
mkdir -p .repo/local_manifests
# blueos.xml und (für Google Play) gapps.xml wie in BUILDING.md §3 anlegen; für diesen Fork dort dessen Adresse eintragen
cp <dieses Repository>/ports/dm3q/dm3q.xml .repo/local_manifests/
cp <dieses Repository>/manifests/blueos-pinned.xml .repo/local_manifests/
repo sync -j8
mkdir -p vendor/extra
echo '$(call inherit-product, vendor/blueos/config/blueos.mk)' >> vendor/extra/product.mk
source build/envsetup.sh      # es darf kein «BlueOS: FAILED» erscheinen
breakfast dm3q
m bacon
```
`blueos-pinned.xml` ist hier **nötig**: Auf dem LineageOS-Stand vom 29.12.2026 passen die Patches für `Updater` und
`SetupWizard` nicht mehr, auf den gepinnten Ständen passen alle.

Ergebnis in `out/target/product/dm3q/`: `BlueOS-1.1.1-dm3q-<Datum>.zip`, `recovery.img`, `vbmeta.img`.

Wer das Ergebnis weitergibt, muss [NOTICE](../../NOTICE) beilegen und schreiben: «Based on BlueOS by m89wppy —
https://github.com/m89wppy/BlueOS».

## 4. Installieren
Voraussetzung: Bootloader offen, **Android-15-Firmware** (die neueste mit passendem Binary). Das verlangt LineageOS für
`dm3q`, mit falscher Firmware droht laut deren Anleitung ein bleibender Schaden. Werkzeuge:
[samloader-rs](https://github.com/topjohnwu/samloader-rs/releases/latest), `adb`, unter Windows der Samsung-USB-Treiber.

1. Download-Modus, dann die Prüfung des Systems abschalten:
   ```
   samloader flash --partition VBMETA vbmeta.img
   ```
   Das Telefon verlangt ein Zurücksetzen. Danach kurz einrichten, WLAN, prüfen, dass «OEM-Entsperrung» an ist.
2. Wieder Download-Modus, Recovery aufspielen:
   ```
   samloader flash --partition RECOVERY recovery.img --no-reboot
   ```
3. **Sofort** in die Recovery, sonst überschreibt Samsungs System sie: **Leiser + Ein/Aus** halten, bis der Bildschirm
   schwarz wird, dann gleich **Lauter + Ein/Aus** (Kabel bleibt am PC). Es muss das BlueOS-Logo erscheinen.
4. **Factory reset → Format data / factory reset**.
5. **Apply update → Apply from ADB**:
   ```
   adb -d sideload BlueOS-1.1.1-dm3q-<Datum>.zip
   ```
   Ein Halt bei 47 % am PC ist normal, es zählt die Meldung am Telefon.
6. **Reboot system now**. Der erste Start kann bis zu 15 Minuten dauern.

Das ZIP ändert weder Bootloader noch Modem (im Gerätebaum geprüft), das Binary steigt dadurch also nicht.

**Bekannte Grenzen:** eSIM geht mit LineageOS auf `dm3q` nicht. «Systemupdate» findet nichts, denn der Updater fragt
`updates/dm3q.json` im Original-Repository ab, und die gibt es nicht. Neue Versionen per `adb sideload` installieren.

## 5. Bootloader wieder sperren
**Solange BlueOS, LineageOS oder eine fremde Recovery drauf ist: nicht sperren.** Ein gesperrter Samsung-Bootloader
startet nur von Samsung signierte Systeme. Eigene Schlüssel wie beim Pixel (`avb_custom_key`) sind für Samsung nicht
bekannt, und der `dm3q`-Baum baut mit abgeschalteter Prüfung (`--flags 3`) und öffentlichen Testschlüsseln.

Mit Original-Firmware geht es:
1. Vollständige Samsung-Firmware für SM-S918B (Android 15, **gleiches Binary**) mit Odin: BL, AP, CP und **CSC**.
2. Einmal **komplett starten** und einrichten. Erst wenn alles läuft, weitermachen.
3. Download-Modus, **Lauter lange drücken** → «Lock bootloader» bestätigen. Das Telefon löscht sich noch einmal.
4. Kontrolle: Beim Einschalten erscheint keine Entsperr-Warnung mehr, `check-s23u.sh` meldet nicht mehr «offen».

Danach ist das Telefon wieder sicher und bekommt Updates. Knox bleibt auf `0x1`. Solange es auf Android 15 mit Binary 8
bleibt, kann man später wieder entsperren. **Das erste Update auf One UI 8 oder neuer macht das Sperren endgültig.**

## Was geprüft wurde und was nicht
Geprüft am 29.12.2026, ohne Telefon und ohne Build:
- Alle Repositories in `dm3q.xml` haben den Branch `lineage-24.0` (Gerät `ead7c90`, `sm8550-common` `d7fa3c6`, Kernel
  `36ffdaa`, Module `a1fdd08`, Devicetrees `5d524a8`, `hardware/samsung` `2a94607`, Blobs `525f6f1` und `3d54461`).
- Alle BlueOS-Patches lassen sich auf die Stände in `blueos-pinned.xml` anwenden.
- BlueOS und der `dm3q`-Baum setzen keine gleichen Eigenschaften und überschreiben keine gleichen Ressourcen.

Offen: ob der Build durchläuft, ob er startet, und wie Startbildschirm und Widgets auf dem großen Display aussehen
([PORTING.md](../../docs/PORTING.md)).

## Quellen
- LineageOS: [Gerät `dm3q`](https://wiki.lineageos.org/devices/dm3q/), [Installation](https://wiki.lineageos.org/devices/dm3q/install/)
  (gelesen im [Wiki-Quelltext](https://github.com/LineageOS/lineage_wiki))
- XDA, nur als Suchauszug gelesen: [Binary 8 mit One UI 8.5](https://xdaforums.com/t/success-one-ui-8-5-stable-on-s23-ultra-bit-8-full-downgrade-ability-maintained.4785091/),
  [Frage zu Binary 9](https://xdaforums.com/t/how-to-unlock-bootloader-on-s23-ultra-unfortunately-i-accidentally-installed-an-update-with-binary-9.4783718/),
  [Zurück auf One UI 7 zum Entsperren](https://xdaforums.com/t/sm-s918-s916-s911-b-0-models-userdata_aio-odin-flashable-ui-9-0-support-keeps-oem-unlock-installs-twrp-of-for-stock-firmware-unlocked-bootloaders.4610061/)
- [DroidWin: Bootloader wieder sperren](https://droidwin.com/relock-bootloader-on-samsung-devices/) (Suchauszug)

[BlueOS by m89wppy](https://github.com/m89wppy/BlueOS)
