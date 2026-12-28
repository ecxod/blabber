# Clear Android settings (3.1.18 RC7 / 369)

App language is available directly in Settings and on the initial checkbox
setup screen. The picker lists the 29 complete translations by their native
names and offers System language. It uses AndroidX per-app locales, persists
on older Android versions and shares the platform setting on Android 13+.
Activity recreation applies the language without a manual app restart.

Link previews are opt-in by default. Existing stored user choices are retained.
The YouTube-to-Invidious settings, host configuration, URL rewriting and unused
YouTube-specific thumbnail helpers are removed from code, layouts and all
translations. Ordinary YouTube URLs remain clickable and unchanged.

The private-media checkbox explains both states in English, German and Romanian.
It chooses the location of new media; existing files are not moved or hidden,
and explicit sharing remains possible. Changing an unrelated setting no longer
silently switches the storage backend to private storage.

Filled buttons now pair their theme background with a contrasting text color.
Their common style is applied consistently; outline/text buttons retain their
separate styles. The contrast regression test inflates the real update layout
across every normal theme and requires at least 4.5:1 for enabled action text.

Validation on the M1: 209 tests passed, including API 23/36 settings and contrast
checks. Minified APK build completed. The physical Lenovo TB336FU (API 37)
changed immediately between English, System language (Romanian), and German;
the initial language choice was restored after the test. Lint retains its 154
existing errors, with no new errors from these changes.

Multi-profile management is always enabled, including when a legacy preference
was false. The mode checkbox and its switching logic are removed. Profile
creation always shows hostname and port, and a custom port also works without
a separate hostname override. Old preferences cannot hide these fields.

Tor/Orbot preferences, helper code, connection branches, proxy ports, launcher
and status hooks, notifications and translations are removed. Legacy unsupported
destinations are rejected locally before DNS. The separate I2P route remains.
Regression tests cover the permanent modes, actual profile fields, destination
rejection and the remaining proxy ports on API 23/36.

The requested automatic Google/UnifiedPush delivery is a separate ongoing
implementation. This settings checkpoint does not replace the existing
connection lifecycle or claim that push delivery has already been enabled.
