# Google Play: Blabber 3.1.12 (357)

Am 21. Dezember 2026 wurde Build 357 im internen Google-Play-Test veröffentlicht
und als Produktionsentwurf gespeichert. Google bestätigte für den internen
Track `RELEASE_LIFECYCLE_STATE_PUBLISHED` und für Production
`RELEASE_LIFECYCLE_STATE_DRAFT`. Die erste öffentliche Freigabe steht noch aus.

Der bisher getestete Build 356 konnte nicht unverändert für die öffentliche
Veröffentlichung verwendet werden: Seine drei ARM64-Bibliotheken hatten eine
ELF-LOAD-Ausrichtung von 4 KB. Google verlangt für diese App Unterstützung für
[16-KB-Speicherseiten](https://developer.android.com/guide/practices/page-sizes).

## Änderungen

| Bibliothek | Bisher | Neuer Build |
| --- | --- | --- |
| `org.conscrypt:conscrypt-android` | 2.5.2 | 2.10.0 |
| `pl.droidsonroids.gif:android-gif-drawable` | 1.2.25 | 1.2.34 |
| `com.dafruits:webrtc` | 105.0.1 | 123.0.0 |

Der JVM-Testprovider verwendet ebenfalls Conscrypt 2.10.0. Die entfernte alte
WebRTC-Hilfsklasse für die Erkennung der Hardware-Echounterdrückung wurde durch
die öffentliche `JavaAudioDeviceModule`-API ersetzt. Die bestehende Liste
ausgeschlossener Gerätemodelle bleibt erhalten. Medienfunktionen, Reaktionen,
Anrufbenachrichtigungen und Android-Berechtigungen bleiben im bisherigen Umfang
enthalten.

## Prüfung und Herkunft

- 49 automatisierte Tests bestanden, ohne Fehler oder übersprungene Tests.
- Signierter Release-Build auf obsi; Mindest-API 24, Ziel-API 36.
- Alle 2.002 Dateien des Binär-Quellstands wurden vor der Veröffentlichung
  zwischen Workspace und Build-Server per SHA-256 verglichen.
- Alle drei verpackten ARM64-Bibliotheken haben mindestens 16-KB-Ausrichtung
  für jedes ELF-LOAD-Segment. Das erzeugte APK bestand zusätzlich
  `zipalign -c -P 16 4`.
- `Tools/verify_native_page_size.py` prüft die tatsächlichen Bibliotheken im
  Bundle oder APK. Der alte Build 356 fällt durch diese Prüfung; der neue
  Build 357 besteht sie.
- Die R8-Zuordnungsdatei und der Emoji-Katalog sind im Bundle enthalten.
- 150 bestehende Lint-Fehler, keine zusätzlichen Fehler; keine NewApi- oder
  MissingPermission-Fehler.

Binär-Quellstand: `ffaee43c9c4c47ea1e6c55a36757189a08b465fa`.

Signiertes AAB, SHA-256:
`d189a330ed86fbc2acd9d6a77234bf9ba0891758cb7bf5521c5d28a02e44a77e`.

Ein erneuter Gerätetest der Anrufe mit Build 357 steht noch aus. Die vorangehenden
Tests mit Build 356 bestätigten Audioanrufe in beiden Richtungen, einschließlich
minimierter Android-App und gesperrtem Tablet. Die 16-KB-Prüfung des neuen Builds
umfasst ELF- und ZIP-Ausrichtung; ein Gerät mit nativen 16-KB-Seiten stand für
einen zusätzlichen Laufzeittest nicht zur Verfügung.

## Noch erforderliche erste Store-Freigabe

Die Play-API lehnte einen abgeschlossenen Produktionsrelease mit folgender
Meldung ab: `Only releases with status draft may be created on draft app.`
Der Produktionsrelease wurde deshalb als Entwurf mit Build 357 und deutschen
sowie englischen Änderungsnotizen gespeichert. Alpha- und Beta-Track wurden
nicht verändert. Die vorhandene interne Testerzuordnung bleibt bestehen.

In der Play Console die noch offenen Einrichtungspunkte im Dashboard abschließen
und unter **Test and release → Production** den vorbereiteten Release
**3.1.12 (357)** für die erste öffentliche Freigabe prüfen und einreichen. Eine
notwendige Google-Prüfung ist damit noch nicht abgeschlossen. Den alten Build
351 oder 356 für diese Veröffentlichung nicht erneut auswählen.

[Interner Testlink](https://play.google.com/apps/internaltest/4699749040927697467).
Die privaten API-Journale und Review-Zugangsdaten liegen außerhalb des Repositories.
