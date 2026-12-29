#!/bin/bash
# Galaxy S23 Ultra (dm3q): kann dieses Gerät entsperrt werden und BlueOS bekommen?
# Liest nur Eigenschaften per adb aus und ändert nichts am Telefon. Siehe README.md daneben.
# Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
# Exit: 0 = Weg frei, 1 = zuerst Downgrade/Klärung nötig, 2 = kein Weg, 3 = kein Gerät/unlesbar
ADB=${ADB:-adb}

command -v "$ADB" >/dev/null || { echo "adb nicht gefunden (Android SDK Platform-Tools installieren)."; exit 3; }
[ "$("$ADB" get-state 2>/dev/null | tr -d '\r')" = device ] ||
    { echo "Kein Gerät: USB-Debugging einschalten, Abfrage am Telefon bestätigen, nur ein Gerät anschließen."; exit 3; }
prop() { "$ADB" shell getprop "$1" 2>/dev/null | tr -d '\r'; }

model=$(prop ro.boot.em.model); [ -n "$model" ] || model=$(prop ro.product.model)
bl=$(prop ro.bootloader)
android=$(prop ro.build.version.release)
locked=$(prop ro.boot.flash.locked)
knox=$(prop ro.boot.warranty_bit)

echo "Modell:            $model"
echo "Android (System):  $android"
echo "Bootloader:        $bl"

[ "$model" = SM-S918B ] || { echo
    echo "NEIN: Der LineageOS-Gerätebaum dm3q ist nur für SM-S918B (und SM-S918B/DS)."
    echo "US-/Kanada-Modelle (SM-S918U, U1, W) lassen sich nicht entsperren."; exit 2; }

# S918B XX S 8 D Y I 4: Stelle 9 = Binary («Bit»), Stelle 10 = Hauptversion (D = One UI 7 / Android 15, E = One UI 8 …)
[[ $bl =~ ^S918B[A-Z]{2}[US]([0-9A-Z])([A-Z])[A-Z]{2}[0-9A-Z]$ ]] ||
    { echo; echo "Bootloader-Version nicht erkannt: von Hand prüfen (README.md)."; exit 3; }
bit=${BASH_REMATCH[1]}; major=${BASH_REMATCH[2]}
echo "Binary (Bit):      $bit"
echo "Bootloader-Stand:  $major (D = Android 15 / One UI 7)"
echo "Knox-Bit:          ${knox:-unbekannt} (1 = dauerhaft ausgelöst)"
echo

if [ "$locked" = 0 ]; then
    if [ "$major" = D ]; then
        echo "JA: Bootloader ist offen, Android-15-Firmware vorhanden. Weiter mit «Installieren» in README.md."; exit 0
    fi
    echo "ACHTUNG: Bootloader ist offen, aber nicht auf Android-15-Stand. NICHT auf neuere Firmware aktualisieren."
    if [[ $bit < 9 ]]; then
        echo "Vor BlueOS erst Android 15 mit Binary 8 aufspielen (S918BXX?8D…), siehe README.md."
    else
        echo "LineageOS verlangt Android-15-Firmware; mit Binary $bit ist keine bekannt. Vor dem Flashen erst beim Betreuer"
        echo "des LineageOS-Ports nachfragen: falsche Firmware kann das Telefon dauerhaft beschädigen."
    fi
    exit 1
fi
[ "$locked" = 1 ] || { echo "Sperrzustand nicht lesbar (ro.boot.flash.locked='$locked'): im Download-Modus nachsehen."; exit 3; }

if [[ $major < E ]]; then
    echo "JA: Dieser Bootloader-Stand kennt das Entsperren noch. KEIN Update installieren, dann weiter mit README.md."
    [ "$major" = D ] || echo "Hinweis: vor BlueOS noch Android 15 per Odin (Binary $bit bis 8), nicht per Online-Update."
    exit 0
fi
if [[ $bit < 9 ]]; then
    echo "VIELLEICHT: One UI 8 oder neuer, aber noch Binary $bit. Zurück auf Android 15 mit Binary 8 (S918BXX?8D…),"
    echo "dann entsperren. Online-Updates SOFORT ausschalten: ein Update auf Binary 9 oder höher schließt diesen Weg für immer."
    exit 1
fi
echo "NEIN: Binary $bit mit gesperrtem Bootloader. Android 15 (Binary 8) wird abgelehnt und dieser Bootloader hat keine"
echo "Entsperrfunktion mehr. Derzeit ist kein zuverlässiger Weg bekannt."
exit 2
