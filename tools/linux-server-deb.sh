#!/usr/bin/env bash
# Baut das .deb des Klar TV Servers für die Architektur dieses Rechners (amd64 oder arm64).
# Inhalt: Programm mit eigener Java-Laufzeit unter /opt/klartv-server, Dienst klartv-server, Befehl klartv-server.
# Ergebnis: linux/KlarTV-<Version>-Linux-Server-<arch>.deb
set -euo pipefail
VERSION=$(grep -oP 'versionName = "\K[^"]+' app/build.gradle.kts)
ARCH=$(dpkg --print-architecture)
./gradlew -p server createDistributable
image=server/build/compose/binaries/main/app/KlarTV-Server
[ -x "$image/bin/KlarTV-Server" ] || { echo "Programm fehlt: $image"; exit 1; }

work="${RUNNER_TEMP:-/tmp}/klartv-server-deb"
rm -rf "$work"
mkdir -p "$work/DEBIAN" "$work/opt" "$work/usr/bin" "$work/lib/systemd/system"
cp -a "$image" "$work/opt/klartv-server"
install -m 755 server/linux/klartv-server "$work/usr/bin/klartv-server"
for u in klartv-server.service klartv-server-update.service klartv-server-update.timer; do
  install -m 644 "server/linux/$u" "$work/lib/systemd/system/$u"
done
for s in postinst prerm postrm; do install -m 755 "server/linux/$s" "$work/DEBIAN/$s"; done
size=$(du -sk "$work" | cut -f1)
cat > "$work/DEBIAN/control" <<CONTROL
Package: klartv-server
Version: $VERSION
Architecture: $ARCH
Maintainer: phillhf <181326255+phillhf@users.noreply.github.com>
Installed-Size: $size
Depends: ffmpeg, systemd, passwd, util-linux
Section: video
Priority: optional
Homepage: https://github.com/phillhf/klartv
Description: Klar TV Server - IPTV im Browser
 Zeigt Live-TV, Programmfuehrer, Filme und Serien des eigenen IPTV-Anbieters
 als Webseite. Laeuft als Dienst ohne Bildschirm, Einrichtung im Terminal:
 sudo klartv-server einrichten
CONTROL
mkdir -p linux
out="linux/KlarTV-$VERSION-Linux-Server-$ARCH.deb"
dpkg-deb --root-owner-group -Zxz -b "$work" "$out"
dpkg-deb -I "$out"
ls -la "$out"
