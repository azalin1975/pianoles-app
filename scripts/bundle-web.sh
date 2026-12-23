#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
output=${1:?Usage: bundle-web.sh output/app.min.js [--watch=forever]}
shift
bundler=${PIANOLES_ESBUILD:-"$project_root/.pianoles-local/tools/esbuild/esbuild"}
expected_version=0.28.2
app_version=$(<"$project_root/VERSION")
build_id=$(git -C "$project_root" rev-parse --short=12 HEAD 2>/dev/null || printf unknown)

if [[ ! -x "$bundler" ]] || [[ "$("$bundler" --version)" != "$expected_version" ]]; then
    printf 'Install esbuild %s at %s before building PianoLes.\n' "$expected_version" "$bundler" >&2
    exit 1
fi

exec "$bundler" "$project_root/app/src/main/web/app.js" \
    --bundle --minify --loader:.html=text --platform=browser --format=iife --target=chrome90,safari16 \
    --define:PIANOLES_BUILD_ID="\"${PIANOLES_WEB_BUILD_ID:-$build_id}\"" \
    --define:PIANOLES_VERSION="\"$app_version\"" --outfile="$output" "$@"
