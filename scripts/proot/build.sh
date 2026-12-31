#!/usr/bin/env bash
# Copyright (C) 2026 Daryan Kamaran Karim
# SPDX-License-Identifier: GPL-3.0-or-later
# Adapted from the Android PRoot build recipe in daryan044/tessera-linux.
# Builds the pinned Termux PRoot and its Android loaders for this app's ARM64 ABI.
set -euo pipefail

PROOT_VERSION=5.1.107.96
PROOT_SHA256=28e0a1275420680ace26bcea811441ecdd7dfabdd62bb451d89dcba15b9934ef
TALLOC_VERSION=2.5.0
TALLOC_SHA256=912afa237510ae542a7733998eb18a12bcda35ab6729c8e2ddb43e8d0ebab007
API=24

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
WORK="$ROOT/build/proot"
JNILIBS="$ROOT/app/src/main/jniLibs"
ABI="${ABI:-arm64-v8a}"
JOBS="${JOBS:-$(getconf _NPROCESSORS_ONLN 2>/dev/null || echo 4)}"
NDK="${ANDROID_NDK_HOME:-${ANDROID_HOME:-}/ndk/${NDK_VERSION:-29.0.14206865}}"

[ -d "$NDK" ] || { echo "NDK not found at '$NDK'; set ANDROID_NDK_HOME" >&2; exit 1; }
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) HOST=windows-x86_64; EXE=.exe; CURL_EXTRA=(--ssl-no-revoke); WINDOWS=1 ;;
  Darwin) HOST=darwin-x86_64; EXE=; CURL_EXTRA=(); WINDOWS=0 ;;
  *) HOST=linux-x86_64; EXE=; CURL_EXTRA=(); WINDOWS=0 ;;
esac
BIN="$NDK/toolchains/llvm/prebuilt/$HOST/bin"
CLANG="$BIN/clang$EXE"
AR="$BIN/llvm-ar$EXE"
NM="$BIN/llvm-nm$EXE"
STRIP="$BIN/llvm-strip$EXE"

native_path() {
  if [ "$WINDOWS" -eq 1 ]; then cygpath -w "$1"; else printf '%s' "$1"; fi
}

native_arg() {
  case "$1" in
    -I/*) printf '%s%s' "-I" "$(native_path "${1#-I}")" ;;
    -isystem/*) printf '%s%s' "-isystem" "$(native_path "${1#-isystem}")" ;;
    /*) native_path "$1" ;;
    *) printf '%s' "$1" ;;
  esac
}

run_native() {
  local tool=$1
  shift
  if [ "$WINDOWS" -eq 1 ]; then
    local args=()
    local arg
    for arg in "$@"; do args+=("$(native_arg "$arg")"); done
    MSYS2_ARG_CONV_EXCL='*' "$tool" "${args[@]}"
  else
    "$tool" "$@"
  fi
}

sha256() {
  if command -v sha256sum >/dev/null; then sha256sum "$1" | cut -d' ' -f1
  else shasum -a 256 "$1" | cut -d' ' -f1; fi
}

fetch() {
  local url=$1 sum=$2 dest=$3 file="$WORK/dl/$(basename "$1")"
  mkdir -p "$WORK/dl"
  [ -f "$file" ] || curl "${CURL_EXTRA[@]}" -fsSL "$url" -o "$file"
  [ "$(sha256 "$file")" = "$sum" ] || { echo "checksum mismatch for $file" >&2; rm -f "$file"; exit 1; }
  if [ ! -d "$dest" ]; then
    mkdir -p "$dest"
    tar -xzf "$file" -C "$dest" --strip-components=1
  fi
}

rm -rf "$WORK/src/proot"
fetch "https://github.com/termux/proot/archive/refs/tags/v$PROOT_VERSION.tar.gz" "$PROOT_SHA256" "$WORK/src/proot"
fetch "https://www.samba.org/ftp/talloc/talloc-$TALLOC_VERSION.tar.gz" "$TALLOC_SHA256" "$WORK/src/talloc"
P="$WORK/src/proot/src"
T="$WORK/src/talloc"
OBJECTS=$(sed -n '/^OBJECTS += /,/^$/p' "$P/GNUmakefile" | grep -oE '[a-z0-9_/.-]+\.o')

arch_macro() {
  "$CLANG" --target="$1" -E -dM -DNO_LIBC_HEADER "$P/arch.h" | awk -v n="$2" '$2 == n { print $3 }'
}

compile() {
  local target=$1; shift
  local flags=()
  while [ "$1" != -- ]; do flags+=("$1"); shift; done
  shift
  local source=$1 output=$2 preprocessed=""
  mkdir -p "$(dirname "$output")"
  if [[ "$source" == *.S ]]; then
    preprocessed="$(dirname "$output")/$(basename "$output" .o)-preprocessed.s"
    run_native "$CLANG" --target="$target" "${flags[@]}" -E -P -x assembler-with-cpp "$source" -o "$preprocessed"
    run_native "$CLANG" -cc1as -triple "$target" -filetype obj "$preprocessed" -o "$output"
    rm -f "$preprocessed"
  elif [[ "$source" == *.s ]]; then
    run_native "$CLANG" -cc1as -triple "$target" -filetype obj "$source" -o "$output"
  else
    run_native "$CLANG" --target="$target" "${flags[@]}" -c "$source" -o "$output"
  fi
}

build_loader() {
  local target=$1 out=$2 dir addr
  dir="$(dirname "$out")/$(basename "$out")-obj"
  addr=$(arch_macro "$target" LOADER_ADDRESS)
  local cflags=(-D_FILE_OFFSET_BITS=64 -D_GNU_SOURCE -I"$P" -O2 -fPIC -ffreestanding $(arch_macro "$target" LOADER_ARCH_CFLAGS))
  compile "$target" "${cflags[@]}" -- "$P/loader/loader.c" "$dir/loader.o"
  compile "$target" "${cflags[@]}" -- "$P/loader/assembly.S" "$dir/assembly.o"
  run_native "$CLANG" --target="$target" -static -nostdlib \
    -Wl,--build-id=none,-Ttext="$addr",--rosegment,-z,noexecstack \
    -o "$out" "$dir/loader.o" "$dir/assembly.o"
}

[ "$ABI" = arm64-v8a ] || { echo "Only arm64-v8a is supported (got $ABI)" >&2; exit 1; }
target=aarch64-linux-android$API
target32=armv7a-linux-androideabi$API
B="$WORK/out/$ABI"
rm -rf "$B"
mkdir -p "$B/include"

cp "$HERE/talloc-config.h" "$B/include/config.h"
compile "$target" -O2 -D_GNU_SOURCE -D__STDC_WANT_LIB_EXT1__=1 -I"$B/include" -I"$T/lib/replace" -I"$T" -w \
  -- "$T/talloc.c" "$B/talloc/talloc.o"
compile "$target" -O2 -- "$HERE/talloc-compat.c" "$B/talloc/compat.o"
run_native "$AR" rcs "$B/libtalloc.a" "$B/talloc/talloc.o" "$B/talloc/compat.o"

{
  echo "#ifndef BUILD_H"
  echo "#define BUILD_H"
  echo "#undef VERSION"
  echo "#define VERSION \"$PROOT_VERSION\""
  for feature in process_vm seccomp_filter; do
    if run_native "$CLANG" --target="$target" -D_GNU_SOURCE -I"$P" "$P/.check_$feature.c" -o "$B/check_$feature" >/dev/null 2>&1; then
      echo "#define HAVE_$(echo "$feature" | tr a-z A-Z)"
    fi
  done
  echo "#endif"
} > "$B/include/build.h"

cflags=(-D_FILE_OFFSET_BITS=64 -D_GNU_SOURCE -I"$B/include" -I"$P" -I"$T" -DARG_MAX=131072 \
  -include string.h '-DPROOT_UNBUNDLE_LOADER="/proot-loader-not-set"' -O2 -Wall -Wno-unused-parameter -Wno-sign-compare)
objs=()
running=0
for object in $OBJECTS; do
  objs+=("$B/obj/$object")
  compile "$target" "${cflags[@]}" -- "$P/${object%.o}.c" "$B/obj/$object" &
  running=$((running + 1))
  if [ "$running" -ge "$JOBS" ]; then wait -n || true; running=$((running - 1)); fi
done
wait || true
for object in "${objs[@]}"; do
  [ -f "$object" ] || { echo "failed to compile ${object#"$B/obj/"}" >&2; exit 1; }
done

build_loader "$target" "$B/loader"
build_loader "$target32" "$B/loader32"
pw=$(run_native "$NM" "$B/loader" | awk '$3 == "pokedata_workaround" { print $1 }')
st=$(run_native "$NM" "$B/loader" | awk '$3 == "_start" { print $1 }')
printf '#include <unistd.h>\nconst ssize_t offset_to_pokedata_workaround=%d;\n' \
  $(( 16#$pw - 16#$st )) > "$B/loader-info.c"
compile "$target" "${cflags[@]}" -- "$B/loader-info.c" "$B/obj/loader/loader-info.o"
objs+=("$B/obj/loader/loader-info.o")

run_native "$CLANG" --target="$target" -static -o "$B/proot" "${objs[@]}" "$B/libtalloc.a" -Wl,-z,noexecstack
mkdir -p "$JNILIBS/$ABI"
run_native "$STRIP" -o "$JNILIBS/$ABI/libproot.so" "$B/proot"
run_native "$STRIP" -o "$JNILIBS/$ABI/libproot-loader.so" "$B/loader"
run_native "$STRIP" -o "$JNILIBS/$ABI/libproot-loader32.so" "$B/loader32"
ls -lh "$JNILIBS/$ABI"
