#!/usr/bin/env bash
# Alvo Linux do Recompendium: scripts/port-linux.sh <nome> <disco>
# Roda DEPOIS do scripts/port.sh do mesmo <nome>: reusa o C++ gerado (profile/generated/<nome>) e
# games/<nome>/root (EBOOT.BIN, disc/, flash0/). Host SDL2 + GLES 3 (o mesmo do Android, PSPWEB_SDL_HOST).
# Gera build/linux-<nome>/<nome>.tar.gz (x86_64 nativo, disco dentro: só da instância do dono).
# RC_LINUX_WORK: outro disco para os objetos.
set -euo pipefail
source "$(dirname "$0")/common.sh"
name="$1"
game="$ROOT/games/$name/root"
out="$BUILD/linux-$name"
lw="${RC_LINUX_WORK:-$BUILD}/linux-work-$name"
[ -f "$game/EBOOT.BIN" ] && [ -d "$ROOT/profile/generated/$name" ] || { echo "erro: rode scripts/port.sh $name antes" >&2; exit 1; }

echo "== [1/2] compilando para x86_64"
rm -rf "$lw"; mkdir -p "$lw"
cmake -S "$FRAMEWORK" -B "$lw/build" -G Ninja -DCMAKE_BUILD_TYPE=Release -DPSPWEB_SDL_HOST=ON \
  -DPSPRECOMP_PROFILE=web -DPSPWEB_GAME="$name" "-DPSPWEB_GUEST_PATH=disc0:/PSP_GAME/SYSDIR/EBOOT.BIN" \
  -DPSPRECOMP_BUILD_TESTS=OFF -DPSPRECOMP_GENERATED_OPT_LEVEL="${GEN_OPT:-1}" > "$lw/linux.log" 2>&1 \
  || { grep -A5 'CMake Error' "$lw/linux.log" >&2; exit 1; }
cmake --build "$lw/build" --target pspweb -j "${JOBS:-$(nproc)}" >> "$lw/linux.log" 2>&1 \
  || { grep -m5 -E 'error:|FAILED' "$lw/linux.log" >&2; exit 1; }

echo "== [2/2] pacote"
p="$out/$name"
rm -rf "$out"; mkdir -p "$p/ms0"
strip -o "$p/pspweb" "$lw/build/profiles/web/pspweb_$name"
cp "$game/EBOOT.BIN" "$p/"
[ -f "$game/disc.lbn" ] && cp "$game/disc.lbn" "$p/"
[ -d "$game/flash0" ] && cp -r "$game/flash0" "$p/"
cp -rL "$game/disc" "$p/disc"   # o publish do hub deixa disc/ como symlink
printf '#!/bin/sh\ncd "$(dirname "$0")" && exec ./pspweb "$@"\n' > "$p/$name"
chmod +x "$p/$name"
tar -C "$out" -czf "$out/$name.tar.gz" "$name"
rm -rf "$lw" "$p"
echo "== pronto: $out/$name.tar.gz"
