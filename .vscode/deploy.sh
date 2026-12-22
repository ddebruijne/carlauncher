#!/bin/bash
# Full deploy: build, install, launch on emulator
# Usage: ./.vscode/deploy.sh

set -e

unset LD_LIBRARY_PATH
export ANDROID_HOME=/home/danny/Android/Sdk
ADB="$ANDROID_HOME/platform-tools/adb"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(dirname "$SCRIPT_DIR")"
PKG="com.donk.carlauncher"

echo "=== Building debug APK ==="
cd "$PROJECT_DIR"
./gradlew assembleDebug --console=plain -q

echo "=== Installing on emulator ==="
# Remove pre-rename packages if still installed (different applicationId,
# so install -r would not replace them and they would keep the HOME role).
$ADB -s emulator-5554 uninstall com.stinger.launcher 2>/dev/null || true
$ADB -s emulator-5554 uninstall com.donk.launcher 2>/dev/null || true
# Note: installing force-kills the app because it is the running home app.
# The screen goes black / shows the wallpaper or stock launcher for a few
# seconds during this window. That is expected, not a crash.
$ADB -s emulator-5554 install -r -g app/build/outputs/apk/debug/app-debug.apk

echo "=== Re-asserting HOME role ==="
# Reinstalling can leave HOME resolution pointing at the system fallback
# (com.android.settings/.FallbackHome). Re-grant the role so HOME intents
# always resolve to this app.
$ADB -s emulator-5554 shell cmd role add-role-holder --user 0 android.app.role.HOME "$PKG"

echo "=== Launching app via HOME intent ==="
# Launch through the same intent the system uses for the home key, so this
# also verifies that HOME resolution points at this app.
$ADB -s emulator-5554 shell am start -a android.intent.action.MAIN -c android.intent.category.HOME

echo "=== Verifying app reached the foreground ==="
RESUMED=""
for i in $(seq 1 10); do
    RESUMED=$($ADB -s emulator-5554 shell dumpsys activity activities | grep mResumedActivity | head -1)
    if echo "$RESUMED" | grep -q "$PKG"; then
        echo "=== Done. $PKG is in the foreground on emulator-5554 ==="
        exit 0
    fi
    sleep 1
done

echo "=== WARNING: $PKG did not come to the foreground ==="
echo "Currently resumed: $RESUMED"
exit 1
