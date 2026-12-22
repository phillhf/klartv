# Privacy policy for the app “Klar TV”

[Deutsch](DATENSCHUTZ.md) · Last updated: 22 December 2026 · Developer: phillhf

Klar TV has no server of its own, no accounts, no ads and no usage analytics.

**Stored on the device:** your provider's credentials, favorites, history, playback positions, TV guide, downloads
and recordings. This data is kept in the app's private storage, is excluded from cloud backup and is removed when
you uninstall the app.

**Backup file:** only if you create one. It contains providers with credentials, favorites, history and settings,
encrypted with your password, and is stored where you save it. It remains after uninstalling until you delete it.

**Windows:** Data is stored in `%LOCALAPPDATA%\Klar TV`. Credentials, favorites and history are encrypted with your
Windows account. Recordings and downloads are stored in `Videos\Klar TV`. Both folders are kept on uninstall unless
you choose otherwise.

**Connections:**

- to your **IPTV provider** and the addresses it supplies (streams, images, TV guide). Many providers use
  unencrypted http; in that case your credentials are not encrypted on the way there either.
- to **TMDB** and **OpenSubtitles** only if you enter your own key. The title of the movie or series is sent;
  for OpenSubtitles only when you tap search. With a TMDB key the app also sends, for better suggestions, the titles
  you recently watched or saved and the name of an actor who often appears in them.
- to **TheIntroDB** and **IntroDB** when you play or download a series episode, so that the intro can be skipped. The series
  number, season, episode and length are sent; as with any connection, the service sees your IP address. Credentials
  are never sent there. To turn this off: Settings → Playback → “Skip intros in series”.
- to **YouTube** only when you tap “Trailer”.
- **Chromecast:** when you open “Cast”, the Google Cast SDK looks for devices on your Wi-Fi. The SDK is made by
  Google and may send technical data of its own to Google. The selected device receives the stream address, which
  contains your credentials for Xtream providers.
- **External player:** the app you choose also receives the stream address.
- **Sync between your own devices:** only when you start it. The two devices connect directly on your own Wi-Fi,
  encrypted with the key from the QR code. Providers with credentials, favorites, history and settings are
  transferred. No server in between.
- **Voice search:** only when you tap the microphone. This opens your device's speech recognition (usually Google's),
  which records your voice and may send the recording to its maker. Klar TV itself has no access to the microphone and
  only receives the recognized text.
- **Network share (SMB) and Klar TV Server:** only to the addresses you enter yourself.

**Permissions:** notifications (downloads and recordings), foreground service (downloads and recordings continue
when the app is closed, “Audio only” continues with the screen off), exact alarms (scheduled recordings), start after reboot (to set scheduled recordings again
and, if enabled, to start Klar TV), display over other apps (only for starting on power-up, only if you enable it),
camera (only to scan the QR code for sync; images are neither stored nor sent), local network (servers on your own
network), TV home screen ("Continue watching" and favorite channels; locked content never appears there). The phone widget shows favorite
channels and the current programme, also without locked content. The app
only accesses files in folders you select yourself.

**Deletion:** You can remove a provider with its favorites and history in the settings. Uninstalling the app deletes
all of its data. The developer holds no data about you.

**Questions:** via [GitHub issues](https://github.com/phillhf/klartv/issues). Please do not post credentials there,
the page is public.
