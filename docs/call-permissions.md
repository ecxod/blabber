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
