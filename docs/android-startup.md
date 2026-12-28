# Foreground service startup after a fresh installation

Android 3.1.18 RC5 (367) crashed on a freshly installed Lenovo TB336FU (API 37)
when the user returned from the all-files access screen. The crash buffer
reported `CannotPostForegroundServiceNotificationException: Bad notification
for startForeground`. ActivityManager identified the cause more precisely:
`invalid channel for service notification`, channel `foreground`.

The connection service queued notification channel creation through a new
thread and then an executor, but immediately called startForeground. An update
with channels already present masked the race. File access was the trigger for
starting the service, rather than a failure to read storage.

RC6 (368) creates the foreground messaging and ongoing-call channels and their
groups synchronously before queuing the other channel work. It retains existing
channel IDs and settings, including blocked channels. Message and individual
conversation channel work stays on the existing background executor.

`ForegroundChannelStartupTest` blocks that executor to reproduce first startup
without relying on timing, checks that the notification already has a registered
channel and small icon, and verifies that repeated setup retains an existing
channel's settings. It runs on API 26 and 36. Both missing-channel cases fail
against RC5. The production tablet's data and permissions must be retained when
installing the signed update; no uninstall or app-data clearing is required.
