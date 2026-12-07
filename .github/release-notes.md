IPTV-Player ohne Werbung und ohne Tracking. Die App enthält keine Sender und keine Inhalte, sie spielt nur ab, was dein eigener Anbieter bereitstellt.

## Welche Datei brauche ich?

| Dein Gerät | Datei |
|---|---|
| 📱 **Handy oder Tablet** | [KlarTV-@V@-Handy-Tablet.apk](https://github.com/phillhf/klartv/releases/download/v@V@/KlarTV-@V@-Handy-Tablet.apk) |
| 📺 **Fernseher, TV-Stick oder TV-Box** (Android TV, Google TV) | [KlarTV-@V@-Fernseher-TV-Stick.apk](https://github.com/phillhf/klartv/releases/download/v@V@/KlarTV-@V@-Fernseher-TV-Stick.apk) |
| 💻 **Windows-PC** (Windows 10 und 11, 64 Bit) | [KlarTV-@V@-Windows-Setup.exe](https://github.com/phillhf/klartv/releases/download/v@V@/KlarTV-@V@-Windows-Setup.exe) |
| 🐧 **Linux-PC** (Debian 12 oder neuer, Ubuntu 22.04 oder neuer, Linux Mint, 64 Bit) | [KlarTV-@V@-Linux.deb](https://github.com/phillhf/klartv/releases/download/v@V@/KlarTV-@V@-Linux.deb) |
| 🌐 **Server für den Browser** (Windows-PC oder -Server zu Hause, dann im Auto, im Büro, überall im Browser schauen) | [KlarTV-@V@-Windows-Server-Setup.exe](https://github.com/phillhf/klartv/releases/download/v@V@/KlarTV-@V@-Windows-Server-Setup.exe) |
| 🌐 **Server für den Browser auf Linux** (PC, Mini-PC, VM, Proxmox; Debian 12+, Ubuntu 22.04+, 64 Bit) | [KlarTV-@V@-Linux-Server-amd64.deb](https://github.com/phillhf/klartv/releases/download/v@V@/KlarTV-@V@-Linux-Server-amd64.deb) |
| 🍓 **Server für den Browser auf Raspberry Pi** (Pi 4 oder 5, Raspberry Pi OS 64 Bit, andere ARM-Rechner) | [KlarTV-@V@-Linux-Server-arm64.deb](https://github.com/phillhf/klartv/releases/download/v@V@/KlarTV-@V@-Linux-Server-arm64.deb) |

**„App nicht installiert“ oder „nicht kompatibel“?** Nimm die jeweils andere der beiden Android-Dateien. Sie enthalten dieselbe App, nur für einen anderen Prozessor: Handy-Tablet ist 64 Bit (arm64-v8a), Fernseher-TV-Stick ist 32 Bit (armeabi-v7a). Manche Fernseher brauchen die 64-Bit-Fassung, manche ältere Handys die 32-Bit-Fassung. Nötig ist Android 8 oder neuer.

**Klar TV Server:** läuft als Windows-Dienst im Hintergrund, auch ohne Anmeldung am PC. Nach der Installation im Heimnetz `http://<PC-Name>:8095` öffnen, Benutzer und Passwort festlegen, Anbieter eintragen oder per QR-Code aus der App übernehmen. Von unterwegs erreichst du ihn über einen eigenen Tunnel (z. B. Cloudflare Tunnel) auf `http://localhost:8095`. Anleitung: [server/README.md](https://github.com/phillhf/klartv/blob/main/server/README.md)

**Klar TV Server unter Linux (auch ohne Bildschirm, komplett im Terminal):** `sudo apt install ./KlarTV-@V@-Linux-Server-amd64.deb` (Raspberry Pi: `…-arm64.deb`), dann `sudo klartv-server einrichten`: Benutzer und Passwort, Port, Anbieter. Der Server läuft als Dienst und startet mit dem Rechner. Nach der Installation zeigt er eine Übersicht mit Adresse, Port und den wichtigsten Befehlen (wieder aufrufen: `sudo klartv-server info`). Updates: `sudo klartv-server update`, oder jede Nacht von selbst mit `sudo klartv-server auto-update an`. **Proxmox:** Ein Befehl in der Proxmox-Shell legt einen fertigen Container an und richtet alles ein, siehe [Anleitung](https://github.com/phillhf/klartv/blob/main/server/README.md#proxmox-ein-befehl-alles-fertig). Alle Befehle: `klartv-server hilfe`.

**Updates unter Windows:** Ab 0.9.0 fragt die Windows-App von selbst, wenn es eine neue Version gibt, und der Server installiert sie nachts zwischen 3 und 5 Uhr, wenn niemand schaut. Beide prüfen vorher die Signatur (Dateien `.sig` und `.vsig`). Die Version 0.9.0 selbst musst du noch einmal von Hand installieren.

**Linux:** Im Terminal `sudo apt install ./KlarTV-@V@-Linux.deb` im Download-Ordner ausführen, das installiert VLC gleich mit. Danach findest du Klar TV im Startmenü. Neue Versionen meldet die App selbst und installiert sie mit einem Klick nach Eingabe deines Passworts.

**Windows warnt vor einem unbekannten Herausgeber?** Das Setup hat kein gekauftes Zertifikat. „Weitere Informationen“ → „Trotzdem ausführen“. Lade es nur von dieser Seite.

Die Dateien mit **NUR-PLAY-STORE** (`.aab`) lassen sich nicht installieren, sie sind zum Hochladen in den Play Store. Das gilt auch für die Auto-Fassung. „Source code“ ist der Quelltext.
