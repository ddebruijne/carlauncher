#!/bin/bash
# Start emulator with visible window and wait for boot
# Usage: ./.vscode/start-emulator.sh

unset LD_LIBRARY_PATH
export ANDROID_HOME=/home/danny/Android/Sdk
ADB="$ANDROID_HOME/platform-tools/adb"

# Check if already running
if $ADB devices 2>/dev/null | grep -q "emulator-5554.*device$"; then
    echo "Emulator already running and ready."
    exit 0
fi

echo "Starting emulator (with window)..."
# setsid detaches the emulator into its own session/process group so that
# VS Code cannot kill it when the task ends (nohup alone only ignores SIGHUP).
setsid nohup "$ANDROID_HOME/emulator/emulator" \
    -avd stinger_headunit \
    -no-snapshot-save \
    -gpu swiftshader_indirect \
    -no-audio \
    -no-metrics \
    > /tmp/emulator.log 2>&1 < /dev/null &
echo "PID: $! — waiting for boot (up to 120s)..."

for i in $(seq 1 24); do
    sleep 5
    BOOTED=$($ADB -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
    if [ "$BOOTED" = "1" ]; then
        echo "Boot complete! Window should be visible. Ready at emulator-5554"
        exit 0
    fi
    echo "  ... $((i*5))s"
done

echo "Timed out. Check /tmp/emulator.log"
exit 1
