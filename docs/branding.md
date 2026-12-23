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
Blabber. Server addresses in historical demonstration screenshots are addresses,
not product wordmarks.

## Validation

The transparent assets were checked against their originals: every pixel before
the suffix is unchanged, and dimensions/alpha are preserved. Opaque artwork uses
the exact surrounding background color to erase the suffix. All replacements
were reviewed visually. Release APKs must be built and checked on obsi, then
checked on the existing Cubot and Lenovo installations.
