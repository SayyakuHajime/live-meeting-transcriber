#!/usr/bin/env bash
# Build dist/LiveMeetingTranscriber-<version>-x86_64.AppImage
#
# Bundles: a relocatable CPython 3.12, the app's pure runtime dependencies (no PyTorch), the app, and the
# native floating-window binary. It does NOT bundle the ~1 GB NeMo-Speech.cpp runtime or the models:
# the app downloads those on first run (see src/lmt/engine.py).
#
# Needs: uv, cargo, curl. Run from anywhere.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DIST="$ROOT/dist"
APPDIR="$DIST/AppDir"
VERSION="$(grep -m1 '^version' "$ROOT/pyproject.toml" | cut -d'"' -f2)"
OUT="$DIST/LiveMeetingTranscriber-$VERSION-x86_64.AppImage"

echo "==> native window"
(cd "$ROOT/overlay" && cargo build --release)

echo "==> AppDir"
rm -rf "$APPDIR"
mkdir -p "$APPDIR/usr/bin" "$APPDIR/usr/lib/lmt-site"
cp "$ROOT/overlay/target/release/lmt-overlay" "$APPDIR/usr/bin/"

echo "==> bundled Python 3.12"
PY="$(uv python find 3.12)"
PYHOME="$(dirname "$(dirname "$(readlink -f "$PY")")")"
cp -a "$PYHOME" "$APPDIR/usr/python"
rm -rf "$APPDIR/usr/python/lib/python3.12/test" "$APPDIR/usr/python/lib/python3.12/idlelib" \
       "$APPDIR/usr/python/lib/python3.12/tkinter" "$APPDIR/usr/python/lib/python3.12/turtledemo" \
       "$APPDIR/usr/python/lib/python3.12/ensurepip" "$APPDIR/usr/python/lib/python3.12/site-packages"
mkdir -p "$APPDIR/usr/python/lib/python3.12/site-packages"

echo "==> runtime dependencies"
(cd "$ROOT" && uv export --no-dev --no-emit-project --frozen --no-hashes -o "$DIST/requirements.txt" >/dev/null)
uv pip install --quiet --python "$APPDIR/usr/python/bin/python3" --target "$APPDIR/usr/lib/lmt-site" -r "$DIST/requirements.txt"
cp -a "$ROOT/src/lmt" "$APPDIR/usr/lib/lmt-site/lmt"
find "$APPDIR" -name '__pycache__' -type d -prune -exec rm -rf {} +

echo "==> metadata"
cp "$ROOT/packaging/AppRun" "$APPDIR/AppRun"
cp "$ROOT/packaging/lmt.desktop" "$APPDIR/lmt.desktop"
cp "$ROOT/packaging/icon.png" "$APPDIR/lmt.png"
cp "$ROOT/packaging/icon.png" "$APPDIR/.DirIcon"
chmod +x "$APPDIR/AppRun"

echo "==> appimagetool"
TOOL="$DIST/appimagetool"
if [ ! -x "$TOOL" ]; then
  curl -fL --retry 3 -o "$TOOL" "https://github.com/AppImage/appimagetool/releases/download/continuous/appimagetool-x86_64.AppImage"
  chmod +x "$TOOL"
fi
ARCH=x86_64 APPIMAGE_EXTRACT_AND_RUN=1 "$TOOL" --no-appstream "$APPDIR" "$OUT"
echo
ls -lh "$OUT"
