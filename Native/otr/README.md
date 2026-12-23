# Android OTR bridge

The OTR engine and pinned coyim/otr3 source are shared with Blabber iPhone
(`ecxod/blabber-ios`, commit 8cd8b8b52c15e54999b9a4a899f14077eedea7ed).
The engine and upstream marker were compared byte-for-byte on the M1.
Only the platform bridge differs. Protocol primitives are unchanged.
See third_party/otr3/BLABBER-UPSTREAM.txt and LICENSE for provenance/licensing.

Build on obsi with Go 1.27.5 and Android NDK 28.2.13676358:
`BLABBER_GO_BIN=/path/to/go ANDROID_HOME=/path/to/sdk tools/build-otr-android.sh`.
Gradle's preBuild invokes this script. Both supported ARM ABIs use 16 KiB ELF
segment alignment; generated libraries are ignored by Git.

Session keys stay in the native process and are scoped by account, full peer JID
and connection epoch. Android wraps each persistent identity with an account-
specific Android Keystore AES-GCM key. No private identity bytes are logged.

`go test ./internal/otr` runs the protocol/interop boundary tests. Set
`BLABBER_LIBOTR_HELPER` to the independently compiled libotr peer for v2/v3 tests.
