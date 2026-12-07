# Klar TV Server

Klar TV im Browser: Der Server läuft bei dir zu Hause auf einem Windows-PC, Windows-Server, Linux-Rechner oder Raspberry Pi und zeigt Live-TV, Programmführer, Filme und Serien deines eigenen IPTV-Anbieters als Webseite. Damit schaust du auf Geräten ohne die App, etwa im Browser deines Autos, im Büro oder am Laptop.

```
Browser (Auto, Laptop …) ──https──▶ dein Tunnel (z. B. Cloudflare) ──▶ Klar TV Server zu Hause ──▶ IPTV-Anbieter
```

## Installieren

1. `KlarTV-<Version>-Windows-Server-Setup.exe` aus dem [Release](https://github.com/phillhf/klartv/releases/latest) herunterladen und ausführen. Das Setup braucht Administratorrechte.
2. Den Port bestätigen (Standard **8095**).
3. Das Setup richtet den Windows-Dienst **„Klar TV Server“** ein. Er startet automatisch mit Windows, auch wenn niemand angemeldet ist.
4. Am Ende öffnet sich `http://localhost:8095`. Dort legst du **Benutzername und Passwort** fest (mindestens 8 Zeichen).
5. Unter **Einstellungen** den Anbieter eintragen oder alles aus der Klar-TV-App übernehmen: **„Aus der App übernehmen (QR-Code)“**. In der App wählst du dann Einstellungen → Geräte abgleichen → „Code des anderen Geräts scannen“ → „Stand von hier dorthin senden“.

Die Ersteinrichtung geht aus Sicherheitsgründen nur aus dem eigenen Netz, nicht über den Tunnel.

## Linux (auch Raspberry Pi), komplett im Terminal

Für Debian 12+, Ubuntu 22.04+, Raspberry Pi OS (64 Bit) und Linux Mint. Ein Bildschirm ist nicht nötig, geschaut wird im Browser eines anderen Geräts.

1. Paket aus dem [Release](https://github.com/phillhf/klartv/releases/latest) holen: `KlarTV-<Version>-Linux-Server-amd64.deb` für PC, Mini-PC und VM, `…-arm64.deb` für Raspberry Pi 4/5 und andere ARM-Rechner.
2. Installieren: `sudo apt install ./KlarTV-<Version>-Linux-Server-amd64.deb`. FFmpeg kommt automatisch mit, Java steckt im Paket. Der Dienst **klartv-server** läuft danach unter einem eigenen Benutzer ohne Anmeldung und startet mit dem Rechner.
3. Einrichten: `sudo klartv-server einrichten`. Der Assistent fragt Benutzername und Passwort für die Weboberfläche, den Port (Standard **8095**) und den Anbieter (Xtream oder M3U, wird gleich geprüft). Passwörter werden verdeckt eingegeben und nie als Befehlsargument übergeben.
4. Im Browser `http://<IP-des-Servers>:8095` öffnen. Direkt nach der Installation und nach dem Einrichten zeigt das Terminal eine Übersicht mit Adresse, Port und den wichtigsten Befehlen; wieder aufrufen mit `sudo klartv-server info`.

Der Server ist ein Systemdienst: Er läuft weiter, wenn du das Terminal oder PuTTY schließt, und startet von selbst mit dem Rechner.

| Befehl | Wirkung |
|---|---|
| `sudo klartv-server info` | Übersicht: läuft er, Port, Adressen, wichtigste Befehle |
| `sudo klartv-server einrichten` | Anmeldung, Port, Anbieter und automatische Updates in einem Durchgang |
| `sudo klartv-server benutzer` | Benutzername und Passwort ändern |
| `sudo klartv-server port 8096` | Port ändern, der Dienst startet neu |
| `sudo klartv-server anbieter` | weiteren Anbieter eintragen, er wird aktiv |
| `sudo klartv-server anbieter-liste` | eingetragene Anbieter (ohne Zugangsdaten) |
| `sudo klartv-server status` | Dienst, Version, Port, Einrichtung, Adressen |
| `sudo klartv-server protokoll` | letzte Meldungen |
| `sudo journalctl -u klartv-server -f` | Meldungen live mitlesen, was er gerade tut (Ende mit Strg+C, der Server läuft weiter) |
| `sudo klartv-server start` / `stopp` | Dienst starten / anhalten |
| `sudo klartv-server neustart` | Dienst neu starten |
| `sudo klartv-server update` | neue Version suchen, Signatur prüfen, installieren |
| `sudo klartv-server auto-update an` / `aus` | jede Nacht zwischen 4 und 5 Uhr selbst nach Updates sehen; ohne an/aus: Zustand zeigen |
| `sudo apt remove klartv-server` | deinstallieren, Daten bleiben |
| `sudo apt purge klartv-server` | deinstallieren, Daten und Dienstbenutzer löschen |

Alles Weitere (Programmführer, Abgleich per QR-Code, Kindersicherung) geht wie unter Windows in der Weboberfläche. Daten liegen unter `/var/lib/klartv-server`, nur für den Dienstbenutzer lesbar. Mit aktiver Firewall (ufw) den Port im Heimnetz freigeben, z. B. `sudo ufw allow from 192.168.0.0/16 to any port 8095`.

**Läuft er noch?** `sudo klartv-server status` zeigt Dienst, Version, Port und Einrichtung. Am schnellsten geht es im Browser: Lädt `http://<IP>:8095`, läuft der Server.

**Updates:** Jedes Paket ist signiert, `klartv-server update` installiert nur, wenn die Signatur stimmt. Mit `auto-update an` passiert das jede Nacht von selbst; die Daten bleiben dabei erhalten.

## Proxmox: ein Befehl, alles fertig

Für Proxmox VE (7 oder 8, x86-64) gibt es ein Skript, das alles erledigt: Es legt einen **LXC-Container** mit Ubuntu 24.04 an, installiert den Server, schaltet automatische Updates für System und Klar TV ein und startet die Einrichtung. Eine VM ist nicht nötig, ein Container ist leichter und braucht weniger Arbeitsspeicher.

In der Proxmox-Shell (Webinterface → dein Knoten → **Shell**, oder per SSH/PuTTY als root):

```bash
bash -c "$(wget -qO- https://raw.githubusercontent.com/phillhf/klartv/main/server/linux/proxmox-lxc.sh)"
```

Das Skript fragt nacheinander, Enter übernimmt jeweils die Vorgabe:

| Frage | Vorgabe |
|---|---|
| Container-Nummer | nächste freie |
| Rechnername | `klartv` |
| CPU-Kerne | 2 |
| Arbeitsspeicher | 2048 MB |
| Festplatte | 10 GB |
| Speicher | erster passender, meist `local-lvm` |
| Netzwerkbrücke | `vmbr0` |
| IP-Adresse | `dhcp` (oder fest, z. B. `192.168.1.50/24` plus Gateway) |

Danach läuft die Einrichtung wie oben (Anmeldung, Port, Anbieter), am Ende steht die Übersicht mit der Adresse. Der Container startet mit Proxmox. In den Container wechseln: `pct enter <Nummer>`, dort gelten alle `klartv-server`-Befehle (ohne sudo, du bist root).

**Wie groß?**

| | Minimum | Empfohlen |
|---|---|---|
| CPU | 1 Kern | 2 Kerne |
| RAM | 1 GB | 2 GB |
| Festplatte | 6 GB | 10 GB |

Das Weiterreichen von Sendern kostet kaum Rechenleistung, ebenso das Umwandeln des Tons. Spürbar mehr braucht nur das Umwandeln des Bildes (MPEG-2, bei manchen Browsern H.265). Wenn mehrere gleichzeitig solche Sender schauen, gib dem Container 4 Kerne; das lässt sich in Proxmox jederzeit ändern. Grafikkarte oder besondere CPU-Funktionen sind nicht nötig.

Lieber eine VM? Geht genauso: Ubuntu Server 24.04 oder Debian 12 installieren, gleiche Größe plus etwa 512 MB RAM, dann wie unter „Linux“ oben. Bei DHCP im Router eine feste Adresse für den Container oder die VM reservieren, dann bleibt die Adresse gleich.

## Von unterwegs: Cloudflare Tunnel

1. Im Cloudflare-Dashboard unter **Zero Trust → Networks → Tunnels** einen Tunnel anlegen und `cloudflared` auf dem PC mit dem Server installieren (Cloudflare zeigt den Befehl an).
2. Beim Tunnel einen **Public Hostname** hinzufügen, z. B. `tv.deine-domain.de`, Typ **HTTP**, URL **`localhost:8095`**.
3. Empfohlen: unter **Zero Trust → Access → Applications** für `tv.deine-domain.de` eine Anmeldung per E-Mail-Code vorschalten. Dann sieht ohne diese Anmeldung niemand auch nur die Login-Seite.
4. Im Auto im Browser `https://tv.deine-domain.de` öffnen und anmelden. Die Anmeldung bleibt 30 Tage gespeichert.

Hinweis: Cloudflare erlaubt im kostenlosen Tarif kein Video-Streaming in größerem Umfang. Für gelegentliches Schauen fällt das kaum auf, bei Dauerbetrieb kann Cloudflare den Zugang sperren.

## Was der Server tut

- **Ton und Bild für den Browser:** Browser spielen AC3- und MP2-Ton sowie MPEG-2-Bild nicht ab. Der Server wandelt den Ton mit FFmpeg in AAC um, das braucht kaum Rechenleistung. Das Bild wird nur umgewandelt, wenn der Browser es nicht kann (MPEG-2, bei manchen Browsern H.265). Das kostet spürbar Rechenleistung.
- **Tonspur:** bevorzugt die Sprache aus den Einstellungen (Standard Deutsch), im Player umschaltbar.
- **Eine Verbindung zum Anbieter pro Sitzung:** Beim Umschalten beendet der Server den vorherigen Stream sofort, denn viele Anbieter erlauben nur 1–2 gleichzeitige Verbindungen.
- **Favoriten, Weiterschauen und Verlauf** sind dieselben wie in der App, wenn du per QR-Code abgleichst.
- **Kindersicherung:** Hat die App eine PIN, sind gesperrte Gruppen auch im Browser ausgeblendet, bis du sie mit der PIN entsperrst.

## Sicherheit

- Ohne Anmeldung liefert der Server nichts außer der Login-Seite. Zugangsdaten zum Anbieter und Stream-Adressen gehen nie an den Browser.
- Nach 5 falschen Passwörtern wird die Anmeldung für diesen Besucher gesperrt (1, 2, 4 … Minuten), bei vielen Fehlversuchen insgesamt für alle.
- Passwort ändern meldet alle anderen Geräte ab.
- Daten liegen unter `%ProgramData%\Klar TV Server`, verschlüsselt mit Windows (DPAPI) und nur für Administratoren und das System lesbar.
- Die Firewall-Regel gilt nur für private Netzwerke und Domänennetzwerke, nicht für öffentliche.

## Fehlersuche

- Protokolle: `%ProgramData%\Klar TV Server\logs`
- Dienst neu starten: `Restart-Service KlarTVServer` (PowerShell als Administrator)
- Port ändern: in der Weboberfläche unter Einstellungen → Server. Danach den Tunnel anpassen.
