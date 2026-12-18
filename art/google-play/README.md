# Google Play artwork for the XMPP.de fork

Upload the German assets from `fastlane/metadata/android/de/images/`:

| Play Console field | File | Format |
| --- | --- | --- |
| App icon | `icon.png` | 512 × 512, 32-bit RGBA PNG, below 1 MB |
| Feature graphic | `featureGraphic.png` | 1024 × 500, 24-bit RGB PNG without alpha |
| Phone screenshots | Still required | At least two actual screenshots of the current Android app |

The icon is an unchanged copy of `src/main/ic_launcher-playstore.png`, preserving
the installed app's existing branding. Existing artwork retains its upstream
attribution and license; see `art/LICENSE` and the upstream project linked in
the root README. The new feature graphic uses the orange chat-bubble identity
with the current Blabber name and XMPP.de operator, rather than `blabber.im`.
It is a vector illustration, not a screenshot or a simulated app interface.

The editable source is `featureGraphic-de.svg`. Render it with CairoSVG:

```sh
cairosvg art/google-play/featureGraphic-de.svg \
  --output fastlane/metadata/android/de/images/featureGraphic.png
```

The SVG uses DejaVu Sans and an opaque background. Verify that the PNG is RGB,
not RGBA, before uploading. The source and derived feature graphic follow the
artwork license in `art/LICENSE`.

Suggested feature-graphic alt text:

> Blabber von XMPP.de: Deine Chats. Dein Netzwerk. Zwei Sprechblasen auf orangefarbenem Hintergrund.

## Phone screenshots still needed

Capture the actual XMPP.de Android build with demonstration data. Suggested views:

1. A conversation list with direct chats and a group.
2. An OMEMO-encrypted conversation with sample messages.
3. A group conversation and its participant controls.
4. A media conversation or the current attachment menu.

Use PNG without transparency or JPEG. Prefer 1080 × 1920 portrait images;
Google's published size bounds are 320–3840 pixels, with the longer edge no more
than twice the shorter edge. Screenshots must show the current app accurately.
Do not include real private conversations, credentials or private keys.

The legacy images in `fastlane/metadata/android/en-US/phoneScreenshots/` show
the earlier upstream provider and branding; one also shows the removed location
feature. They are retained as historical files, not selected for this submission.
Do not turn those legacy pictures or iPhone screenshots into purported current
Android screenshots.

This asset release contains no APK/AAB and does not change the app or finish its
Google Play compatibility work.

Source: [Google Play preview asset requirements](https://support.google.com/googleplay/android-developer/answer/9866151).
