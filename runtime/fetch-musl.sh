#!/bin/bash
# Fetches musl's loader (which is also its libc) and libgcc_s from Alpine Linux, checks their hashes, and
# puts them in jniLibs so Saturn can run Linux musl programs that npm packages download (see piexec.c).
# musl: MIT. libgcc: GPL-3.0 with the GCC Runtime Library Exception.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="$HERE/../app/src/main/jniLibs/arm64-v8a"
B=https://dl-cdn.alpinelinux.org/alpine/v3.22/main/aarch64
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
get() { # file, sha256 of the .apk archive, expected sha256 of the file inside, path inside the apk, output name
  local apk="$T/$1"
  curl -fsSL -o "$apk" "$B/$1"
  # Verify the downloaded archive itself before any of it is unpacked.
  echo "$2  $apk" | sha256sum -c --quiet
  rm -rf "$T/x"; mkdir -p "$T/x"
  tar xzf "$apk" --no-same-owner --no-same-permissions -C "$T/x" 2>/dev/null
  echo "$3  $T/x/$4" | sha256sum -c --quiet
  mkdir -p "$OUT"; install -m 755 "$T/x/$4" "$OUT/$5"; echo "$5 <- $1/$4"
}
get musl-1.2.5-r13.apk d616c430bcbe0bf452b7f6ea2669f2cad14e85644a7599f4f495115d021742ef 42fb025bc758b76e60e7b3b0fcdcfab93b6ba1694b363244c2e8e6f51847e28c lib/ld-musl-aarch64.so.1 libx_ldmusl.so
get libgcc-14.2.0-r6.apk ba1835eec3ad8a120efd3d5020e561d53553a0513763a08f509e3ce6d4baa9ca 2d945d6ce360769b41fbffc652c2440014bbd69416f13fe206fbac19d32c9431 usr/lib/libgcc_s.so.1 libx_musl_gcc_s.so
