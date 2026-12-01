SDK=~/AppData/Local/Android/Sdk; T=$(cygpath -m "$TEMP")
for n in $*; do echo "== $n"; $SDK/platform-tools/adb.exe emu kill >/dev/null; sleep 12
(timeout 10000 $SDK/emulator/emulator.exe -avd cal -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -camera-back videofile:$T/shaky_$n.mp4 > /tmp/emu.log 2>&1 &)
sleep 25; for i in $(seq 60); do [ "$($SDK/platform-tools/adb.exe shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done; sleep 12
N=14 PYTHONUTF8=1 python -u live.py; $SDK/platform-tools/adb.exe logcat -d -s Scan:I | tail -${L:-4} | cut -c30-350; done
