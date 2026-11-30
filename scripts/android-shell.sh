#!/usr/bin/env bash
# Casca Android comum do Recompendium, copiada em android/shell (mesma em todos os forks; fonte:
# ~/projetos/recompendium-android-shell). Imprime o caminho. ANDROID_SHELL=<checkout> usa outra (desenvolvimento).
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
dir="${ANDROID_SHELL:-$root/android/shell}"
bash "$dir/setup.sh" >&2
echo "$dir"
