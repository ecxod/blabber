# <img src="art/logo_android.png" alt="" width="28"> Blabber

This repository is a privacy-focused fork of [kriztan/blabber.im](https://codeberg.org/kriztan/blabber.im), an Android XMPP client based on [Conversations](https://github.com/siacs/Conversations).

## Fork changes

- Android application ID: `de.xmpp.blabber`
- Java/Android namespace: `de.xmpp.blabber`; upgrade compatibility is documented in
  [docs/namespace-migration.md](docs/namespace-migration.md)
- Minimum supported Android version: Android 6.0 (API 23) for direct downloads;
  internal Play test builds use Android 7.0 (API 24)
- New-account registration is limited to `xmpp.de`
- Existing XMPP accounts from any server can be added and used
- Contact/group invitation links use `https://xmpp.de/i/…` and `/j/…`;
  the website publishes the Play signing certificate in `/.well-known/assetlinks.json`
- Location sharing, map display, location permissions, and automatic map-preview requests are removed
- Sentry error reporting is optional and disabled by default
- No Sentry DSN is built into the app; users may enter their own HTTPS DSN in Settings
- Legacy provider-specific service references are removed

## Call permission checks

Startup and Settings show missing notification, microphone, camera and call-screen
access, with direct Android permission/settings actions. Denial leaves a visible
warning. See [docs/call-permissions.md](docs/call-permissions.md).

## Crypto preview 3.1.17

Direct text chats can select OpenPGP/OX (XEP-0373/0374) with OpenKeychain or OTRv2/v3
with fingerprint/SMP verification (XEP-0364/0378). These modes currently support
direct text; OTR keeps text only in the live conversation rather than the local
history. Setup, provider requirements, scope and validation are documented in
[docs/crypto-interop.md](docs/crypto-interop.md).

Use `-PcryptoPreview=true assembleGitDebug` for the separately installable
**Blabber Crypto Preview** app. Production builds retain `de.xmpp.blabber`.

## Build

The Git debug variant can be built with:

```bash
./gradlew clean assembleGitDebug lintGitDebug
```

The APK is written below `build/outputs/apk/git/debug/`. The OTR bridge additionally
requires Go 1.27.5 and Android NDK 28.2.13676358; set `BLABBER_GO_BIN` if Go is not
on PATH. Gradle builds the native library directly from its pinned sources.

For Google Play tests and production without Firebase push, build the Git variant
as an Android App Bundle with Java 21 (required by the Android 16 unit tests):

```bash
./gradlew -PplayInternalTest=true -PplayScopedStorage=true bundleGitRelease
./gradlew -PplayScopedStorage=true testGitDebugUnitTest lintGitDebug
```

The bundle is written below `build/outputs/bundle/gitRelease/`. Sign it with the
deployment keystore before uploading. `playInternalTest` raises the minimum SDK to
API 24 to satisfy the enabled Play automatic protection requirement; builds
without that property retain API 23. `playScopedStorage` uses app-owned media
storage and Android document pickers, removes all-files access, and routes app
updates through Google Play. Existing shared media can be copied into the new
folder from Settings; original files are preserved. Direct-download Git builds
keep their existing storage behavior. All variants compile and target API 36.
Release builds always run R8 and produce `build/outputs/mapping/gitRelease/mapping.txt`,
also embedded in the bundle for Play crash reports. Native symbol extraction is
enabled at `SYMBOL_TABLE` level; the prebuilt WebRTC, Conscrypt and GIF libraries
already have their private symbols stripped, so complete native crash symbols
require matching unstripped files from their vendors. An accepted upload alone
does not confirm publication or tester access.

The Android 16 migration adds notification consent, explicit receiver and
foreground-service types, and system bar/keyboard insets. The non-Firebase Git
variant retains its existing all-files-access requirement on Android 11 and newer.

## Privacy

The app does not request Android location permissions and has no UI for sending or opening locations. A received `geo:` URI is treated as ordinary message text.

Sentry remains inactive until the user explicitly saves a valid HTTPS DSN in Settings. Clearing the field disables it again. The app does not ship with a predefined DSN.

## Source and issues

Google Play graphics and the pending current Android screenshot checklist are
documented in [art/google-play/README.md](art/google-play/README.md).

- Fork repository: [github.com/ecxod/blabber](https://github.com/ecxod/blabber)
- Issue tracker: [github.com/ecxod/blabber/issues](https://github.com/ecxod/blabber/issues)
- Upstream project: [codeberg.org/kriztan/blabber.im](https://codeberg.org/kriztan/blabber.im)
- Technical legacy identifiers: [BRANDING-MIGRATION.md](BRANDING-MIGRATION.md)

## License

See [LICENSE](LICENSE).

## GitHub APK updates

Direct-download builds provide **Update app** on the welcome screen and in Settings.
Android asks for confirmation before installing the matching signed GitHub APK.
Distribution selection, verification and the obsi publication workflow are described
in [docs/github-updates.md](docs/github-updates.md).

## About

Development history and GPL information are plain text, without donation or web
links. The privacy policy is available separately in Settings. See [docs/about.md](docs/about.md).
