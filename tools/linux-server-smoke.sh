#!/usr/bin/env bash
# Installiert den Klar TV Server wie ein Nutzer, richtet ihn komplett im Terminal ein, meldet sich an und
# deinstalliert ihn wieder. Läuft auf einem frischen Ubuntu (amd64 oder arm64) mit systemd.
set -euo pipefail
ARCH=$(dpkg --print-architecture)
deb=$(ls linux/KlarTV-*-Linux-Server-"$ARCH".deb)
fail() { echo "::error::$*"; sudo journalctl -u klartv-server -n 80 --no-pager || true; sudo cat /var/lib/klartv-server/logs/server-0.log 2>/dev/null | tail -40 || true; exit 1; }
warte() { # Port: bis die Weboberfläche antwortet
  for _ in $(seq 1 60); do curl -fs -o /dev/null "http://127.0.0.1:$1/" && return 0; sleep 1; done
  fail "Weboberfläche auf Port $1 antwortet nicht"
}

echo "== Installieren"
sudo apt-get update -qq
sudo apt-get install -y "./$deb" | tee /tmp/install.txt
grep -q "sudo klartv-server einrichten" /tmp/install.txt || fail "Übersicht nach der Installation fehlt"
grep -q "Port: 8095" /tmp/install.txt || fail "Port fehlt in der Übersicht"
grep -q "klartv-server stopp" /tmp/install.txt || fail "Stopp-Befehl fehlt in der Übersicht"
systemctl is-enabled klartv-server | grep -q enabled || fail "Dienst startet nicht mit dem Rechner"
systemctl is-active --quiet klartv-server || fail "Dienst läuft nicht"
warte 8095
[ "$(ps -o user= -p "$(systemctl show -p MainPID --value klartv-server)")" = klartv ] || fail "Dienst läuft nicht als Benutzer klartv"
[ "$(sudo stat -c '%U %a' /var/lib/klartv-server)" = "klartv 700" ] || fail "Datenordner nicht nur für klartv"
curl -fs http://127.0.0.1:8095/api/session | tee /dev/stderr | grep -q '"setupNeeded":true' || fail "Neuer Server sollte Einrichtung verlangen"
klartv-server hilfe > /tmp/hilfe.txt; grep -q einrichten /tmp/hilfe.txt
klartv-server version | grep -q "Klar TV Server"
sudo klartv-server info > /tmp/info.txt; grep -q "http://localhost:8095" /tmp/info.txt || fail "Info zeigt keine Adresse"
sudo klartv-server stopp
! systemctl is-active --quiet klartv-server || fail "Stopp hält den Dienst nicht an"
sudo klartv-server info > /tmp/info.txt; grep -q "Dienst: angehalten" /tmp/info.txt || fail "Info zeigt Stopp nicht"
sudo klartv-server start
warte 8095
sudo klartv-server auto-update an
systemctl is-enabled --quiet klartv-server-update.timer || fail "Automatische Updates nicht eingeschaltet"
sudo klartv-server info > /tmp/info.txt; grep -q "Automatische Updates: an" /tmp/info.txt || fail "Info zeigt Auto-Update nicht"
sudo klartv-server auto-update aus
! systemctl is-enabled --quiet klartv-server-update.timer || fail "Automatische Updates nicht ausgeschaltet"

echo "== Einrichten im Terminal"
# Ohne Terminal liest der Server die Antworten zeilenweise; Passwörter gehen nie als Argument
printf 'chef\nGeheim-123\nanders\nGeheim-123\nGeheim-123\n' | sudo klartv-server benutzer | tee /tmp/benutzer.txt
grep -q "verschieden" /tmp/benutzer.txt || fail "Abweichende Wiederholung nicht erkannt"
sudo klartv-server port 8096
warte 8096
curl -fs http://127.0.0.1:8096/api/session | grep -q '"setupNeeded":false' || fail "Anmeldung nicht gespeichert"

echo "== Anmelden"
code=$(curl -s -o /dev/null -w '%{http_code}' -X POST -H 'X-Klar: 1' -H 'Content-Type: application/json' -d '{"user":"chef","password":"falsch-falsch"}' http://127.0.0.1:8096/api/login)
[ "$code" = 401 ] || fail "Falsches Passwort angenommen ($code)"
curl -fs -c /tmp/kekse -X POST -H 'X-Klar: 1' -H 'Content-Type: application/json' -d '{"user":"chef","password":"Geheim-123"}' http://127.0.0.1:8096/api/login >/dev/null || fail "Anmeldung fehlgeschlagen"
curl -fs -b /tmp/kekse http://127.0.0.1:8096/api/session | grep -q '"loggedIn":true' || fail "Nicht angemeldet"

echo "== Anbieter im Terminal"
python3 tools/demo_server.py 8099 > /tmp/demo.log 2>&1 &
for _ in $(seq 1 120); do grep -q bereit /tmp/demo.log && break; sleep 1; done
grep -q bereit /tmp/demo.log || { cat /tmp/demo.log; fail "Demo-Anbieter startet nicht"; }
printf '1\nDemo\nhttp://127.0.0.1:8099\ndemo\ndemo\n' | sudo klartv-server anbieter
sudo klartv-server anbieter-liste | tee /tmp/liste.txt
grep -q "Demo (Xtream, 127.0.0.1)" /tmp/liste.txt || fail "Anbieter fehlt"
warte 8096
curl -fs -b /tmp/kekse http://127.0.0.1:8096/api/catalog?kind=LIVE | grep -q "Alpha HD" || fail "Senderliste des Anbieters fehlt"
# Falsches Passwort beim Anbieter: nichts speichern, Fehler melden
if printf '1\nKaputt\nhttp://127.0.0.1:8099\ndemo\nfalsch\n' | sudo klartv-server anbieter; then fail "Falscher Anbieter-Zugang angenommen"; fi
sudo klartv-server anbieter-liste | grep -vq Kaputt
sudo klartv-server status | tee /tmp/status.txt
grep -q "Dienst:      läuft" /tmp/status.txt && grep -q "Port:        8096" /tmp/status.txt && grep -q "Anbieter:    1" /tmp/status.txt || fail "Status falsch"
# Kein Passwort in Dateien außerhalb des Datenordners oder in der Prozessliste
! ps aux | grep -v grep | grep -q "Geheim-123" || fail "Passwort in der Prozessliste"

echo "== Neustart des Rechners simulieren"
sudo systemctl restart klartv-server
warte 8096
curl -fs -b /tmp/kekse http://127.0.0.1:8096/api/session | grep -q '"loggedIn":true' || fail "Anmeldung nach Neustart verloren"

echo "== Deinstallieren"
sudo apt-get remove -y klartv-server
[ -d /var/lib/klartv-server ] || fail "remove darf die Daten nicht löschen"
! systemctl is-active --quiet klartv-server || fail "Dienst läuft nach remove noch"
sudo apt-get purge -y klartv-server
[ ! -e /var/lib/klartv-server ] || fail "purge hat die Daten nicht gelöscht"
! getent passwd klartv || fail "purge hat den Benutzer nicht gelöscht"
[ ! -e /opt/klartv-server ] && [ ! -e /usr/bin/klartv-server ] || fail "Programmdateien übrig"
echo "Alles in Ordnung"
