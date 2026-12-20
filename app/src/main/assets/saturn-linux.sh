#!/system/bin/sh
# Saturn's optional Linux: Alpine Linux run through proot (shipped in the app's native library folder, the
# only place Android lets an app start programs from). Downloaded the first time it's needed, about 4 MB.
#
#   linux                 a shell inside Alpine
#   linux <command…>      run one command there (it sees ~ and your projects at the same paths)
#   apk add <pkg>         install packages (apt/apt-get/pkg install are translated to apk)
#   python3, pip          installed on first use
#   linux remove          delete it all to free the space
#
# Programs that apk or pip install get a command of the same name on PATH (unless Saturn already has one).
# PiRuntime writes this file with the @…@ paths filled in.
N='@NATIVE@'
ROOT='@ROOT@'
SHIMS='@SHIMS@'
SELF='@SELF@'
BIN='@BIN@'
HOMEDIR='@HOME@'
VERSION=3.22.8
URL="https://dl-cdn.alpinelinux.org/alpine/v3.22/releases/aarch64/alpine-minirootfs-$VERSION-aarch64.tar.gz"
SHA=36091efacd083c1cf5a8c837272530bff4fc72db1fbfdef559f52de0d890bca4
TMP="${TMPDIR:-$HOMEDIR/.cache}"
name="${0##*/}"

say() { echo "linux: $*" >&2; }

setup() {
  [ -f "$ROOT/etc/alpine-release" ] && return 0
  mkdir -p "$TMP" "${ROOT%/*}"
  # One download at a time, even when several chats ask at once.
  i=0
  until mkdir "$ROOT.lock" 2>/dev/null; do
    [ -f "$ROOT/etc/alpine-release" ] && return 0
    i=$((i + 1))
    if [ $i -gt 300 ]; then
      # Only break a stale lock: its owner process must be gone (never yank a live extraction).
      owner=$(cat "$ROOT.lock/pid" 2>/dev/null)
      case "$owner" in
        ''|*[!0-9]*) [ $i -gt 330 ] && rm -rf "$ROOT.lock" ;;
        *) kill -0 "$owner" 2>/dev/null || rm -rf "$ROOT.lock" ;;
      esac
      i=0
    fi
    sleep 1
  done
  echo $$ > "$ROOT.lock/pid" 2>/dev/null
  tgz=$(mktemp "$TMP/alpine.XXXXXX.tgz") || { rm -rf "$ROOT.lock"; say "could not make a temporary file"; exit 1; }
  newdir="$ROOT.new.$$"
  trap 'rm -rf "$ROOT.lock" "$newdir" "$tgz"' EXIT INT TERM
  [ -f "$ROOT/etc/alpine-release" ] && { rm -rf "$ROOT.lock" "$tgz"; trap - EXIT INT TERM; return 0; }
  say "setting up Alpine Linux $VERSION (first use, about 4 MB)..."
  curl -fsSL --retry 2 -o "$tgz" "$URL" || { say "download failed (no internet?)"; exit 1; }
  got=$(sha256sum "$tgz" | cut -d' ' -f1)
  [ "$got" = "$SHA" ] || { say "download is damaged (checksum mismatch); try again"; exit 1; }
  # Clean up stale/partial trees, but never the staging directory we just made.
  for d in "$ROOT.new" "$ROOT.new".*; do
    [ "$d" = "$newdir" ] && continue
    rm -rf "$d"
  done
  mkdir -p "$newdir"
  tar xzf "$tgz" -C "$newdir" 2>/dev/null || { say "could not unpack Alpine"; exit 1; }
  printf 'nameserver 1.1.1.1\nnameserver 8.8.8.8\n' > "$newdir/etc/resolv.conf"
  rm -rf "$ROOT"
  mv "$newdir" "$ROOT"
  rm -rf "$ROOT.lock" "$tgz"; trap - EXIT INT TERM
  say "ready. Install programs with: apk add <package>"
}

# Runs a command inside Alpine. ~, the projects and shared storage are at the same paths as outside.
run() {
  case "$PWD" in "$HOMEDIR"|"$HOMEDIR"/*|/storage/*) wd="$PWD" ;; *) wd="$HOMEDIR" ;; esac
  # Only plain numbers: these are passed as env assignments, so no spaces or extra words.
  cols=""; lines=""
  case "${COLUMNS:-}" in ''|*[!0-9]*) ;; *) cols="$COLUMNS" ;; esac
  case "${LINES:-}" in ''|*[!0-9]*) ;; *) lines="$LINES" ;; esac
  (
    unset LD_PRELOAD
    export LD_LIBRARY_PATH="$N" PROOT_LOADER="$N/libx_proot_loader.so" PROOT_TMP_DIR="$TMP"
    if [ -n "$cols" ]; then set -- COLUMNS="$cols" "$@"; fi
    if [ -n "$lines" ]; then set -- LINES="$lines" "$@"; fi
    exec "$N/libx_proot.so" -0 -r "$ROOT" --link2symlink --kill-on-exit \
      -b /dev -b /proc -b /sys -b /storage -b "$HOMEDIR" -b "$TMP:/tmp" -w "$wd" \
      /usr/bin/env -i HOME="$HOMEDIR" TERM="${TERM:-xterm-256color}" LANG=C.UTF-8 USER=root SHELL=/bin/sh \
        TMPDIR=/tmp PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
        PIP_BREAK_SYSTEM_PACKAGES=1 PIP_ROOT_USER_ACTION=ignore PIP_DISABLE_PIP_VERSION_CHECK=1 \
        "$@"
  )
}

# A command on Saturn's PATH for every program in Alpine that Saturn doesn't already have.
shims() {
  mkdir -p "$SHIMS"
  for d in usr/local/bin usr/bin usr/sbin bin sbin; do
    for f in "$ROOT/$d"/*; do
      n="${f##*/}"
      [ -e "$SHIMS/$n" ] || [ -L "$SHIMS/$n" ] && continue
      [ -e "$BIN/$n" ] || [ -e "/system/bin/$n" ] || [ "$n" = '*' ] && continue
      ln -s "$SELF" "$SHIMS/$n"
    done
  done
  # Drop commands whose program is gone.
  for s in "$SHIMS"/*; do
    n="${s##*/}"; [ "$n" = '*' ] && continue
    for d in usr/local/bin usr/bin usr/sbin bin sbin; do
      [ -e "$ROOT/$d/$n" ] || [ -L "$ROOT/$d/$n" ] && continue 2
    done
    rm -f "$s"
  done
}

# Runs and keeps the exit code, then refreshes the commands.
run_and_shim() { run "$@"; rc=$?; shims; return $rc; }

usage() {
  sed -n '2,13p' "$SELF" | sed 's/^# \{0,1\}//'
}

case "$name" in
  linux)
    case "$1" in
      "") setup; run /bin/sh -l; shims ;;
      help|-h|--help) usage ;;
      remove)
        rm -rf "$ROOT" "$ROOT.new" "$ROOT.lock" "$SHIMS"; say "removed. It comes back the next time something needs it." ;;
      *) setup; run_and_shim "$@" ;;
    esac ;;
  apk) setup; run_and_shim apk "$@" ;;
  apt|apt-get|pkg)
    # Saturn's Linux is Alpine: translate the usual Debian/Termux commands to apk.
    sub="$1"; [ $# -gt 0 ] && shift
    case "$sub" in
      install|add) cmd="add" ;;
      remove|purge|uninstall|autoremove) cmd="del" ;;
      update) cmd="update" ;;
      upgrade|dist-upgrade|full-upgrade) cmd="upgrade" ;;
      search) cmd="search" ;;
      list) cmd="list" ;;
      show|info) cmd="info" ;;
      *) say "Saturn's Linux is Alpine; use apk (e.g. apk add <package>, apk search <name>)"; exit 1 ;;
    esac
    # Translate package names one argument at a time, preserving each as its own word.
    n=$#
    while [ "$n" -gt 0 ]; do
      a="$1"; shift; n=$((n - 1))
      case "$a" in
        -y|--yes|-q|--quiet|--no-install-recommends|--assume-yes) ;;
        build-essential) set -- "$@" build-base ;;
        python3-pip|python-pip) set -- "$@" py3-pip ;;
        python3-venv|python3-dev|python-is-python3) set -- "$@" python3 ;;
        -*) say "unsupported option: $a"; exit 1 ;;
        *) set -- "$@" "$a" ;;
      esac
    done
    say "Saturn uses Alpine Linux: apk $cmd $*"
    setup
    # One argument per package, with "--" so a package name can never be read as an apk flag.
    run_and_shim apk "$cmd" -- "$@" ;;
  python|python3|pip|pip3)
    setup
    if [ ! -e "$ROOT/usr/bin/python3" ]; then
      say "installing Python (first use)..."
      run apk add -q python3 py3-pip >&2 || exit 1
      shims
    fi
    case "$name" in
      python|python3) run python3 "$@" ;;
      *) run_and_shim python3 -m pip "$@" ;;
    esac ;;
  *) setup; run "$name" "$@" ;;
esac
