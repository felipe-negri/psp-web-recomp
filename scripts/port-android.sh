#!/usr/bin/env bash
# Alvo Android do Recompendium: scripts/port-android.sh <nome> <disco>
# Roda DEPOIS do scripts/port.sh do mesmo <nome>: reusa o C++ gerado (profile/generated/<nome>) e
# games/<nome>/root (EBOOT.BIN, disc/, flash0/). O host Android (profile/host/main.cpp, __ANDROID__) usa
# SDL2 + GLES 3; a casca comum faz o APK. Gera build/android-<nome>/<nome>.apk (disco dentro: só da
# instância do dono). RC_ANDROID_WORK: outro disco para objetos e staging.
set -euo pipefail
source "$(dirname "$0")/common.sh"
name="$1"
game="$ROOT/games/$name/root"
out="$BUILD/android-$name"
aw="${RC_ANDROID_WORK:-$BUILD}/android-work-$name"
NDK="$ANDROID_HOME/ndk/27.1.12297006"
[ -f "$game/EBOOT.BIN" ] && [ -d "$ROOT/profile/generated/$name" ] || { echo "erro: rode scripts/port.sh $name antes" >&2; exit 1; }
shell="$(bash "$ROOT/scripts/android-shell.sh")"

echo "== [1/3] compilando para ARM64 (libmain.so)"
rm -rf "$aw"; mkdir -p "$aw"
cmake -S "$FRAMEWORK" -B "$aw/build" -G Ninja -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_shared \
  -DCMAKE_PROJECT_INCLUDE="$shell/cmake/rc-android.cmake" -DRC_ANDROID_TARGET=pspweb -DRC_SDL2_SOURCE="$shell/sdl2" \
  -DPSPRECOMP_PROFILE=web -DPSPWEB_GAME="$name" "-DPSPWEB_GUEST_PATH=disc0:/PSP_GAME/SYSDIR/EBOOT.BIN" \
  -DPSPRECOMP_BUILD_TESTS=OFF -DPSPRECOMP_GENERATED_OPT_LEVEL="${GEN_OPT:-1}" > "$aw/android.log" 2>&1 \
  || { grep -A5 'CMake Error' "$aw/android.log" >&2; exit 1; }
cmake --build "$aw/build" --target pspweb SDL2 -j "${JOBS:-8}" >> "$aw/android.log" 2>&1 \
  || { grep -m5 -E 'error:|FAILED' "$aw/android.log" >&2; exit 1; }

echo "== [2/3] arquivos do jogo"
st="$aw/stage"; mkdir -p "$st/jni/arm64-v8a" "$st/assets/game/ms0"
llvm="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
"$llvm/bin/llvm-strip" -o "$st/jni/arm64-v8a/libmain.so" "$aw/build/profiles/web/libmain.so"
"$llvm/bin/llvm-strip" -o "$st/jni/arm64-v8a/libSDL2.so" "$aw/build/rc-sdl2/libSDL2.so"
cp "$llvm/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" "$st/jni/arm64-v8a/"
cp "$game/EBOOT.BIN" "$st/assets/game/"
[ -f "$game/disc.lbn" ] && cp "$game/disc.lbn" "$st/assets/game/"
[ -d "$game/flash0" ] && cp -r "$game/flash0" "$st/assets/game/"
cp -rL "$game/disc" "$st/assets/game/disc"   # o publish do hub deixa disc/ como symlink
touch "$st/assets/game/ms0/.keep"

echo "== [3/3] APK"
title="$(python3 -I "$ROOT/scripts/android_title.py" "$game/disc/PSP_GAME/PARAM.SFO" 2>/dev/null || echo "$name")"
bash "$shell/build-apk.sh" --out "$out/$name.apk" --app-id "dev.recompendium.psp.$name" --title "$title" \
  --sdl 2 --sdl-java "$shell/sdl2/android-project/app/src/main/java" --libs "SDL2,main" \
  --jni "$st/jni" --assets "$st/assets" --pad psp --log "$aw/gradle.log"
rm -rf "$aw"
echo "== pronto: $out/$name.apk"
