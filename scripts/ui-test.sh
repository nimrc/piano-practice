#!/usr/bin/env bash
set -euo pipefail

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

launched_emulator=0
emu_pid=""

cleanup() {
    if [[ "$launched_emulator" -eq 1 ]]; then
        adb emu kill >/dev/null 2>&1 || true
        if [[ -n "$emu_pid" ]] && kill -0 "$emu_pid" >/dev/null 2>&1; then
            kill "$emu_pid" >/dev/null 2>&1 || true
        fi
    fi
}
trap cleanup EXIT

connected_device() {
    adb devices | awk 'NR>1 && $2=="device" {print $1; exit}'
}

if [[ -z "$(connected_device)" ]]; then
    avds="$(emulator -list-avds || true)"
    if [[ -z "$avds" ]]; then
        echo "Error: no connected Android device and no AVDs found." >&2
        exit 1
    fi

    if [[ -n "${AVD:-}" ]]; then
        avd="$AVD"
    elif printf '%s\n' "$avds" | grep -qx 'piano36'; then
        avd="piano36"
    elif printf '%s\n' "$avds" | grep -qx 'grunt-tab36'; then
        avd="grunt-tab36"
    else
        avd="$(printf '%s\n' "$avds" | head -n 1)"
    fi

    echo "Starting headless emulator for AVD: $avd"
    emulator -avd "$avd" \
        -no-window \
        -no-audio \
        -no-boot-anim \
        -gpu swiftshader_indirect \
        -no-snapshot-save \
        >/tmp/piano-ui-test-emulator.log 2>&1 &
    emu_pid=$!
    launched_emulator=1

    deadline=$((SECONDS + 180))
    adb wait-for-device
    while true; do
        boot_completed="$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')"
        if [[ "$boot_completed" == "1" ]]; then
            break
        fi
        if ! kill -0 "$emu_pid" >/dev/null 2>&1; then
            echo "Error: emulator process exited unexpectedly. Log:" >&2
            tail -n 50 /tmp/piano-ui-test-emulator.log >&2 || true
            exit 1
        fi
        if (( SECONDS >= deadline )); then
            echo "Error: timed out waiting for emulator to boot (180s)." >&2
            exit 1
        fi
        sleep 2
    done
fi

adb shell input keyevent 82 >/dev/null 2>&1 || true
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

./gradlew connectedDebugAndroidTest "$@"
