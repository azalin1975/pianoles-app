#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
preview_dir=$(mktemp -d "${TMPDIR:-/tmp}/pianoles-web.XXXXXX")
watcher=

# Close the watcher and remove only this preview's temporary directory.
cleanup() {
    if [[ -n "$watcher" ]]; then kill "$watcher" 2>/dev/null || true; fi
    rm -rf -- "$preview_dir"
}
trap cleanup EXIT

for asset in "$project_root"/app/src/main/assets/*; do
    ln -s "$asset" "$preview_dir/"
done
"$project_root/scripts/bundle-web.sh" "$preview_dir/app.min.js"
"$project_root/scripts/bundle-web.sh" "$preview_dir/app.min.js" --watch=forever &
watcher=$!
python3 -m http.server "${1:-8000}" --bind 127.0.0.1 --directory "$preview_dir"
