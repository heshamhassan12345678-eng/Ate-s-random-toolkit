#!/bin/sh
# Adds Image Overlay to your app menu (for your user only, no sudo needed).
# Run it from the unpacked folder:  ./install.sh
set -e
cd "$(dirname "$0")"

BIN="$HOME/.local/bin"
APPS="$HOME/.local/share/applications"
ICONS="$HOME/.local/share/icons/hicolor/512x512/apps"
mkdir -p "$BIN" "$APPS" "$ICONS"

cp ImageOverlay "$BIN/image-overlay"
chmod +x "$BIN/image-overlay"
cp image-overlay.png "$ICONS/image-overlay.png"

cat > "$APPS/image-overlay.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=Image Overlay
Comment=Float an image above other windows as a drawing reference
Exec="$BIN/image-overlay" %f
Icon=image-overlay
Terminal=false
Categories=Graphics;Utility;
MimeType=image/png;image/jpeg;image/webp;image/gif;image/bmp;image/tiff;
EOF

echo "Installed. Open Image Overlay from your app menu, or run: $BIN/image-overlay"
