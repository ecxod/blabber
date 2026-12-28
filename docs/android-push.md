# Automatic Android push

Both Android distributions use the same UnifiedPush connector (3.3.6) and embedded
FCM distributor (3.1.0). The embedded provider wins when working Google services
are detected. Otherwise a saved available external UnifiedPush distributor is
used; a single available distributor is selected automatically. Multiple external
distributors require a choice in Settings → Push delivery. There is no off switch.
The connector uses official Tink Android 1.24.0, whose isolated protobuf runtime
coexists with the existing Signal protocol storage. Google delivery uses the SDK's encrypted Web Push support and does not require a
Firebase project or google-services.json.

Each enabled account registers its private SDK endpoint with the separate
push-android.xmpp.de gateway and obtains an XEP-0357 enable acknowledgement from
its account server. Only then does Settings report it as registered. SDK endpoints,
keys, node secrets and installation identifiers stay in private application state;
account exports omit them. Removed or disabled accounts unregister the local SDK
instance immediately and attempt server cleanup while a connection is available.
The gateway currently permits account registrations from xmpp.de only. Other
account providers require an operator change and XEP-0357 support; the UI reports
registration failures and unsupported servers rather than promising delivery.

Push transports carry only an opaque node, timestamp, version and urgency. Message
content and account passwords are fetched through the authenticated XMPP stream.
Delivery checks do not start a sync. Endpoint/stream revisions prevent delayed
callbacks from marking a newer registration ready or failed.

When the last UI listener leaves, idle sync drains for at least ten seconds and
three quiet seconds, then sends clean unavailable presence, leaves rooms and
closes the stream. Pending work has a sixty-second background budget. Calls and
active user transfers protect their service until they finish. The service is
START_NOT_STICKY, cancels its reconnect/ping alarms on shutdown and is not restarted
by passive connectivity events. Push can start a short foreground sync; restricted
or normal-priority delivery uses one OS-scheduled network job instead. Pushes
coalesce into an existing running job without cancelling its service binding.
Transient registration wait errors receive at most three attempts (short bounded
delays), including a new UnifiedPush endpoint announced before its subscriber
stream is ready. Short wake locks cover only background sync/closing work. No Blabber battery
optimization exemption or permanent foreground service is requested.

Fresh incoming calls recovered during archive catchup wait for the full catchup
before ringing. Archived retractions, rejections and acceptance on another device
suppress them. Proposals older than thirty seconds stay missed calls. The existing
RTP message is reused when a recovered call becomes live. Room registration uses
an advertised offline-delivery form where supported, preserves explicit existing
opt-outs and registers the actual nickname.

Android's explicit force-stop blocks ordinary app push delivery until the app is
opened again; normal process eviction is supported. A non-Google device needs an
installed, operational UnifiedPush distributor; any background permissions needed
by that distributor belong to its own setup.

## Verification

Isolated temporary accounts and a private test room were used. Google and
UnifiedPush each woke a killed process, fetched the exact UTF-8 test message and
stopped the service afterward. The AOSP emulator received a group message after
cleanly leaving its room, showed an incoming call after push wake and cleared it
on retraction. A proposal immediately followed by retraction produced no incoming
call notification. Push settings were opened on the emulator. Tests never use
Google Play review credentials. The temporary second app was removed from the
physical tablet; further isolated testing uses the emulator.

Build the regular signed APK with `tools/build-github-apk.sh git`. Build the Play
bundle with `Tools/build-play-bundle.sh`; this uses scoped storage, API 24 minimum,
no APK installer, the normal signing identity and 16 KB native-library checks.
Both commands require a clean committed tree. Build on the configured remote host.
AGP 8.13.2 / Gradle 8.13 support the Kotlin 2.3 metadata used by the push SDK.
