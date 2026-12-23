# Android wordmark

The product wordmark reads **blabber**, without the former `.im` suffix. Its
original lowercase typography, colors, speech-bubble symbol, transparency and
canvas sizes are preserved. The suffix was removed directly from the original
PNGs, without regenerating the icon or the letters.

The corrected assets are `art/logo_800.png`, both `logo_800` and `logo_actionbar`
in all five Android density folders, `art/header.png`, the English store feature
graphic and the wordmark in store screenshot 07. About, the welcome/splash screen
and the conversation toolbar consume these Android resources. Launcher and
notification symbols contain no text; the German feature graphic already says
Blabber. Historical demonstration screenshots preserve the shown server addresses.

## Validation

The transparent assets were checked against their originals: every pixel before
the suffix is unchanged, and dimensions/alpha are preserved. Opaque artwork uses
the exact surrounding background color to erase the suffix. All replacements
were reviewed visually. Both minified, signed release APKs (3.1.18-rc.4 and
3.1.18-crypto-preview.4, version code 366) built on obsi from
`cab3b8e70c60a986d0d83dc34bd242f80a2e4a5e`. Package/version, existing signing
identities and 16 KiB ZIP alignment passed; transferred files matched their
SHA-256 release metadata.

The normal app updated the existing Cubot MAX/LineageOS 7.1.2 installation.
Crypto Preview 4 updated the existing Cubot and Lenovo IdeaTab (API 37)
installations. About and toolbar were visually checked on both devices, including
the German About copy on Cubot and the English fallback on Lenovo. The wordmarks
show blabber without the suffix. Installation identity, original install time and
existing camera/microphone/notification grants were retained. No calls were
initiated and no OpenKeychain keys were changed. No new unit tests were added for
this static asset change.
