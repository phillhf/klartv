#!/usr/bin/env bash
# Installiert das .deb wie ein Nutzer und startet die App kurz ohne Bildschirm.
set -euo pipefail
sudo apt-get update -qq
sudo apt-get install -y -qq xvfb > /dev/null
sudo apt-get install -y ./linux/KlarTV-*-Linux.deb
test -x /opt/klartv/bin/KlarTV
ls /usr/lib/x86_64-linux-gnu/libvlc.so.5
# Läuft sie nach 25 Sekunden noch, ist sie gestartet (timeout beendet sie mit 124)
set +e
xvfb-run -a timeout 25 /opt/klartv/bin/KlarTV
code=$?
set -e
echo "Exitcode $code"
cat "$HOME/.local/share/klartv/protokoll.txt"
[ "$code" = 124 ]
grep -q "Start: Klar TV" "$HOME/.local/share/klartv/protokoll.txt"
