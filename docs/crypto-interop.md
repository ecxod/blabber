# OpenPGP/OX and OTR on Android

Android 3.1.17 adds two explicitly selectable modes for direct text chats.
The separate Crypto Preview has package `de.xmpp.blabber.crypto`, so it can be
installed beside the regular app. Its accounts and OTR identities are separate.

## OpenPGP/OX: XEP-0373 and XEP-0374

Select **OpenPGP (OX)** in the chat encryption menu. Choose the account's signing
key in OpenKeychain if necessary, then choose OX again to publish and review keys.
The key needs a self-certified User ID exactly matching `xmpp:your@address`.
Use a suitable key in OpenKeychain or import one there; the app does not extract
or synchronize private keys. Keys are OpenPGP version 4, as required by XEP-0373.

Setup publishes the public key data before adding its fingerprint to the PEP
metadata list. Other devices' announced keys are retained. The review dialog
shows the contact's and the account's public fingerprints. Compare these with
the contact/other devices before approving, then import the public keys through
OpenKeychain's import UI. New or changed fingerprints need a new review.

Sending signs and encrypts the OX `signcrypt` envelope to every announced contact
key, the active own key and approved own-device keys. A complete fingerprint
comparison of the provider-exported key precedes use of its short key ID.
Receiving requires both encryption and a valid signature, a certified `xmpp:`
sender identity, the approved full fingerprint, a matching recipient, and a
well-formed bounded XML payload. Both `jabber:client` and `jabber:server` body
namespaces are accepted. Provider success by itself is insufficient.

Message cryptography stays in OpenKeychain. Bouncy Castle 1.87 inspects public
keys/certifications; the dependency family is kept at one version. Its
multi-release JARs bypass Jetifier, and Android omits only their duplicate OSGi
runtime manifests. TLS XMPP/SRV certificate-name parsing has regression tests
for the modern ASN.1 API.

The first Android OX UI supports text in direct chats. Attachments, remote
corrections/retractions and encrypted chat-state-only payloads are not offered.
Unsupported outer mutations cannot rewrite an OX or OTR message. Local removal
removes the local body without sending an unprotected remote retraction.
XEP-0373 secret-key synchronization is optional and is not used by this provider
integration. Sending failure retains the draft and never selects plaintext.

## OTR: XEP-0364 and XEP-0378

Select **OTR**, then choose the contact's online full JID/device. The native
engine supports OTRv2/v3 and is the same pinned `coyim/otr3` integration used by
Blabber iPhone. `urn:xmpp:otr:0` advertises OTRv3 discovery. The Android JNI bridge
is built from source on obsi for both supported ARM ABIs, with 16 KiB ELF segment
alignment. No new cryptographic primitives or wire-format changes are introduced.

When the handshake finishes, use the OTR menu to compare/approve fingerprints
or verify a shared secret with SMP. The menu also answers incoming verification
questions, cancels a check and ends the session. User-entered secrets are not
saved in view state, preferences or logs. Sending and the display of queued
received text require a verified current peer fingerprint.

Sessions are scoped to account, peer full JID and connection epoch. Another
resource cannot take over an active session. Account disconnects, observed peer
unavailability, explicit ending and handshake timeouts discard session state.
Cleanup addresses the exact old epoch, so a reconnect cannot erase another
connection's newly created native session. Archive/carbon/delayed frames are not
fed to the engine. There is no automatic plaintext fallback or plaintext retry
buffer. OTR protocol frames carry EME, private/no-copy and no-store hints.

OTR is for live direct text. Attachments, remote message mutations and plaintext
typing notifications are not sent in this mode. OTR plaintext stays in the live
conversation's memory; it is not inserted into the local message database.
Account-specific Android Keystore AES-256-GCM keys wrap the persistent OTR
identity. An unreadable identity fails explicitly rather than silently changing
its fingerprint. Removing an account removes its stored OTR identity.

## Building and checking on obsi

The maintained task checkout is `/home/androidbuild/work/blabber-ox`.
Use the existing Android SDK/NDK and Java 21. Go 1.27.5 is installed separately
under `/home/androidbuild/.local/blabber-tools/go1.27.5`; its archive was checked
against the official published SHA-256. No GitHub Actions runner is required.

```sh
export BLABBER_GO_BIN=/home/androidbuild/.local/blabber-tools/go1.27.5/bin/go
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/home/androidbuild/android-sdk
./gradlew testGitDebugUnitTest lintGitDebug assembleGitRelease
./gradlew -PcryptoPreview=true assembleGitDebug
tools/check-otr-host.sh
```

The host check crosses the real JVM/JNI boundary and exercises handshakes,
Unicode, bidirectional text, fragmentation, epoch separation and closed/unsecured
session guards. The Go engine's tests also cover SMP and peer/epoch boundaries.
For an independent libotr peer, compile `Native/otr/internal/otr/testdata/libotr_peer.c`
against libotr 4.1 and set `BLABBER_LIBOTR_HELPER` while running the host check.
OTRv2 and OTRv3 exchanges are tested against that independently built peer.
The downloaded development packages used for this check are extracted under
`/tmp/blabber-otr-libotr-20261223`; they are not installed over system packages.

Validation on 23 December 2026:

- 115 Android unit tests in 23 classes passed, with no failures or skipped tests.
  These cover API 23/API 36 protocol/provider-result handling, OTR routing/trust,
  XMPP/SRV certificate names and the existing media, invitation, storage and calls.
- `lintGitDebug` completed. It still reports 151 errors in existing code outside
  the added crypto implementation and 1129 warnings. The project's existing
  `abortOnError false` setting remains; this is not a clean-lint claim. The three
  newly introduced API-24 stream calls were replaced for API-23 compatibility.
- The minified Git release assembled successfully on obsi. The separate preview
  APK uses a development test certificate and package `de.xmpp.blabber.crypto`.
- Physical Lenovo TB336FU (API 37) and Cubot MAX with Lineage/Android 7.1.2
  (API 25, no Google Play Services) ran the isolated Git debug preview through
  Windows ADB; the Cubot connected over LAN. Production accounts were not used.
  Real Android JNI/controller exchanges with independent libotr 4.1.1 passed for
  OTRv2 and OTRv3: handshake, Unicode, fragmented text, rejection of unverified
  sending, and disconnect/offline handling. The real Android controllers also
  completed SMP between two synthetic peers. The same own fingerprint was loaded
  after process termination on both devices, exercising Android Keystore
  identity persistence. Direct captured-packet exchanges between the two real
  Android controllers passed OTR handshake, SMP, Unicode in both directions,
  fragmented text and unverified/ended-session sending guards.
- Stock F-Droid OpenKeychain 6.0.4 imported short-lived, synthetic OpenPGP keys
  through its normal UI. After authorizing the own signing key in OpenKeychain,
  Android signed/encrypted OX data was independently decrypted and verified with
  GnuPG by both recipients. GnuPG signed/encrypted payloads decrypted on Android
  with both body namespaces. Unsigned and wrong-recipient payloads were rejected.
  The two devices also signed, encrypted, decrypted and verified OX text in both
  directions with OpenKeychain 6.0.4. The outer packets contained no plaintext.
  Test-key transfers over Windows ADB were base64 encoded and integrity checked.

The device fixture uses only `alice`/`bob@blabber-probe.invalid`, an in-memory PEP
store and captured XMPP packets. It does not create real server accounts or use
production credentials. PEP publication ordering was checked against that store;
publication and traffic on a live XMPP server, Blabber iPhone/Gajim interoperability
and Thunderbird/Pidgin GUI flows remain checks before a stable promotion. The
Cubot's USB data connection did not enumerate; the successful Lineage checks
used network ADB. The Git variant does not depend on Google Play Services for
OX/OTR.

The opt-in device fixture is under `src/androidTest`, outside the shipped app.
Build it with `-PcryptoPreview=true -PcryptoProbe=true assembleGitDebugAndroidTest`
and install the debug preview and test APK on the device. Run the Android
controller/Keystore/SMP check with:

```sh
adb shell am instrument -w -e cryptoSmoke true \
  de.xmpp.blabber.crypto.test/eu.siacs.conversations.services.CryptoProbeInstrumentation
```

This mode removes its synthetic OTR identities and public OX cache on completion.
The interactive fixture uses `-e cryptoProbe true -e role alice` (or `bob`) and
private `files/crypto-probe` request/result JSON files. Use base64 transport for
binary fixture files with Windows ADB; raw shell stdin can alter binary data.
Its operations include `otr-start`, `otr-deliver`, `otr-send`, `otr-approve`,
`otr-authenticate`/`otr-answer`, connection lifecycle controls, and `configure-ox`,
`ox-prepare`, `ox-send`, `ox-deliver`, `cleanup`, `finish`. Use only ephemeral test
keys; OpenKeychain import and authorization remain normal user-visible actions.
A real device's private keys must never be copied into this fixture.

## OpenKeychain provider contract

This client uses the public OpenPGP API (currently API dependency 10.0): key
selection/export, sign+encrypt, decrypt+verify, and permission/unlock continuations.
`GET_SIGN_KEY_ID`/the provider's normal key authorization UI grants access to the
own private signing key. Storing a key ID in the client does not grant that
permission; the initial general app grant alone is insufficient.
Classic PGP still uses its existing encryption and presence-signature methods.
The planned complete method coverage in our OpenKeyChain version must preserve
binary public-key export, signature and decryption results, and user-interaction
continuations. Adding XMPP support here does not implement that separate provider.

Sources: [XEP-0373](https://xmpp.org/extensions/xep-0373.html),
[XEP-0374](https://xmpp.org/extensions/xep-0374.html),
[XEP-0364](https://xmpp.org/extensions/xep-0364.html),
[XEP-0378](https://xmpp.org/extensions/xep-0378.html).
The shared native source is pinned to Blabber iPhone
`8cd8b8b52c15e54999b9a4a899f14077eedea7ed`; upstream provenance and license are
retained in `Native/otr/third_party/otr3/BLABBER-UPSTREAM.txt` and `LICENSE`.
