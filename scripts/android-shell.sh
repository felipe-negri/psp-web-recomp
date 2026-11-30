#!/usr/bin/env bash
# Casca Android comum do Recompendium (lupus-aries/recompendium-android-shell) num commit fixo.
# Imprime o caminho. ANDROID_SHELL=<checkout> usa outro (desenvolvimento).
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
SHELL_COMMIT="${ANDROID_SHELL_COMMIT:-main}"
dir="${ANDROID_SHELL:-$root/tools/android-shell}"
if [ -z "${ANDROID_SHELL:-}" ]; then
  if [ ! -d "$dir/.git" ]; then git clone -q https://github.com/lupus-aries/recompendium-android-shell.git "$dir" >&2; fi
  git -C "$dir" fetch -q origin >&2 || true
  git -C "$dir" -c advice.detachedHead=false checkout -q "$SHELL_COMMIT" >&2 2>/dev/null \
    || git -C "$dir" -c advice.detachedHead=false checkout -q "origin/$SHELL_COMMIT" >&2
fi
bash "$dir/setup.sh" >&2
echo "$dir"
