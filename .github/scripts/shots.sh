#!/usr/bin/env bash
# Maakt schermafbeeldingen van de debug-app op een emulator. Geen set -e: liever halve resultaten dan niets.
set -x
PKG=nl.weerenwind
ACT=$PKG/.MainActivity
OUT=shots
mkdir -p $OUT
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
adb shell settings put global animator_duration_scale 0
adb logcat -c

shot() { # $1 = bestandsnaam, $2.. = extra intent-argumenten, wachttijd via WAIT
  adb shell am start -n $ACT "${@:2}" >/dev/null
  sleep "${WAIT:-4}"
  adb exec-out screencap -p > "$OUT/$1.png"
}

# Eerste start: demo-plekken toevoegen en de verwachting laten ophalen
adb shell am start -n $ACT --ez demo true
sleep 25

# Standaardthema: alle tabs
for tab in 0 1 2 3 5; do WAIT=4 shot "amoled_tab$tab" --es theme amoled --ei tab $tab; done
WAIT=12 shot amoled_tab4_kaart --es theme amoled --ei tab 4
WAIT=4 shot amoled_plekken --ei tab 6
WAIT=3 shot amoled_iconen --ei tab 7
WAIT=3 shot licht_iconen --es theme licht --ei tab 7

# Overige thema's: Vandaag en Kaart
for th in licht nostromo retro grafiet nachtblauw nachtrood contrast; do
  WAIT=4 shot "${th}_tab0" --es theme $th --ei tab 0
  WAIT=10 shot "${th}_tab4_kaart" --es theme $th --ei tab 4
done
adb shell am start -n $ACT --es theme amoled --ei tab 0 >/dev/null

# Logboek van alle netwerkverzoeken (host, doel, HTTP-code) en eventuele fouten/crashes
adb exec-out run-as $PKG cat files/netlog.tsv > $OUT/netlog.tsv || true
adb logcat -d -v brief AndroidRuntime:E '*:S' > $OUT/crashes.txt || true
adb logcat -d -v brief | grep -i "weerenwind" | tail -300 > $OUT/app-log.txt || true
ls -la $OUT
