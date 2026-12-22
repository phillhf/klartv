# Datenschutzerklärung der App „Klar TV“

[English](PRIVACY.md) · Stand: 22. Dezember 2026 · Anbieter: phillhf


Klar TV hat keinen eigenen Server, kein Konto, keine Werbung und keine Auswertung des Nutzungsverhaltens.

**Auf dem Gerät gespeichert:** Zugangsdaten deines Anbieters, Favoriten, Verlauf, Wiedergabepositionen,
Programmführer, Downloads und Aufnahmen. Die Daten liegen im privaten Bereich der App, sind von der
Cloud-Sicherung ausgenommen und verschwinden mit der Deinstallation.

**Sicherung als Datei:** Nur wenn du sie anlegst. Sie enthält Anbieter mit Zugangsdaten, Favoriten, Verlauf und
Einstellungen, verschlüsselt mit deinem Passwort, und liegt dort, wo du sie speicherst. Sie bleibt auch nach der
Deinstallation bestehen, bis du sie löschst.

**Windows:** Die Daten liegen unter `%LOCALAPPDATA%\Klar TV`. Zugangsdaten, Favoriten und Verlauf sind mit deinem
Windows-Konto verschlüsselt. Aufnahmen und Downloads liegen unter `Videos\Klar TV`. Beide Ordner bleiben beim
Deinstallieren erhalten, wenn du nichts anderes wählst.

**Verbindungen:**

- zu deinem **IPTV-Anbieter** und den Adressen, die er nennt (Streams, Bilder, Programmführer). Viele Anbieter
  verwenden unverschlüsseltes http; dann sind auch die Zugangsdaten auf dem Weg dorthin nicht verschlüsselt.
- zu **TMDB** und **OpenSubtitles** nur, wenn du dort einen eigenen Schlüssel einträgst. Übertragen wird der Titel
  des Films oder der Serie; bei OpenSubtitles nur, wenn du die Suche antippst. Mit TMDB-Schlüssel schickt die App
  für bessere Vorschläge außerdem die Titel, die du zuletzt geschaut oder gemerkt hast, und den Namen eines
  Schauspielers, der darin oft vorkommt.
- zu **TheIntroDB** und **IntroDB**, wenn du eine Serienfolge abspielst oder herunterlädst, um das Intro überspringen zu können.
  Übertragen werden Nummer der Serie, Staffel, Folge und Länge; wie bei jeder Verbindung sieht der Dienst deine
  IP-Adresse. Zugangsdaten gehen nicht dorthin. Abschalten: Einstellungen → Wiedergabe → „Intro bei Serien überspringen“.
- zu **YouTube** nur, wenn du auf „Trailer“ tippst.
- **Chromecast:** Beim Öffnen von „Übertragen“ sucht das Google Cast SDK nach Geräten im WLAN. Das SDK stammt von
  Google und kann dabei eigene technische Daten an Google senden. Das ausgewählte Gerät erhält die Adresse des
  Streams, in der bei Xtream-Anbietern die Zugangsdaten stehen.
- **Anderer Player:** Die gewählte App erhält ebenfalls die Adresse des Streams.
- **Abgleich zwischen eigenen Geräten:** Nur wenn du ihn startest. Die beiden Geräte verbinden sich direkt im
  eigenen WLAN, verschlüsselt mit dem Schlüssel aus dem QR-Code. Dabei werden Anbieter mit Zugangsdaten,
  Favoriten, Verlauf und Einstellungen übertragen. Kein Server dazwischen.
- **Sprachsuche:** Nur wenn du auf das Mikrofon tippst. Dann öffnet sich die Spracherkennung deines Geräts (meist
  von Google); sie nimmt auf und kann die Aufnahme an ihren Hersteller senden. Klar TV selbst hat keinen Zugriff auf
  das Mikrofon und bekommt nur den erkannten Text.
- **Netzwerkfreigabe (SMB) und Klar TV Server:** nur zu den Adressen, die du selbst einträgst.

**Berechtigungen:** Benachrichtigungen (Downloads und Aufnahmen), Vordergrunddienst (Downloads und Aufnahmen
laufen bei geschlossener App weiter, „Nur Ton“ bei ausgeschaltetem Bildschirm), genaue Wecker (geplante Aufnahmen), Start nach Neustart (geplante Aufnahmen
neu stellen und, falls eingeschaltet, Klar TV starten), über anderen Apps einblenden (nur für den Autostart beim
Einschalten, nur wenn du ihn einschaltest), Kamera (nur zum Scannen des QR-Codes beim Abgleich; Bilder werden
weder gespeichert noch gesendet), lokales Netzwerk (Server im eigenen Netz), Startbildschirm des Fernsehers
(„Weiterschauen“ und Lieblingssender; gesperrte Inhalte erscheinen dort nicht). Das Widget auf dem Handy zeigt
Lieblingssender und die laufende Sendung, ebenfalls ohne gesperrte Inhalte. Auf Dateien greift die App nur in
Ordnern zu, die du selbst auswählst.

**Löschen:** Einzelne Anbieter lassen sich in den Einstellungen mit Favoriten und Verlauf entfernen. Wer die App
deinstalliert, löscht alle ihre Daten. Der Entwickler besitzt keine Daten über dich.

**Fragen:** über [GitHub Issues](https://github.com/phillhf/klartv/issues). Bitte dort keine Zugangsdaten posten,
die Seite ist öffentlich.
