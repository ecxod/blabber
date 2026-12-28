# Android builds on the M1

Christian approved an Android build environment on the M1 on 28 December 2026.
WSL remains the control workstation; use `ssh m1-mini`. The Android checkout is
`/Users/ecxod/workspace/blabber-android`. The obsi checkout remains available.
No Actions runner or remote Codex process is required.

The M1 uses native ARM64 OpenJDK 21, Go 1.27.5, Android platform/build tools 36
and NDK 28.2.13676358. Command-line tools were installed through Homebrew;
SDK packages and their licenses are managed with Android's sdkmanager. The SDK
is under `/Users/ecxod/Library/Android/sdk`. The existing Homebrew platform-tools
provide adb and the Lenovo tablet is available over USB on the M1.

For SSH sessions, load the per-user environment explicitly:

```sh
source "$HOME/.config/blabber/android-env.sh"
cd "$HOME/workspace/blabber-android"
./gradlew testGitDebugUnitTest lintGitDebug assembleGitRelease
tools/check-otr-host.sh
```

The native bridge build selects the NDK host directory on Linux or macOS and
still produces both Android ARM ABIs with 16 KiB page alignment. The JNI host
check also supports macOS ARM64. These are build-host changes; the Android
protocol and cryptographic implementations are unchanged.

Christian also authorized transfer of the existing normal Android release
keystore and its password file to the M1 on 28 December 2026. They are stored
outside the checkout under the user's private Blabber configuration directory
(directory mode 700, files mode 600); the originals remain on obsi. No signing
material belongs in Git or build logs. The existing release identity is retained.

The M1 can now build, align, sign and verify an installable normal release APK:

```sh
source "$HOME/.config/blabber/android-env.sh"
cd "$HOME/workspace/blabber-android"
tools/build-github-apk.sh git
```

The helper requires a clean committed source tree and writes `Blabber.apk`,
`APK-info.json` and `SHA256SUMS` under `build/github-apk/git`. Check the package,
version, release certificate and clean source commit before installation or
publishing. The separate historical Crypto Preview identity was not needed for
this normal release.

Validation: full M1 Git debug suite (191 tests) passed, the minified release
assembled, and the real host JNI check passed on macOS ARM64 and Linux.
Lint has the same 154 existing errors and 1,147 warnings as the preceding M1
build, with no new findings from the startup fix.
