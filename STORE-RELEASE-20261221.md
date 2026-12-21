# Google Play: Blabber 3.1.15 (360)

Build 360 wurde am 21. Dezember 2026 im internen Test veröffentlicht und ersetzt
Build 359 im Produktionsentwurf. Google bestätigt intern
`RELEASE_LIFECYCLE_STATE_PUBLISHED` und für Production
`RELEASE_LIFECYCLE_STATE_IN_REVIEW`. Am 2026-12-21 um 13:37:35 UTC
wurde der vollständige Produktionsrelease mit 13 Änderungen über die Play
Console zur Prüfung gesendet. Die verwaltete Veröffentlichung ist ausgeschaltet;
nach Googles Freigabe erfolgt die reguläre Veröffentlichung automatisch.

## Video-Kompatibilität zwischen iPhone und Android

Der Gerätetest mit iPhone 7.7.1 (148) und Android 3.1.14 (359) bestätigte den
behobenen STUN-Initialisierungsfehler und den Kamerastart. Danach lehnte WebRTC
jedoch die Medienbeschreibung ab: `Media section has more than one track
specified with a=ssrc lines which is not supported with Unified Plan.`

Eine begrenzte Beobachtung nur der RTP-Quellangaben zeigte unterschiedliche
Spurkennungen für die primäre Videoquelle und ihre ausdrücklich durch FID
zugeordnete Wiederholungsquelle. Bei der Wiederholungsquelle fehlte das letzte
Zeichen. Der iPhone-SDK-Parser Martin 3.2.4 entfernt mit `dropLast(2)` neben dem
abschließenden CRLF auch das letzte Zeichen der letzten SDP-Zeile. Der
Producer-Fix ist in iPhone 7.7.1 (149) enthalten und am Gerät bestätigt.

Android verwendet für eine eindeutig zugeordnete FID-Wiederholungsquelle die
Spurkennung ihrer primären Quelle. So bleiben bereits ausgelieferte iPhones
kompatibel. Die Quellen, Codecs, Gruppen und Transportattribute werden erhalten;
andere Gruppierungen, unabhängige Spuren und mehrdeutige Zuordnungen werden
nicht zusammengelegt. Das gilt für eingehende Angebote und Antworten.

Der native Test mit derselben WebRTC-123-Bibliothek auf dem Lenovo TB336FU
(Android 16) reproduzierte die Ablehnung der fehlerhaften Beschreibung und
bestätigte die Annahme der durch den Produktionscode normalisierten Fassung.
Unveränderte unterschiedliche Spurkennungen wurden weiterhin zurückgewiesen.
Der getrennte Test verwendet nur synthetische Metadaten ohne Konten,
Kamera-/Mikrofonaufnahmen oder entfernte Gegenstelle. Die Diagnose-App wurde
anschließend deinstalliert. Acht normalisierte STUN-/TURN-Konfigurationen
bestanden ebenfalls die native Initialisierung.

## Anrufinitialisierung

`IceServerFactory` verwendet abfragefreie STUN/UDP-Adressen und erhält
Transportparameter bei TURN. Ungültige Endpunkte, nicht unterstützte Dienste
und unvollständige Relay-Zugangsdaten werden ausgeschlossen. TURN/TLS erhält
sein verschlüsseltes Schema und die Zertifikatsprüfung. Discovery-Antworten
und Relay-Zugangsdaten werden nicht protokolliert.

Die entsprechende iPhone-Korrektur vom 6. Dezember 2026:
[Commit 6359da0](https://github.com/ecxod/blabber-ios/commit/6359da0).

## Verhalten der Play-Version

Der Build verwendet `-PplayInternalTest=true -PplayScopedStorage=true`: Mindest-API
24, Ziel-API 36, Git-Variante ohne Firebase. Die Play-Version verwendet
app-eigene Medienordner und fordert keinen Zugriff auf alle Dateien an.

- Ältere Medien lassen sich über **Einstellungen → Sicherheit → Vorhandene
  Medien übernehmen** kopieren. Beim ersten Start nach dem Wechsel wird dies
  Nutzern mit gespeicherten Medien angeboten. Android gibt nur den ausgewählten
  Ordner frei; die Quelldateien bleiben unverändert.
- Der Import berücksichtigt Blabbers Bilder-, Video-, Audio- und Dateiordner
  einschließlich ihrer Unterordner. Bereits identische Dateien werden erkannt;
  abweichende vorhandene Zieldateien werden nicht überschrieben.
- Vorhandene absolute Medienpfade werden nach dem Import auf die Kopien
  aufgelöst. Die erneute Dateiprüfung setzt deren Fehlend-Markierung zurück,
  ohne gelöschte Nachrichten wiederherzustellen.
- Aufnahmen verwenden App-Speicher; die Kamera erhält freigegebene Inhalts-URIs.
  Beim Speichern außerhalb der App wählt der Nutzer das Ziel über Androids
  Dateiauswahl. Updates erfolgen über Google Play.
- Eingehende Anrufe verwenden ausschließlich die native Android-Anrufanzeige.
  Der zusätzliche automatische Activity-Aufruf aus dem Chat entfällt, der zuvor
  den großen Anrufbildschirm und den kleinen Anrufhinweis gleichzeitig zeigte.
  Der Systemhinweis öffnet beim Antippen den Anrufbildschirm; **Annehmen** ist
  eine eigene Aktion. Die Vollbildanzeige am Sperrbildschirm bleibt enthalten.

Direkte Git-Downloads behalten ihre bisherige Speicher- und Update-Auswahl.

## Release-Prüfungen und Store-Status

Die neuen Regressionstests prüfen die FID-Normalisierung sowie eine echte
SDP/Jingle-XML/SDP-Rundreise mit unveränderten Quellen, Codec- und
Transportangaben. Build 359 wurde nicht öffentlich eingereicht. Der Release-Build
360 ist signiert und geprüft:

- Jeweils 78 Tests im Play- und Direkt-Profil bestanden, ohne Fehler oder
  übersprungene Tests.
- Alle 2.026 Dateien des Binär-Quellstands wurden mit obsi per SHA-256 verglichen.
- Alle drei ARM64-Bibliotheken bestehen die 16-KB-ELF-Prüfung, das erzeugte APK
  die 16-KB-ZIP-Ausrichtungsprüfung.
- R8-Zuordnungsdatei und Emoji-Katalog sind im Bundle enthalten.
- 150 bestehende Lint-Fehler, keine zusätzlichen Fehler; keine NewApi- oder
  MissingPermission-Fehler.

Binär-Quellstand: `abaaa6cf122fc155f76f9065ef197843145683c8`.

Signiertes AAB, SHA-256:
`5925324cd6dc39fb46ae38e2e03d0bf3fbb09495ce0efa690704bdced3ac00ba`.

Reale Gerätetests bestätigten Videoanrufe von iPhone 148 und 149 zu Android
360. Für den älteren iPhone-Build bestätigte der Nutzer Bild und Ton; der neue
Build bestätigte zusätzlich die korrigierten, identischen FID-Spurkennungen auf
dem Übertragungsweg. Beim Minimieren blieb der Anruf im Bildfenster aktiv; über
die Android-Anrufbenachrichtigung wurde derselbe Anruf wieder geöffnet und beendet.
Eine lokale Backup-Erstellung wurde über die Oberfläche gestartet und von der
Erfolgsbenachrichtigung bestätigt. Vorhandene Sicherungen blieben erhalten.

Die Erklärungen für Vollbild-Anrufe, Kamera, Mikrofon, lokalen Backup-Import/-Export
und die dauerhafte XMPP-Verbindung sind gespeichert. Zwei ohne Ton aufgenommene,
auf persönliche Angaben und Kamerabilder geprüfte Demovideos sind für Google
frei erreichbar. HTTPS-Zugriff, MP4-Inhaltstyp und HTTP-Range wurden geprüft;
unbearbeitete Aufnahmen wurden nicht hochgeladen. Die Videobearbeitung beschneidet
Kameravorschauen, verdeckt persönliche Angaben und hält einen kurzen statischen
Ausschnitt zur besseren Lesbarkeit. Diese Bearbeitung ist im Video bzw. auf der
Prüfseite erklärt.

Google bestätigt für Build 360 im Produktions-Track
`RELEASE_LIFECYCLE_STATE_IN_REVIEW`. Der Roll-out ist vollständig vorbereitet:
177 Länder/Regionen und „Rest der Welt“. Die Standardbeschreibung ist englisch,
die App-Kategorie Kommunikation. Eine Einreichung ist noch keine Freigabe.
API-Journale und Zugangsdaten bleiben außerhalb des Repositories.

[Interner Testlink](https://play.google.com/apps/internaltest/4699749040927697467).
