# Klar TV im Play Store veröffentlichen

Diese Anleitung führt durch die Play Console. Alles, was Klar TV dafür liefern muss, liegt im Repo oder entsteht in
GitHub Actions. Die Schritte in der Console kann nur der Kontoinhaber machen.

Ein Eintrag im Store deckt **Handy, Tablet und Google TV** ab: Es ist dasselbe App-Bundle. Für **Autos mit Android
Automotive** gibt es ein zweites Bundle (`…-NUR-PLAY-STORE-Auto.aab`), das im selben Eintrag auf einem eigenen
Track für Autos landet.

## 0. Vorher wissen

- **Entwicklerkonto:** einmalig 25 US-Dollar, mit Identitätsprüfung.
- **Privates Konto (nach November 2023 angelegt):** Bevor Google die Produktion freischaltet, muss ein
  **geschlossener Test mit mindestens 12 Testern über 14 Tage am Stück** laufen. Bei einem Organisationskonto
  entfällt das.
- **IPTV-Apps prüft Google streng.** Abgelehnt wird, was nach fremden Inhalten aussieht. Deshalb gilt:
  - keine echten Sender, Logos, Film- oder Serienbilder in Screenshots, Texten oder Grafiken. Die Screenshots aus
    Actions zeigen nur erfundene Sender und erfundene Filme.
  - kein Hinweis auf Anbieter, Playlists oder „gratis Sender“, auch nicht in Rezensionsantworten
  - der Hinweis „enthält keine Inhalte“ steht oben in der Beschreibung
- **Auto:** Video-Apps für Android Automotive prüft Google eigens. Ob Google die App für Autos annimmt, ist nicht
  sicher. Handy und TV hängen davon nicht ab.

## 1. App anlegen

Play Console → **App erstellen**

| Feld | Eintrag |
|---|---|
| App-Name | `Klar TV – IPTV-Player` |
| Standardsprache | Deutsch (Deutschland) – de-DE |
| App oder Spiel | App |
| Kostenlos oder kostenpflichtig | Kostenlos |

Die Paket-ID kommt aus dem ersten Bundle: `io.github.phillhf.iptv`. Sie lässt sich danach nie mehr ändern.

## 2. App-Signatur

Beim ersten Hochladen fragt die Console nach **Play App Signing**: annehmen und den von Google erzeugten
Schlüssel nehmen. Die Bundles aus GitHub Actions sind mit dem **Upload-Schlüssel** unterschrieben
(SHA-256 `1eb4188e33169b217c6363f2468746672315d4df9b8e590666ae9b0027e3c3fd`). Der Schlüssel selbst bleibt im
Ordner `iptv-keys` außerhalb des Repos und kommt nie in die Console, eine Mail oder einen Messenger.

## 3. App-Inhalte (Menü „Richtlinie“ → „App-Inhalte“)

**Datenschutzerklärung:** `https://github.com/phillhf/klartv/blob/main/docs/DATENSCHUTZ.md`

**App-Zugriff:** „Alle oder einige Funktionen sind eingeschränkt“ → Anleitung hinzufügen:

> Name: Test-Playlist
> Klar TV enthält keine Inhalte. Zum Testen: App öffnen → „Anbieter hinzufügen“ → „M3U-Playlist“ →
> Playlist-Adresse: `https://raw.githubusercontent.com/phillhf/klartv/main/store/pruefung/demo.m3u` → Speichern.
> Die Liste enthält nur frei nutzbare Test-Streams (Live-Test von Akamai und Apple, Big Buck Bunny und
> Tears of Steel unter CC BY 3.0). Kein Benutzername, kein Passwort nötig.
> Mehrere Sender, Programmführer, Abgleich und Aufnahmen brauchen einen echten Anbieter und lassen sich damit nicht
> vollständig zeigen.

Englisch dazu, wenn die Console es verlangt:

> Klar TV contains no content. To test: open the app → "Add provider" → "M3U playlist" → Playlist address:
> `https://raw.githubusercontent.com/phillhf/klartv/main/store/pruefung/demo.m3u` → Save. The playlist only
> contains freely usable test streams. No username or password needed.

**Werbung:** Nein, die App enthält keine Werbung.

**Einstufung des Inhalts (IARC-Fragebogen):**

- Kategorie: **Alle anderen App-Typen** (kein Spiel, kein soziales Netzwerk)
- Gewalt, Sexualität, Sprache, Drogen, Glücksspiel: jeweils **Nein**. Die App selbst zeigt nichts davon.
- Nutzer können miteinander kommunizieren oder Inhalte teilen: **Nein**
- Teilt Standort: **Nein**
- Digitale Käufe: **Nein**
- Uneingeschränkter Internetzugang (Webbrowser, Suchmaschine): **Nein**

**Zielgruppe und Inhalte:** Altersgruppe **18 und älter**. Die App ist nicht für Kinder gedacht. Bei
„Könnte die App Kinder ansprechen?“: **Nein**.

**Nachrichten-App:** Nein · **Gesundheit:** Nein · **Finanzfunktionen:** keine · **Behörden-App:** Nein

**Datensicherheit:**

| Frage | Antwort |
|---|---|
| Erhebt oder teilt die App Nutzerdaten? | **Ja** (nur das Google Cast SDK, siehe unten) |
| Werden alle Daten bei der Übertragung verschlüsselt? | **Ja** |
| Können Nutzer das Löschen ihrer Daten beantragen? | Nein. Es gibt kein Konto. Mit dem Deinstallieren sind alle Daten der App weg. |
| Datentyp | **App-Aktivität → App-Interaktionen** |
| Erhoben / geteilt | Erhoben: ja · Geteilt: nein |
| Nur kurz verarbeitet | Nein |
| Pflicht oder freiwillig | Pflicht |
| Zweck | **Analyse** |

Grundlage ist Googles eigene Angabe zum Cast SDK:
<https://developers.google.com/cast/docs/android_sender/data_disclosure>. Zugangsdaten, Favoriten und Verlauf
erhebt Klar TV nicht. Sie bleiben auf dem Gerät und gehen nur an den Anbieter, den der Nutzer selbst einträgt. Beim
Abgleich gehen sie nur direkt an das eigene zweite Gerät.

**Vordergrunddienst (Datensynchronisierung):** Die Console fragt danach, sobald das Bundle hochgeladen ist.

- Funktion: „Downloads und Aufnahmen“
- Beschreibung: *„Lädt Filme und Folgen vom Anbieter des Nutzers herunter und nimmt Live-Sendungen auf, auch wenn
  die App geschlossen ist. Der Nutzer startet jeden Download und jede Aufnahme selbst oder plant sie ein. Eine
  Benachrichtigung zeigt den Fortschritt und lässt sich jederzeit abbrechen.“*
- Video: Google will einen Link zu einem kurzen Bildschirmvideo, etwa als nicht gelistetes YouTube-Video. Darin
  startet man eine Aufnahme der Test-Playlist, schließt die App und zeigt die Benachrichtigung.

**Vordergrunddienst (Medienwiedergabe):** Neu ab der Version mit „Nur Ton“. Solange die Erklärung fehlt, kann Google
den automatischen Upload ablehnen.

- Funktion: „Medienwiedergabe im Hintergrund“
- Beschreibung: *„Der Nutzer schaltet im Player auf ‚Nur Ton‘. Der Ton des Senders läuft dann bei ausgeschaltetem
  Bildschirm oder hinter einer anderen App weiter. Eine Benachrichtigung zeigt, was läuft, und hat Knöpfe für Pause
  und Weiter. Nach zehn Minuten Pause beendet sich der Dienst selbst.“*
- Video: Sender der Test-Playlist öffnen, „Nur Ton“ antippen, zum Startbildschirm wechseln, Benachrichtigung zeigen
  und dort auf Pause tippen.

**Genaue Wecker:** Klar TV nutzt `SCHEDULE_EXACT_ALARM` für geplante Aufnahmen. Das braucht keine Erklärung. Ab
Android 14 schaltet der Nutzer die Erlaubnis selbst frei.

## 4. Store-Eintrag (Menü „Wachsen“ → „Store-Präsenz“ → „Haupteintrag“)

Texte zum Kopieren:

- Deutsch: `store/listing/de-DE/title.txt`, `short_description.txt`, `full_description.txt`
- Englisch: `store/listing/en-US/…` (unter „Übersetzungen verwalten“ → Englisch (USA) hinzufügen)

Grafiken:

| Feld | Datei | Größe |
|---|---|---|
| App-Symbol | `store/icon-512.png` | 512 × 512 |
| Vorstellungsgrafik | `store/feature-1024x500.png` | 1024 × 500 |
| TV-Banner | `store/tv-banner-1280x720.png` | 1280 × 720 |

Screenshots kommen aus GitHub Actions: Lauf „Android Build“ → Artefakt **screenshots** → Ordner `store`.

| Bereich in der Console | Ordner | Größe |
|---|---|---|
| Smartphone | `store/handy` (1–6 hochkant, 7 quer) | 1080 × 1920 / 1920 × 1080 |
| Tablet 7 Zoll und 10 Zoll | `store/tablet` | 1920 × 1200 |
| Android TV | `store/tv` | 1920 × 1080 |
| Android Automotive OS | `store/auto-quer` und `store/auto-hoch` | 1024 × 768 / 800 × 1280 |

Weitere Angaben:

- Kategorie: **Video-Player & -Editoren** · Tags: Video-Player, Fernsehen
- Kontakt-E-Mail: Pflichtfeld, öffentlich sichtbar. Am besten eine eigene Adresse nur für den Store.
- Website: `https://github.com/phillhf/klartv`

## 5. Formfaktoren freischalten (Menü „Test und Release“ → „Erweiterte Einstellungen“ → „Formfaktoren“)

**Android TV:** „Formfaktor hinzufügen“ → Android TV. TV-Screenshots und TV-Banner müssen im Store-Eintrag
stehen. Google prüft dann eigens die Bedienung mit Fernbedienung. Kein eigenes Bundle nötig.

**Android Automotive OS:** „Formfaktor hinzufügen“ → Android Automotive OS → **eigener Track**. Auf diesen Track
kommt nur `KlarTV-…-NUR-PLAY-STORE-Auto.aab`. Die Auto-Screenshots gehören in den Bereich Android Automotive OS des
Store-Eintrags. Den Richtlinien für Auto-Apps zustimmen.

Was die Auto-Fassung dafür mitbringt:

- als Video-App gekennzeichnet (`appCategory="video"`, `<uses name="video"/>`)
- kein festes Hoch- oder Querformat, keine Pflicht für WLAN oder Kamera
- Video und Ton halten an, sobald das Auto losfährt. Weiter geht es erst im Stand per Tippen.
- kein Bild im Bild im Auto

## 6. Hochladen und freigeben

1. **Interner Test:** Release erstellen → `KlarTV-<Version>-NUR-PLAY-STORE.aab` aus dem
   [neuesten GitHub-Release](https://github.com/phillhf/klartv/releases/latest) hochladen → Tester (eigene
   Google-Adresse) eintragen → ausprobieren.
2. **Geschlossener Test:** dasselbe Bundle in den geschlossenen Track übernehmen. Mindestens 12 Tester, die
   14 Tage dabei bleiben (nur bei privatem Konto Pflicht).
3. **Produktion:** Zugang beantragen, Release übernehmen, Länder auswählen, zur Prüfung senden.
4. **Auto:** auf dem Automotive-Track (intern oder geschlossen) das Auto-Bundle hochladen und zur Prüfung senden.

Versionsnummern: GitHub Actions zählt sie bei jedem Release-Lauf hoch, die Auto-Fassung liegt immer über
1.000.000. Jedes neue Release lässt sich also direkt hochladen.

## 7. Nach der Freigabe

- Neue Version: `versionName` in `app/build.gradle.kts` erhöhen, `store/whatsnew/` neu schreiben, Release-Workflow
  starten. Er lädt beide `.aab` selbst hoch, sobald [docs/PLAY-AUTOMATISCH.md](../docs/PLAY-AUTOMATISCH.md) eingerichtet
  ist, sonst von Hand.
- Google ändert die Regeln laufend. Die Console zeigt unter „Richtlinienstatus“, wenn etwas fehlt.
