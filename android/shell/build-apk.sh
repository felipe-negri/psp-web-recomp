#!/usr/bin/env bash
# Monta o APK de um port com a casca comum (app/). Uso:
#   build-apk.sh --out <apk> --app-id <id> --title <nome> --sdl 2|3 --sdl-java <android-project/.../java>
#                --libs "SDL2,main" --jni <pasta com arm64-v8a/> --assets <pasta com game/> --pad <layout>
#                [--args "a|b|c"] [--log <arquivo>]
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
args=""; log=/dev/null
while [ $# -gt 0 ]; do
  case "$1" in
    --out) out="$2" ;; --app-id) appid="$2" ;; --title) title="$2" ;; --sdl) sdl="$2" ;;
    --sdl-java) sdljava="$2" ;; --libs) libs="$2" ;; --jni) jni="$2" ;; --assets) assets="$2" ;;
    --pad) pad="$2" ;; --args) args="$2" ;; --log) log="$2" ;;
    *) echo "build-apk: opção desconhecida $1" >&2; exit 2 ;;
  esac
  shift 2
done
# id de pacote: segmentos começam com letra
appid="$(echo "$appid" | tr 'A-Z' 'a-z' | tr -c 'a-z0-9.\n' '_' | sed -E 's/\.([0-9])/.g\1/g')"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
cp -r "$here/settings.gradle" "$here/build.gradle" "$here/gradle.properties" "$here/app" "$tmp/"
echo "sdk.dir=$ANDROID_HOME" > "$tmp/local.properties"
gradle --no-daemon -q -p "$tmp" :app:assembleRelease \
  -PrcAppId="$appid" -PrcTitle="$title" -PrcSdl="$sdl" -PrcSdlJava="$sdljava" -PrcLibs="$libs" \
  -PrcJniLibs="$jni" -PrcAssets="$assets" -PrcPad="$pad" -PrcArgs="$args" -PrcDebug="$([ "${RC_ANDROID_DEBUG:-0}" = 1 ] && echo true || echo false)" > "$log" 2>&1 \
  || { grep -E "error|FAILED|What went wrong" -A3 "$log" | tail -30 >&2; exit 1; }
mkdir -p "$(dirname "$out")"
cp "$tmp/app/build/outputs/apk/release/app-release.apk" "$out"
