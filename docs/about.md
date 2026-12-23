# About: development history and GPL

The Android About page contains plain text for the requested development history:
the Conversations fork in 2014, development by Christian Schneppe until 2025,
Christian Eichert since 2025, and the GPL v3/open-software statement. German and
English are supplied; other languages fall back to English.

Donation controls and payment addresses have been removed. The body and library
credits contain no web/payment links and have auto-linking disabled. Library names
and license labels remain plain text. The privacy policy has a separate Settings
entry, including the existing no-browser error fallback. Source copyright notices
and the full COPYING license remain available in the repository.

## Validation — 23 December 2026

Both minified, signed APKs for version code 365 (3.1.18-rc.3 and
3.1.18-crypto-preview.3) built on obsi from
`d0ae33d3812854df717a8d8c4a8801908cb989e8`; the release helper verified their
identity, signature and 16 KiB ZIP alignment. No new tests were added for this
static UI/copy change.

The normal APK updated the existing Cubot MAX/LineageOS 7.1.2 installation. Crypto
Preview 3 updated existing installations on Cubot and Lenovo IdeaTab (API 37).
Installation UID and original install time were retained. German About copy was
checked on Cubot; the English fallback was checked on Lenovo. Both screens showed
the requested names, dates and GPL text without donation controls or web/payment
links. This check did not initiate calls or modify OpenKeychain keys.
