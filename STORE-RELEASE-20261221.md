# Google Play: Blabber 3.1.13 (358)

Diese Version bereitet die erste öffentliche Google-Play-Freigabe vor. Der
Produktionsrelease bleibt bis zum Abschluss der Berechtigungserklärungen und
der Store-Prüfung ein Entwurf. Interne Tester können die bisher veröffentlichten
Testversionen weiter verwenden.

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
Die funktionalen Tests prüfen unter anderem Medienimport, unveränderte
Quelldateien, Konflikte, Abbruch, unvollständige Dateien, Dateipfade,
Kamera-/Freigabe-URIs, Audio-Wiedergabe und die getrennten Systemaktionen zum
Öffnen und Annehmen eines Anrufs. Die Play- und Direkt-Profile werden getrennt
geprüft; Android-Builds entstehen auf obsi.

Mit Build 357 bestätigte der Nutzer Audioanrufe vom iPhone zum gesperrten
Android-Tablet sowie Videoanrufe von Android zum iPhone. Ein Gerätetest der
zusätzlichen Änderungen aus Build 358 steht noch aus. Ein Gerät mit nativen
16-KB-Speicherseiten stand für einen zusätzlichen Laufzeittest nicht bereit.

## Store-Status

Build 357 wurde am 21. Dezember 2026 intern veröffentlicht und als
Produktionsentwurf gespeichert. Die Play-API erlaubt bei dieser noch nicht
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
