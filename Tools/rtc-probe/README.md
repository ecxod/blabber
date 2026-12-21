# Native WebRTC compatibility checks

This standalone diagnostic app uses a separate package, `de.xmpp.blabber.rtcprobe`.
It checks native connection creation with the same WebRTC version and RTC
configuration used by Blabber, plus representative STUN/TURN URI forms. The
production `IceServerFactory` is copied into the diagnostic build so its normalized
addresses are checked against the real native implementation.

A synthetic video track (without camera capture) also reproduces a malformed
FID retransmission track identity, then checks that the production
`RtpSourceGroups` normalization makes the remote offer acceptable to Unified
Plan. Distinct unnormalized track identities must still be rejected. The probe
uses no accounts, microphone, camera, media frames or remote peers. It never
sets a local session description or supplies remote ICE candidates. TLS
certificate verification uses the library's secure default.

Build on obsi from the repository root:

```
./gradlew -p Tools/rtc-probe assembleDebug
```

Install the resulting debug APK and open `de.xmpp.blabber.rtcprobe/.ProbeActivity`.
Read the result on screen or the `BlabberRtcProbe` log tag, then uninstall the
separate diagnostic package. This app is not part of the production bundle.
