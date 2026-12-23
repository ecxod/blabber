# Call permission checks

Blabber checks Android call permissions when the conversation/welcome screen
starts or returns to the foreground. An earlier notification-permission request
does not suppress a current warning. A startup explanation and a persistent
warning row identify missing access. Dismissing the explanation keeps the warning
visible; the next start checks again.

The permission screen is also available in Settings. It requests missing runtime
permissions through Android and links to the current installation's settings when
a permission was permanently denied or notifications/channels are blocked. The
system remains responsible for granting access. Audio requires the microphone;
the camera is requested only on camera-equipped devices and is described as a
video-call requirement. Missing camera access does not gate audio-call handling.

Checks cover app notifications (including POST_NOTIFICATIONS on API 33+), the
default and currently selected per-contact incoming-call channels/groups, microphone,
camera and full-screen call presentation on API 34+. Obsolete, unselected contact
channels do not cause warnings. Full-screen access is described separately from
whether audio can be used. Returning from system settings refreshes the status.

The screen reports permissions, not general reachability: account connectivity,
system sound/focus modes and network availability remain independent. Camera and
microphone hardware are not activated by a permission check.

Regression coverage exercises revoked/restored grants, the old one-time-request
marker, blocked versus obsolete channels, installation-specific settings intents,
persistent warnings after dismissal, a subsequent start, and explicit setup actions
on Android API 23, 33 and 36 as applicable.

## Release validation — 23 December 2026

The normal 3.1.18-rc.2 and separate 3.1.18-crypto-preview.2 APKs (version code
364) were built and signature/zip-alignment checked on obsi from source
`e6b70a36c8be104494d55154102b947b34fe0e96`. The signed Play AAB uses the same
source and version code, omits the GitHub APK installer/all-files permission,
and retains the four BROWSABLE backup filters with 14 absolute path patterns.
It is an upload candidate; these checks do not publish it to Google Play.

All 175 Git debug unit tests passed without failures, errors or skips. Git debug
assembly, lint execution and both minified release APK builds completed. Lint
still reports the repository's existing 151 errors and 1,132 warnings; no error
was reported in the new call-permission classes or layouts.

Physical checks used a Cubot MAX with LineageOS/Android 7.1.2 (API 25, no Google
Play Services) and a Lenovo IdeaTab (API 37). Cubot exercised the initial
microphone/camera request, denial and later grant, dismissal with a persistent
warning, a fresh start, blocked notifications, the repair screen and restoration.
The minified Crypto APK repeated the notification-warning/repair/clear cycle.
The normal RC2 and Crypto Preview 2 updated in place on Cubot, retaining each
installation's UID and original install time. Existing accounts were preserved.

The Lenovo Crypto Preview updated in place and the Settings checklist showed
notifications, microphone, camera and full-screen calls enabled. Its normal
Google Play installation was left unchanged. No account data was cleared and
OpenKeychain keys were not modified by these checks.

Christian separately confirmed that an iPhone-to-Lenovo audio call rings and has
audio in both directions after manually granting permissions in the preceding
Crypto Preview. That confirms the original permission-related symptom; the
new release has not yet repeated that live call after a device reboot. Wider
crypto/client interoperability remains subject to the preview limitations in
`crypto-interop.md`.
