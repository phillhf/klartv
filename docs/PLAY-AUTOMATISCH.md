# Automatisch in den Play Store

Der Release-Lauf (`.github/workflows/release.yml`) lädt jede Version nach dem GitHub-Release selbst bei Google Play hoch
und gibt sie frei. Google prüft sie danach wie immer. Den Versionshinweis nimmt er aus `store/whatsnew/`
(Deutsch und Englisch, je höchstens 500 Zeichen).

| Fassung | Track | Ändern mit der Repo-Variable |
|---|---|---|
| Handy, Tablet, TV | `alpha` (geschlossener Test) | `PLAY_TRACK` |
| Auto | `automotive:auto-test` (geschlossener Test) | `PLAY_TRACK_CAR` |

Beide müssen von derselben Art sein: Google lässt ein Konto nicht zugleich am internen und am geschlossenen Test
teilnehmen. Sonst meldet der Play Store im Auto „nicht mehr mit deinem Gerät kompatibel“.

Sobald Google die Produktion freigeschaltet hat: `gh variable set PLAY_TRACK -R phillhf/klartv --body production`

## Ohne Schlüsseldatei

Es gibt keinen Dienstkonto-Schlüssel, der irgendwo liegt oder abläuft. GitHub weist sich bei Google mit einem
kurzlebigen Ausweis aus (Workload Identity Federation). Google lässt nur dieses Repo und nur den Zweig `main` herein.
In GitHub stehen nur zwei Variablen, keine Geheimnisse: `GCP_WIF_PROVIDER` und `GCP_SERVICE_ACCOUNT`. Fehlen sie, liegt
das Release wie bisher nur auf GitHub.

## Einmalige Einrichtung

### 1. Google Cloud

<https://shell.cloud.google.com> öffnen, mit dem Play-Konto angemeldet, und das hier einfügen:

```bash
(
set -e
PROJECT=klartv-play-$RANDOM
gcloud projects create "$PROJECT" --name="Klar TV Play"
gcloud config set project "$PROJECT"
gcloud services enable androidpublisher.googleapis.com iam.googleapis.com iamcredentials.googleapis.com sts.googleapis.com
gcloud iam service-accounts create play-upload --display-name="Klar TV Play-Upload"
SA="play-upload@$PROJECT.iam.gserviceaccount.com"
gcloud iam workload-identity-pools create github --location=global --display-name="GitHub"
gcloud iam workload-identity-pools providers create-oidc klartv --location=global \
  --workload-identity-pool=github --display-name="phillhf/klartv" \
  --issuer-uri="https://token.actions.githubusercontent.com" \
  --attribute-mapping="google.subject=assertion.sub,attribute.repository_id=assertion.repository_id,attribute.ref=assertion.ref" \
  --attribute-condition="assertion.repository_id=='1466917712' && assertion.ref=='refs/heads/main'"
NUM=$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')
gcloud iam service-accounts add-iam-policy-binding "$SA" --role=roles/iam.workloadIdentityUser \
  --member="principalSet://iam.googleapis.com/projects/$NUM/locations/global/workloadIdentityPools/github/attribute.repository_id/1466917712"
echo
echo "GCP_WIF_PROVIDER=projects/$NUM/locations/global/workloadIdentityPools/github/providers/klartv"
echo "GCP_SERVICE_ACCOUNT=$SA"
)
```

Eingerichtet am 22.12.2026: Projekt `klartv-play-41873`. Hängt der Browser beim Einfügen, die Befehle einzeln eingeben.

`1466917712` ist die feste Nummer des Repos phillhf/klartv. Die beiden Zeilen am Ende sind nicht geheim.

### 2. Play Console

Nutzer und Berechtigungen → „Neue Nutzer einladen“ → E-Mail = `GCP_SERVICE_ACCOUNT` → App-Berechtigungen → nur
„Klar TV – IPTV-Player“ hinzufügen, mit dem Recht
**Apps in Test-Tracks veröffentlichen**. Mehr braucht es nicht. Erst für `PLAY_TRACK=production` kommt
„Produktionsversionen veröffentlichen …“ dazu.

Das Dienstkonto muss die Einladung nicht annehmen.

### 3. GitHub

```bash
gh variable set GCP_WIF_PROVIDER -R phillhf/klartv --body "<Wert aus Schritt 1>"
gh variable set GCP_SERVICE_ACCOUNT -R phillhf/klartv --body "<Wert aus Schritt 1>"
```

## Bei jedem Release

1. `versionName` in `app/build.gradle.kts` erhöhen und beide Dateien in `store/whatsnew/` neu schreiben.
2. Push auf `main`, dann den Release-Lauf starten.

## Wenn es klemmt

- „The caller does not have permission“: Schritt 2 fehlt, oder die Rechte gelten noch nicht. Bei einem neuen
  Dienstkonto dauert das manchmal bis zu einem Tag. Danach nur den Job `play` neu starten
  (`gh run rerun <Lauf> --failed`).
- „Permission denied on resource“ bei der Anmeldung: Bedingung aus Schritt 1 passt nicht oder der Lauf kam nicht von `main`.
- „Version code … has already been used“: Die Nummer ist schon hochgeladen. `versionName` erhöhen und neu starten.
