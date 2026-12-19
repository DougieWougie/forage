![Forage](docs/banner.jpg)

# Forage

A native Android RSS reader with optional [Nextcloud News](https://apps.nextcloud.com/apps/news) sync.
Local-first, no accounts, no tracking.

[<img width="440" alt="googleplay-badge-01-getit width-1440" src="https://github.com/user-attachments/assets/2e46f7c4-6b8c-4402-af7f-3ea60d56472c" />](https://play.google.com/store/apps/details?id=me.dougals.forage)


## Features

- **Feeds:** RSS 2.0, RDF and Atom. OPML import and export. Folders.
- **Suggested feeds:** a bundled, UK-leaning catalogue of technology and Linux feeds (`app/src/main/assets/suggestions.json`), ranked on-device by what you already follow. Nothing is sent anywhere.
- **Search:** the magnifier on any article list searches titles, authors and article text across every feed (up to 200 matches, newest first), with the same swipe actions on the results.
- **Swipe cards:** swipe right to toggle read, left to toggle saved, with haptics and an undo snackbar.
- **Filters:** in Settings, add title filters ("starts with" or "contains", for every feed or just one) to mark matching new articles read as they arrive, so they skip Unread, the badge and the digest. In Nextcloud mode the read state syncs to the server.
- **Mark older as read:** long-press a card to mark every older unread article in the same feed as read, with an undo snackbar.
- **Background refresh:** hourly by default; choose 1, 3, 6 or 12 hours, or off, and optionally Wi-Fi only.
- **New-article digest:** opt in per category in Settings for one quiet notification after a background refresh. It
  shows the count, the categories, the feeds the articles came from and the newest headlines (the newest one leads the collapsed notification); tapping it opens Unread filtered to those
  categories. It stays silent while the app is on screen.
- **Languages:** English, German, French and Spanish, following the system language (per-app language on Android 13+).
- **Tabs:** Unread, Categories, Saved, Settings.
- **Reader:** Serif, Sans or OpenDyslexic (reader only) with adjustable text size. Scripts are off and
  images are fetched by the app, not the page.
- **Saving, three ways:** offline archive of the full article, sync to Nextcloud as a starred item, or
  share through the Android share sheet.
- **Authenticated feeds:** paste a tokenized feed URL, or sign in to a site in a built-in browser; the
  session cookie is kept per domain in private app storage and sent only to that exact host.
- **Two modes:**
  - *Local:* Forage fetches feeds itself.
  - *Nextcloud:* Forage syncs with your Nextcloud News server (API v1-3). Read and saved changes are queued
    offline and sent when you're connected; **Sync now** in Settings pushes immediately and reports what changed.
    Feeds added in local mode are created on the server when you connect.

## Connecting to Nextcloud

1. Install the News app on your Nextcloud server.
2. In Nextcloud, go to Settings → Security → Devices & sessions and create an **app password**.
3. In Forage, open Settings → Connect Nextcloud, enter your server (HTTPS only), username and the app password.

The app password is stored only in the app's private storage (see [ADR 0003](docs/adr/0003-scoped-credentials.md)), not encrypted by the app itself. Your account password is never needed.

## Security

Feeds are untrusted input. Requests go through a guarded HTTP client that refuses private, loopback and
link-local addresses (including after DNS resolution and redirects) unless you turn on *Allow local network*
in Settings. Cleartext HTTP feeds are blocked. Cookies are never sent to other hosts, or with image fetches.

## Building

Requires JDK 17+ and the Android SDK (compileSdk 37). minSdk 26.

```sh
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest    # unit and Robolectric tests
./gradlew :app:bundleRelease        # app/build/outputs/bundle/release/app-release.aab
./gradlew :app:assembleRelease      # release APK
```

### Versioning

Version numbers come from git, so there is nothing to edit. `versionName` is the latest `v*` tag
(`v0.2.0` gives `0.2.0`; commits after it give `0.2.0-5-g1a2b3c4`, and with no tag it is `0.1.0`).
`versionCode` is the commit count, which only grows, as Play requires. To release:

```sh
git tag v0.2.0 && git push origin v0.2.0
./gradlew :app:bundleRelease
```

Build from a full clone: a shallow one undercounts commits and gives a low `versionCode`.

### Release signing

Release builds are signed with an upload key when one is configured, and unsigned otherwise. Create the
keystore once, keep it outside the repository and back it up:

```sh
keytool -genkeypair -v -keystore ~/forage-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
```

Then give Gradle the details, either in `keystore.properties` at the repository root (git-ignored):

```properties
storeFile=/home/you/forage-upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

or as the environment variables `FORAGE_KEYSTORE`, `FORAGE_KEYSTORE_PASSWORD`, `FORAGE_KEY_ALIAS` and
`FORAGE_KEY_PASSWORD`. Enrol in Play App Signing when you create the app in Play Console so this is only
the upload key; Google holds the app signing key.

Install on a connected device with Google's [Android CLI](https://developer.android.com/tools/agents/android-cli):

```sh
android run --apks=app/build/outputs/apk/debug/app-debug.apk
```

## Architecture

Single `app` module, MVVM with a clean-architecture split under `me.dougals.forage`:

| Package | Contents |
| --- | --- |
| `domain` | Models and the interfaces the UI layers depend on (`FeedRepository`, `SettingsRepository`, the credential and session stores, `OpmlExchange`) |
| `data` | Implementations of those interfaces: Room, DataStore, feed parsing, OPML, the Nextcloud client, WorkManager workers, the HTTP security layer |
| `presentation` | ViewModels and UI state |
| `ui` | Jetpack Compose screens and navigation |
| `di` | Hilt modules |

Room is always the source of truth for the UI. A mode-aware repository sends writes to the local or
Nextcloud implementation, and Nextcloud changes go through a pending-change queue flushed by WorkManager.

More detail: [architecture](docs/architecture.md), [Nextcloud sync](docs/sync.md), [security model](docs/security.md)
and [decision records](docs/adr/README.md).

Stack: Kotlin, coroutines and Flow, Compose with Material 3, Hilt, Room, DataStore, OkHttp, Retrofit,
kotlinx-serialization, WorkManager.

The project was built test-first. Tests use JUnit 5, MockK, Turbine, MockWebServer and Robolectric.

## Status

1.0.0. Not yet verified against a wide range of Nextcloud versions. Known gaps: the German, French
and Spanish translations have not had a native-speaker review, and swipe cards snap back without animation.

## License

GPL-3.0-or-later. See [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md) for third-party attributions.
