#!/usr/bin/env bash
# Prepara a casca (idempotente): fonte do SDL2 em sdl2/ para os ports em SDL2. Ports em SDL3 trazem o próprio.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
if [ ! -f "$here/sdl2/CMakeLists.txt" ]; then
  rm -rf "$here/sdl2"
  git -c advice.detachedHead=false clone -q --depth 1 -b release-2.30.9 https://github.com/libsdl-org/SDL.git "$here/sdl2"
fi
# ports em SDL3 (Dreamcast...) usam sdl3/
if [ ! -f "$here/sdl3/CMakeLists.txt" ]; then
  rm -rf "$here/sdl3"
  git -c advice.detachedHead=false clone -q --depth 1 -b release-3.2.28 https://github.com/libsdl-org/SDL.git "$here/sdl3" \
    || git -c advice.detachedHead=false clone -q --depth 1 -b release-3.2.0 https://github.com/libsdl-org/SDL.git "$here/sdl3"
fi
