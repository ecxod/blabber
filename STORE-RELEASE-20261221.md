# Google Play: Blabber 3.1.14 (359)

Build 359 wurde am 21. Dezember 2026 im internen Google-Play-Test veröffentlicht
und als Produktionsentwurf gespeichert. Google bestätigte intern
`RELEASE_LIFECYCLE_STATE_PUBLISHED` und für Production
`RELEASE_LIFECYCLE_STATE_DRAFT`. Er ersetzt den beim Gerätetest fehlgeschlagenen
Build 358. Die öffentliche Einreichung bleibt bis zum Abschluss der vollständigen
Gerätetests und Vordergrunddienst-Erklärung offen.

## Anrufinitialisierung

Der native Gerätetest zeigte: Ein STUN-URI mit `?transport=…` wird von WebRTC
123 mit `Invalid stun url with query parameters` zurückgewiesen. Dadurch konnte
keine PeerConnection erzeugt werden. Der neue gemeinsame `IceServerFactory`
verwendet abfragefreie STUN/UDP-Adressen und erhält Transportparameter bei TURN.
Nicht unterstützte Dienste, ungültige Endpunkte und unvollständige
Relay-Zugangsdaten werden ausgeschlossen. Verschlüsselte STUN-Dienste werden dabei nicht in unverschlüsselte UDP-Dienste
umgeschrieben. TURN/TLS behält sein verschlüsseltes URI-Schema und
verifiziert Serverzertifikate. Relay-Zugangsdaten und Discovery-Antworten werden
nicht mehr in das Diagnoseprotokoll geschrieben.

Derselbe URI-Fehler wurde im iPhone-Projekt bereits am 6. Dezember 2026 in
[Commit 6359da0](https://github.com/ecxod/blabber-ios/commit/6359da0) behoben. Diese
Korrektur ist im Quellstand von iPhone-Build 148 enthalten und wird nun für
Android durch einen eigenen Builder und native Regressionstests abgesichert.

`Tools/rtc-probe` prüft die tatsächliche native Bibliothek auf einem getrennten
Diagnose-Paket ohne Konten oder Medien-Tracks. Der Test reproduzierte den alten
URI-Fehler und bestätigte acht mit dem neuen Produktionscode erzeugte
STUN-/TURN-Konfigurationen auf dem Lenovo TB336FU mit Android 16.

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

## Native Bibliotheken und Prüfungen

Der ursprüngliche Test-Build 356 verwendete ARM64-Bibliotheken mit
4-KB-ELF-Ausrichtung. Seit Build 357 werden Conscrypt 2.10.0,
android-gif-drawable 1.2.34 und WebRTC 123.0.0 verwendet. Die Hardware-Erkennung
für Echounterdrückung verwendet die öffentliche JavaAudioDeviceModule-API.
`Tools/verify_native_page_size.py` prüft die tatsächlichen 64-Bit-Bibliotheken
im fertigen Bundle. Zusätzlich wird das APK mit `zipalign -c -P 16 4` geprüft.

Die Release-Artefakte enthalten Prüfsummen, den Quellstand und `validation.json`.

- Jeweils 70 Tests für das Play- und das Direkt-Profil bestanden, ohne Fehler
  oder übersprungene Tests.
- Alle 2.023 Dateien des Binär-Quellstands wurden zwischen Workspace und obsi
  per SHA-256 verglichen.
- Alle drei verpackten ARM64-Bibliotheken bestehen die 16-KB-ELF-Prüfung; das
  erzeugte APK besteht zusätzlich die 16-KB-ZIP-Ausrichtungsprüfung.
- R8-Zuordnungsdatei und Emoji-Katalog sind im Bundle enthalten.
- 150 bestehende Lint-Fehler, keine zusätzlichen Fehler; keine NewApi- oder
  MissingPermission-Fehler.

Binär-Quellstand: `e94e4fe58528a6964656b6eb697ee6e13b2591df`.

Signiertes AAB, SHA-256:
`11547516f4f33f81a60286995afb14c9abca72e77e13b3b81d3ea55db5518785`.

Die funktionalen Tests prüfen unter anderem Medienimport, unveränderte
Quelldateien, Konflikte, Abbruch, unvollständige Dateien, Dateipfade,
Kamera-/Freigabe-URIs, Audio-Wiedergabe und die getrennten Systemaktionen zum
Öffnen und Annehmen eines Anrufs. Die Play- und Direkt-Profile werden getrennt
geprüft; Android-Builds entstehen auf obsi.

Mit Build 357 bestätigte der Nutzer Audioanrufe vom iPhone zum gesperrten
Android-Tablet sowie Videoanrufe von Android zum iPhone. Die vollständigen Audio-/Video-Gerätetests von Build 359 stehen noch aus. Ein Gerät mit nativen
16-KB-Speicherseiten stand für einen zusätzlichen Laufzeittest nicht bereit.

## Store-Status

Build 359 ist intern veröffentlicht und als Produktionsentwurf gespeichert.
Der Gerätetest von Build 358 zeigte den Initialisierungsfehler; Build 358 wird
nicht öffentlich eingereicht. Die Play-API erlaubt bei dieser noch nicht
öffentlich freigegebenen App nur Produktionsentwürfe; die erste Einreichung
muss in der Play Console erfolgen. Die Console ist für die Freigabe zugänglich.
Länder/Regionen und die Erklärung zur Vollbild-Anrufanzeige wurden dort bereits
gespeichert. Für die Vordergrunddienste werden die tatsächlichen Anruf- und
Backup-Funktionen erklärt und Demonstrationsvideos vorbereitet.

Die Einreichung darf erst nach erfolgreicher Bundle-Prüfung und vollständigen
Erklärungen erfolgen. Ein interner Release ist keine öffentliche Store-Freigabe.
Alpha-/Beta-Tracks und bestehende Testerzuordnungen werden nicht verändert.

[Interner Testlink](https://play.google.com/apps/internaltest/4699749040927697467).
Private API-Journale, Zugangsdaten und unbearbeitete Bildschirmaufnahmen liegen
außerhalb des Repositories und werden nicht als Release-Artefakte veröffentlicht.
