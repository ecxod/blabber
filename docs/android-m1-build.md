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

Release signing material remains on obsi. An unsigned APK built on the M1 can
be transferred there for signing with the existing normal Blabber identity.
Do not replace that identity with a new development key or transfer private
signing material as part of routine build setup. Public APK metadata and
SHA-256 checks must identify the exact clean source commit and final signed APK.
