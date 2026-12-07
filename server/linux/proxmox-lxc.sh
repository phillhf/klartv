#!/usr/bin/env bash
# Klar TV Server auf Proxmox VE: legt einen LXC-Container mit Ubuntu 24.04 an, installiert den Server,
# schaltet automatische Updates ein (System und Klar TV) und startet die Einrichtung.
#
# Auf dem Proxmox-Rechner als root ausführen (Shell im Proxmox-Webinterface oder per SSH/PuTTY):
#   bash -c "$(wget -qO- https://raw.githubusercontent.com/phillhf/klartv/main/server/linux/proxmox-lxc.sh)"
#
# Alle Fragen haben Vorgaben, Enter übernimmt sie. Ohne Fragen (z. B. für Skripte):
#   KLARTV_JA=1 KLARTV_CTID=120 KLARTV_IP=192.168.1.50/24 KLARTV_GW=192.168.1.1 bash proxmox-lxc.sh
set -euo pipefail

REPO=phillhf/klartv
fehler() { echo "Fehler: $*" >&2; exit 1; }
schritt() { echo; echo "== $*"; }

# Gefragt wird am Terminal, auch wenn das Skript über eine Pipe kommt (wget … | bash)
fragen() { [ "${KLARTV_JA:-0}" != 1 ] && { : </dev/tty; } 2>/dev/null; }

# Frage mit Vorgabe; mit KLARTV_JA=1 oder ohne Terminal gilt die Vorgabe
frage() {
  local text=$1 vorgabe=$2 antwort
  if ! fragen; then echo "$vorgabe"; return; fi
  read -r -p "$text [$vorgabe]: " antwort </dev/tty
  echo "${antwort:-$vorgabe}"
}

[ "$(id -u)" -eq 0 ] || fehler "Bitte als root auf dem Proxmox-Rechner starten."
command -v pct >/dev/null && command -v pveam >/dev/null || fehler "Kein Proxmox VE gefunden (pct/pveam fehlen)."
[ "$(dpkg --print-architecture)" = amd64 ] || fehler "Dieses Skript ist für Proxmox auf x86-64 (amd64)."

echo "Klar TV Server für Proxmox – legt einen eigenen Container an und richtet alles ein."

# ---- Werte erfragen -----------------------------------------------------------------------------------
naechste=$(pvesh get /cluster/nextid)
CTID=$(frage "Container-Nummer (CT-ID)" "${KLARTV_CTID:-$naechste}")
pct status "$CTID" >/dev/null 2>&1 && fehler "Container $CTID gibt es schon. Bitte eine freie Nummer wählen."
NAME=$(frage "Rechnername" "${KLARTV_NAME:-klartv}")
CORES=$(frage "CPU-Kerne (2 reichen, 4 bei mehreren Zuschauern mit Bildumwandlung)" "${KLARTV_CORES:-2}")
RAM=$(frage "Arbeitsspeicher in MB" "${KLARTV_RAM:-2048}")
DISK=$(frage "Festplatte in GB" "${KLARTV_DISK:-10}")

# Speicher für Container: der erste, der Container-Festplatten aufnehmen kann (meist local-lvm)
speicher_vorgabe=$(pvesm status -content rootdir 2>/dev/null | awk 'NR>1 && $3=="active" {print $1; exit}')
[ -n "$speicher_vorgabe" ] || fehler "Kein aktiver Speicher für Container gefunden (pvesm status -content rootdir)."
STORAGE=$(frage "Speicher für den Container ($(pvesm status -content rootdir | awk 'NR>1 {printf "%s ", $1}'))" "${KLARTV_STORAGE:-$speicher_vorgabe}")
BRIDGE=$(frage "Netzwerkbrücke" "${KLARTV_BRIDGE:-vmbr0}")
IP=$(frage "IP-Adresse mit Maske (z. B. 192.168.1.50/24) oder dhcp" "${KLARTV_IP:-dhcp}")
GW=""
if [ "$IP" != dhcp ]; then
  [[ "$IP" == */* ]] || fehler "Bitte die IP mit Maske angeben, z. B. 192.168.1.50/24"
  GW=$(frage "Gateway (Router)" "${KLARTV_GW:-$(ip route | awk '/^default/ {print $3; exit}')}")
fi

net="name=eth0,bridge=$BRIDGE,ip=$IP"
[ -n "$GW" ] && net="$net,gw=$GW"

echo
echo "Container $CTID „$NAME“: $CORES Kerne, $RAM MB RAM, $DISK GB auf $STORAGE, Netz $BRIDGE ($IP${GW:+, Gateway $GW})"
ok=$(frage "So anlegen? (j/n)" j)
case "$ok" in [jJyY]*) ;; *) echo "Abgebrochen, nichts angelegt."; exit 0 ;; esac

# ---- Vorlage ------------------------------------------------------------------------------------------
schritt "Vorlage Ubuntu 24.04 holen"
pveam update >/dev/null
vorlage=$(pveam available --section system | awk '{print $2}' | grep -E '^ubuntu-24\.04-standard_.*_amd64\.tar\.(zst|gz)$' | sort -V | tail -1)
[ -n "$vorlage" ] || fehler "Keine Ubuntu-24.04-Vorlage in der Proxmox-Liste gefunden."
vorlagen_speicher=$(pvesm status -content vztmpl 2>/dev/null | awk 'NR>1 && $3=="active" {print $1; exit}')
[ -n "$vorlagen_speicher" ] || fehler "Kein Speicher für Vorlagen (vztmpl) gefunden."
if ! pveam list "$vorlagen_speicher" | grep -q "$vorlage"; then
  pveam download "$vorlagen_speicher" "$vorlage"
fi

# ---- Container ----------------------------------------------------------------------------------------
schritt "Container $CTID anlegen"
# unprivileged + nesting: sicherer Standard, systemd läuft darin sauber; onboot: startet mit Proxmox
pct create "$CTID" "$vorlagen_speicher:vztmpl/$vorlage" \
  --hostname "$NAME" --cores "$CORES" --memory "$RAM" --swap 512 \
  --rootfs "$STORAGE:$DISK" --net0 "$net" \
  --unprivileged 1 --features nesting=1 --onboot 1 \
  --description "Klar TV Server – Weboberfläche auf Port 8095. Befehle im Container: klartv-server hilfe"
pct start "$CTID"

schritt "Auf Netzwerk warten"
for i in $(seq 1 60); do
  if pct exec "$CTID" -- getent hosts github.com >/dev/null 2>&1; then break; fi
  [ "$i" -eq 60 ] && fehler "Container $CTID kommt nicht ins Internet. Netz prüfen (Brücke, IP, Gateway, DNS)."
  sleep 2
done

innen() { pct exec "$CTID" -- env DEBIAN_FRONTEND=noninteractive LC_ALL=C.UTF-8 bash -c "$1"; }

# ---- System ------------------------------------------------------------------------------------------
schritt "System aktualisieren und automatische Sicherheitsupdates einschalten"
innen "apt-get update -q && apt-get -y -q full-upgrade && apt-get install -y -q curl ca-certificates unattended-upgrades"
innen "cat > /etc/apt/apt.conf.d/20auto-upgrades <<'CONF'
APT::Periodic::Update-Package-Lists \"1\";
APT::Periodic::Unattended-Upgrade \"1\";
APT::Periodic::AutocleanInterval \"7\";
CONF
systemctl enable --now unattended-upgrades >/dev/null 2>&1 || true"

# ---- Klar TV Server ----------------------------------------------------------------------------------
schritt "Klar TV Server installieren"
innen "set -e
  url=\$(curl -fsSL https://api.github.com/repos/$REPO/releases/latest | grep -oE 'https://[^\"]+-Linux-Server-amd64\.deb' | head -1)
  [ -n \"\$url\" ] || { echo 'Kein Linux-Server-Paket im neuesten Release gefunden.' >&2; exit 1; }
  echo \"Lade \$url\"
  d=\$(mktemp -d); curl -fL --retry 3 -o \"\$d/klartv-server.deb\" \"\$url\"
  chmod 755 \"\$d\"; chmod 644 \"\$d/klartv-server.deb\"
  apt-get install -y -q \"\$d/klartv-server.deb\" >/dev/null
  rm -rf \"\$d\""
pct exec "$CTID" -- klartv-server auto-update an

# ---- Einrichten --------------------------------------------------------------------------------------
if fragen; then
  schritt "Einrichten: Anmeldung für die Weboberfläche, Port, Anbieter"
  echo "(Passwörter werden verdeckt eingegeben.)"
  pct exec "$CTID" -- klartv-server einrichten </dev/tty || echo "Einrichtung abgebrochen. Später: pct enter $CTID, dann klartv-server einrichten"
fi

schritt "Fertig"
pct exec "$CTID" -- klartv-server info
cat <<TEXT
Auf dem Proxmox-Rechner:
  In den Container wechseln:   pct enter $CTID      (zurück mit: exit)
  Container stoppen/starten:   pct stop $CTID  /  pct start $CTID
  Der Container startet mit Proxmox, Updates laufen nachts von selbst.
TEXT
if [ "$IP" = dhcp ]; then
  echo "Tipp: Im Router für „$NAME“ eine feste Adresse (DHCP-Reservierung) eintragen, dann bleibt die Adresse gleich."
fi
