#!/usr/bin/env bash
# Baut das .deb der Linux-App und trägt libVLC als Abhängigkeit nach (jpackage kennt nur fest gelinkte Bibliotheken).
# Ergebnis: linux/KlarTV-<Version>-Linux.deb
set -euo pipefail
VERSION=$(grep -oP 'versionName = "\K[^"]+' app/build.gradle.kts)
./gradlew -p desktop packageDeb
deb=$(ls desktop/build/compose/binaries/main/deb/*.deb | head -1)
work="${RUNNER_TEMP:-/tmp}/klartv-deb"
rm -rf "$work"
dpkg-deb -R "$deb" "$work"
control="$work/DEBIAN/control"
if grep -q '^Depends:' "$control"; then
  sed -i -E 's/^(Depends: .*)$/\1, libvlc5, vlc-plugin-base/' "$control"
else
  sed -i '/^Description:/i Depends: libvlc5, vlc-plugin-base' "$control"
fi
# Menüeintrag: Fehlt der Systemordner (z. B. auf Servern), darf die Installation trotzdem nicht scheitern
for script in postinst prerm; do
  if [ -f "$work/DEBIAN/$script" ]; then
    sed -i -E 's/^([[:space:]]*xdg-(desktop-menu|icon-resource|mime)[^|]*)$/\1 || true/' "$work/DEBIAN/$script"
  fi
done
grep -n "xdg-" "$work/DEBIAN/postinst" || true
mkdir -p linux
dpkg-deb --root-owner-group -b "$work" "linux/KlarTV-$VERSION-Linux.deb"
dpkg-deb -I "linux/KlarTV-$VERSION-Linux.deb"
