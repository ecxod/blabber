# Google Play: Blabber 3.1.15 (360)

Build 360 ist für den internen Test und den anschließenden Produktionsentwurf
vorbereitet. Release-Build, vollständige Tests beider Speicherprofile, Signierung
und Upload stehen zu diesem Quellstand noch aus. Die öffentliche Einreichung
folgt nach erfolgreichem Gerätetest und fertiger Vordergrunddienst-Erklärung.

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
Producer-Fix ist im iPhone-Projekt für Build 149 vorbereitet.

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
360 wird nach Abschluss der Tests mit Prüfsummen, Binär-Quellstand und nativer
16-KB-ELF-/APK-Prüfung dokumentiert.

In der Play Console sind Länder/Regionen und die Vollbild-Anruferklärung bereits
gespeichert. Aktuell blockiert die Vordergrunddienst-Erklärung samt tatsächlichen
Demonstrationsvideos die erste öffentliche Einreichung. Die Erklärung betrifft
Kamera, Mikrofon, lokalen Backup-Import/-Export und die dauerhafte
XMPP-Verbindung. Unbearbeitete Aufnahmen, API-Journale und Zugangsdaten werden
nicht als Release-Artefakte veröffentlicht.

[Interner Testlink](https://play.google.com/apps/internaltest/4699749040927697467).
