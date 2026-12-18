#!/system/bin/sh
# Reference entrypoint for a DGR Mobile Loader runtime package.
# Called by the app as:  /system/bin/sh bin/dgr-entry.sh <init|run|stop> [args...]
# See docs/RUNTIME_PACKAGE.md for the full contract and the environment the app provides.
#
# Expected package layout (adapt the variables below to your build):
#   bin/box64                     Box64 built for Android (bionic, arm64)
#   wine/bin/wine, wineserver     x86_64 Wine build (run through Box64)
#   dlls/x64/*.dll                DXVK (d3d11, dxgi, d3d10core) and VKD3D-Proton (d3d12, d3d12core)
#   x86_64-lib/                   x86_64 libraries Wine needs that Box64 does not wrap

set -u
MODE="${1:-}"
[ $# -gt 0 ] && shift

RUNTIME="${DGR_RUNTIME_DIR:?DGR_RUNTIME_DIR not set}"
BOX64="${DGR_BOX64:-$RUNTIME/bin/box64}"
WINE_DIR="${DGR_WINE_DIR:-$RUNTIME/wine}"
WINE="$WINE_DIR/bin/wine"
WINESERVER="$WINE_DIR/bin/wineserver"

export PATH="$RUNTIME/bin:$WINE_DIR/bin:$PATH"
chmod 0755 "$BOX64" "$WINE" "$WINESERVER" 2>/dev/null

log() { echo "[entry] $*"; }

install_dlls() {
  # Copy DXVK / VKD3D-Proton DLLs into the prefix so WINEDLLOVERRIDES=n,b picks them up.
  sys32="$WINEPREFIX/drive_c/windows/system32"
  if [ -d "$RUNTIME/dlls/x64" ] && [ -d "$sys32" ]; then
    for dll in "$RUNTIME"/dlls/x64/*.dll; do
      [ -f "$dll" ] && cp -f "$dll" "$sys32/"
    done
    log "Installed translation DLLs into system32"
  fi
}

case "$MODE" in
  init)
    log "Creating Wine prefix at $WINEPREFIX"
    "$BOX64" "$WINE" wineboot -i || exit $?
    "$BOX64" "$WINESERVER" -w
    install_dlls
    ;;
  run)
    exe="${1:?missing executable}"
    shift
    install_dlls
    log "Starting $exe $*"
    cd "${DGR_GAME_DIR:-$RUNTIME}" || exit 1
    "$BOX64" "$WINE" "$exe" "$@"
    code=$?
    "$BOX64" "$WINESERVER" -w
    exit $code
    ;;
  stop)
    log "Stopping Wine"
    "$BOX64" "$WINESERVER" -k
    ;;
  *)
    echo "usage: dgr-entry.sh <init|run|stop> [args...]" >&2
    exit 2
    ;;
esac
