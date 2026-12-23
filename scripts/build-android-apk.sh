#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
project_root="$PWD"
local_tools="$project_root/.pianoles-local"

export JAVA_HOME="$local_tools/tools/jdk"
export ANDROID_HOME="$local_tools/tools/android"
export ANDROID_USER_HOME="$local_tools/android-user"
export GRADLE_USER_HOME="$local_tools/gradle-user"
export PATH="$JAVA_HOME/bin:$PATH"
gradle="$local_tools/tools/gradle-8.11.1/bin/gradle"
apk_signer="$ANDROID_HOME/build-tools/34.0.0/apksigner"
aapt="$ANDROID_HOME/build-tools/34.0.0/aapt"

for path in "$gradle" "$JAVA_HOME/bin/java" "$apk_signer" "$aapt"; do
    if [[ ! -x "$path" ]]; then
        printf 'Local Android build tool is missing: %s\n' "$path" >&2
        exit 1
    fi
done
if [[ ! -f "$ANDROID_USER_HOME/debug.keystore" ]]; then
    printf 'Local signing key is missing: %s\n' "$ANDROID_USER_HOME/debug.keystore" >&2
    exit 1
fi
if [[ -n "$(git status --porcelain --untracked-files=all -- VERSION app/src app/build.gradle settings.gradle scripts/build-android-apk.sh)" ]]; then
    printf 'Commit the Android sources first so the APK filename identifies the source commit.\n' >&2
    exit 1
fi

commit=$(git rev-parse --short=12 HEAD)
version=$(<VERSION)
if [[ ! "$version" =~ ^([0-9]{1,2})\.([0-9]{1,3})\.([0-9]{1,3})(-alpha\.([1-9][0-9]?))?$ ]]; then
    printf 'Invalid PianoLes version: %s\n' "$version" >&2
    exit 1
fi
base_code=$((10#${BASH_REMATCH[1]} * 1000000 + 10#${BASH_REMATCH[2]} * 1000 + 10#${BASH_REMATCH[3]}))
release_order=${BASH_REMATCH[5]:-99}
if [[ -n "${BASH_REMATCH[5]}" && "$release_order" -ge 99 ]]; then
    printf 'Alpha number must be below 99.\n' >&2
    exit 1
fi
version_code=$((base_code * 100 + release_order))

"$gradle" --offline --no-daemon :app:assembleDebug

apk=app/build/outputs/apk/debug/app-debug.apk
"$apk_signer" verify "$apk"
badging=$("$aapt" dump badging "$apk")
if [[ "$badging" != *"versionCode='$version_code' versionName='$version'"* ]]; then
    printf 'The APK version does not match %s.\n' "$version" >&2
    exit 1
fi

destination="dist/PianoLes-$version-$commit.APK"
mkdir -p dist
cp "$apk" "$destination"
printf 'APK: %s/%s\n' "$project_root" "$destination"
