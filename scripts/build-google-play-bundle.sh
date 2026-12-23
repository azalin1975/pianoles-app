#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
project_root="$PWD"
local_tools="$project_root/.pianoles-local"

export JAVA_HOME="$local_tools/tools/jdk"
export ANDROID_HOME="$local_tools/tools/android"
export ANDROID_USER_HOME="$local_tools/android-user"
export GRADLE_USER_HOME="$local_tools/gradle-user"
gradle="$local_tools/tools/gradle-8.11.1/bin/gradle"
upload_key="$local_tools/play/upload.jks"

if [[ $# -ne 1 || -z "$1" || "$1" == -* ]]; then
    printf 'Usage: %s <Play upload key alias>\n' "$0" >&2
    exit 1
fi
if [[ ! -f "$upload_key" ]]; then
    printf 'Play upload keystore is missing: %s\n' "$upload_key" >&2
    exit 1
fi
if [[ -n "$(git status --porcelain --untracked-files=all -- VERSION app/src app/build.gradle app/proguard-rules.pro settings.gradle scripts/build-google-play-bundle.sh)" ]]; then
    printf 'Commit the Android sources and Play build configuration first.\n' >&2
    exit 1
fi

"$gradle" --offline --no-daemon :app:bundleRelease
bundle=app/build/outputs/bundle/release/app-release.aab
commit=$(git rev-parse --short=12 HEAD)
version=$(<VERSION)

mkdir -p dist
destination="dist/PianoLes-$version-$commit.aab"
staging=$(mktemp -d dist/.play-signing.XXXXXX)
trap 'rm -rf -- "$staging"' EXIT
signed_bundle="$staging/$(basename "$destination")"

# Prompt for the upload key password instead of passing credentials in arguments.
"$JAVA_HOME/bin/jarsigner" -keystore "$upload_key" -signedjar "$signed_bundle" "$bundle" "$1"
"$JAVA_HOME/bin/jarsigner" -verify -strict -keystore "$upload_key" "$signed_bundle" "$1"
# Archive the exact mapping carried by the signed bundle. Different builds
# of the same commit may have different mappings, so retain each by digest.
umask 077
mapping="$staging/mapping.txt"
unzip -p "$signed_bundle" BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map > "$mapping"
cmp "$mapping" app/build/outputs/mapping/release/mapping.txt
digest=$(sha256sum "$mapping")
archive="$local_tools/play/mappings/$version/$commit/${digest%% *}"
mkdir -p "$archive"
if [[ -e "$archive/mapping.txt" ]]; then
    cmp "$mapping" "$archive/mapping.txt"
else
    mv -- "$mapping" "$archive/mapping.txt"
fi
printf 'R8 mapping: %s/mapping.txt\n' "$archive"
mv -- "$signed_bundle" "$destination"
printf 'Google Play bundle: %s/%s\n' "$project_root" "$destination"
