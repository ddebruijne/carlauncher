#!/bin/bash
# Start the Stinger headunit emulator (API 30, 1280x720, 160dpi, landscape)
# Usage: ./start-emulator.sh

unset LD_LIBRARY_PATH
export ANDROID_HOME=/home/danny/Android/Sdk
export ANDROID_SDK_ROOT=/home/danny/Android/Sdk

EMULATOR="$ANDROID_HOME/emulator/emulator"
ADB="$ANDROID_HOME/platform-tools/adb"

# Check if already running
if $ADB devices 2>/dev/null | grep -q "emulator-5554"; then
    echo "Emulator already running."
    exit 0
fi

echo "Starting Stinger headunit emulator..."
nohup "$EMULATOR" \
    -avd stinger_headunit \
    -no-snapshot-save \
    -no-window \
    -gpu swiftshader_indirect \
    -no-audio \
    -no-metrics \
    > /tmp/emulator.log 2>&1 &

echo "Emulator PID: $!"
echo "Log: /tmp/emulator.log"
echo ""
echo "Waiting for boot (up to 120s)..."

for i in $(seq 1 24); do
    sleep 5
    BOOTED=$($ADB -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
    if [ "$BOOTED" = "1" ]; then
        echo "Boot complete!"
        echo ""
        echo "Install launcher:  $ADB -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk"
        echo "Set as HOME:       $ADB -s emulator-5554 shell cmd role add-role-holder --user 0 android.app.role.HOME com.donk.carlauncher"
        exit 0
    fi
    echo "  ... waiting ($((i*5))s)"
done

echo "Timed out waiting for boot. Check /tmp/emulator.log"
exit 1
