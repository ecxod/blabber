# GitHub APK updates

Git builds expose **Update app** on the welcome screen and as the first Settings
entry. They select APKs from `ecxod/blabber`, show version and download size,
download through Android DownloadManager and open Android's installation dialog.
The user confirms installation. API 26+ users may first need to allow Blabber to
install app updates in Android settings. No Google Play Services are required.

Normal Blabber and Crypto Preview select separate assets. Stable builds default
to stable releases; release candidates include prereleases by default. The normal
Git UI allows changing that choice. Crypto Preview follows its own preview APKs.
AABs, unsigned/test builds and APKs for the other distribution are not offered.
Downloads can resume after leaving the screen or restarting the process.

Before installation the completed download is copied into private app cache.
Checks cover release size and GitHub SHA-256 when provided, application ID,
monotonic Android version code, matching release version, Git-distribution
metadata, supported Android/ABI and the installed signing identity (including
Android-verified forward rotation history). The installer receives a read-only
content URI and performs Android's own installation/signature checks. There is
no install-without-confirmation flag or signature-error override.

Store builds omit the APK-install permission and retain Play update delivery.
When Tor or I2P is configured, release checks use the configured proxy and APK
download opens in the browser instead of starting a direct DownloadManager job.

## Publishing from obsi

Use the agreed SSH build environment, Java 21, the existing SDK/NDK and pinned Go
toolchain. The build helper reads signing material locally on the build host:

```sh
tools/build-github-apk.sh git
tools/build-github-apk.sh crypto
```

Configure the release keystore/password file through the `BLABBER_RELEASE_*`
variables if the build host's existing configuration is elsewhere. Crypto mode
uses the local development keystore and reads its password from
`BLABBER_PREVIEW_PASSWORD`; do not commit signing credentials or copy them to the
control host. Outputs include `Blabber.apk` or `Blabber-Crypto-Preview.apk`,
`SHA256SUMS` and public `APK-info.json` metadata. Confirm the application ID,
version and clean source commit before publishing.

Use a release tag matching the APK's version name. Publish normal Git APKs and
Crypto Preview APKs on their respective version tags. Mark candidates/previews
as GitHub prereleases. Increase the Android version code for each update and
retain published tags. A normal release needs an APK asset; the Play AAB alone
cannot be installed by this updater.

The existing Cubot 3.1.5 APK was matched byte-for-byte to the GitHub v3.1.5 asset,
and its certificate matches the build host's existing release keystore. The
first upgrade to a build containing this updater must be installed once using a
signed Git APK; later updates can be initiated inside the app.

## Validation for 3.1.18

The full Git debug suite passes 151 tests. Lint reports the existing 151 errors
and 1,128 warnings, with no errors in updater classes. The bootstrap updater
successfully queried the public GitHub API from Lenovo Idea Tab (API 37) and
Cubot MAX / LineageOS 14.1 (API 25, no Google Play Services), selected only the
Crypto Preview asset, and displayed the installed and GitHub versions correctly.

The minified 3.1.18 Crypto Preview APK was downloaded from the public GitHub
release and installed through the updater on both physical devices. Lenovo's
DownloadManager transfer continued after force-stopping and reopening the app;
installation required the normal per-app unknown-source setting and Android
confirmation. Play Protect scanned the public preview, reported it safe, and
installation proceeded through its normal confirmation. Cubot's no-GMS LineageOS
installation completed through the Android installer as well. The same update
also passed the namespace/data-retention checks in `namespace-migration.md`.

Both devices opened synthetic backups through all four tested BROWSABLE routes:
content/file URIs with the declared backup MIME type and an opaque filename, and
content/file URIs with generic MIME type and a dotted `.ceb` filename. Tests
stopped at the password dialog and removed their fixture files.

The signed Play candidate AAB uses API 24 minimum / target 36, includes R8 mapping,
contains the new namespace and all corrected import filters, and omits both
REQUEST_INSTALL_PACKAGES and MANAGE_EXTERNAL_STORAGE. Its GitHub-updater flag is
false. It is prepared for a separate Play upload; the GitHub APK release does not
publish it to a Play track. Public APK/AAB metadata records binary source commit
`72071dc`; the subsequent changes update release metadata parsing and validation
documentation without changing application code.
