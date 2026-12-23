# Blabber Java namespace migration

The Android namespace and implementation classes use `de.xmpp.blabber`. Source
paths, imports, generated bindings, reflection references, custom XML views,
ProGuard rules, test tools and native OTR JNI entry points move together.
Application IDs remain `de.xmpp.blabber` and `de.xmpp.blabber.crypto`, respectively;
normal updates therefore retain their Android UID and application storage.

Protocol and persisted identifiers are deliberately kept compatible. In particular,
`eu.siacs.conversations.axolotl` is the established legacy OMEMO wire/PEP namespace,
not a Java class package. Stored cancellation/deletion markers, notification group
keys and existing intent action/extra values retain their original values. Database
names, preferences and Android Keystore aliases also retain their storage identity.

Legacy activity names remain as aliases without URI filters, so existing message
notifications and pinned shortcuts can open the new classes. The aliases retain
exported/disabled behavior. Two small deprecated receiver entries forward old
scheduled alarm broadcasts through the new Blabber implementations. New intent
filters and new Java code use the Blabber namespace. Upstream attribution remains.

The opt-in `-PnamespaceMigrationProbe=true -PcryptoPreview=true` instrumentation
runner uses only Android SDK classes and reflection, allowing the same test APK
to seed synthetic data in the old Crypto Preview and verify it after updating to
the new namespace. It checks a disabled profile, Unicode chat history, preferences,
application UID/first-install time and a Keystore-wrapped OTR identity. It operates
only on the separate Crypto Preview package and removes its own fixtures.

The full renamed Git debug suite passes 151 tests. The compatibility checks also
verify that the backup-import filters retain absolute paths and BROWSABLE routing,
and that every legacy activity alias targets a loadable Blabber class.

## Physical upgrade validation, 23 December 2026

The SDK-only migration probe seeded the old `eu.siacs.conversations` Crypto
Preview (code 362), then verified the new `de.xmpp.blabber` minified release
(code 363) on Lenovo Idea Tab / API 37 and Cubot MAX / LineageOS 14.1 / API 25.
Both retained the disabled synthetic account, Unicode history, preferences,
application UID, first-install time and the exact Keystore-wrapped OTR identity.
Reading that identity also exercised the renamed native JNI binding. The legacy
conversation activity entry resolved to the new Blabber activity. Synthetic
profiles, messages, preferences and wrapping keys were removed after validation.

The regular Cubot Git installation was updated in place from 3.1.5 (350) to
3.1.18-rc.1 (363) using the existing release certificate. Its application UID
and original first-install time were retained. No uninstall or app-data clearing
was used. The installed Lenovo Play edition was preserved separately.
