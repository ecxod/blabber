# Anrufbenachrichtigungen auf Android prüfen

Wenn ein Anruf im geöffneten Blabber-Chat angenommen werden kann, bei minimierter
App aber nur nachträglich als verpasst erscheint, auch die Benachrichtigungen
für den einzelnen Kontakt prüfen. Die allgemeine Kategorie „Anrufe“ und die
Freigabe für Vollbildanzeigen reichen nicht aus, wenn für diesen Kontakt ein
eigener Anrufkanal eingerichtet ist.

## Einstellungen für den betroffenen Kontakt

1. In Blabber die Kontaktdetails des Anrufers öffnen.
2. Wenn individuelle Benachrichtigungen bereits verwendet werden, im Menü
   „Anrufeinstellungen“ öffnen. Auf Englisch heißt der Eintrag
   „Incoming calls notification settings“.
3. Auf der Android-Seite Benachrichtigungen zulassen und die hörbare Variante
   auswählen. Bei der rumänischen Lenovo-Oberfläche heißt sie „Prestabilite“;
   „Silențios“ ist die stumme Variante.
4. Die Bildschirmeinblendung einschalten. Auf dem untersuchten Lenovo-Tablet
   heißt der Schalter „Evidențiere pe ecran“. Einen Klingelton auswählen und
   die Anzeige auf dem Sperrbildschirm prüfen.
5. Zusätzlich unter Blabber → Einstellungen → Benachrichtigungen →
   „Eingehende Anrufe im Vollbild“ die Android-Freigabe kontrollieren.
6. Blabber mit Home minimieren und von einem zweiten Gerät anrufen. Hörbares
   Klingeln, Anrufanzeige und Annehmen prüfen; anschließend mit gesperrtem
   Bildschirm wiederholen.

Keine Benachrichtigungskanäle löschen oder durch neue IDs ersetzen, um
Android-Einstellungen zu umgehen. Die Einstellung im bestehenden Kanal
korrigieren. Andere Kontakte und Nachrichtenkanäle dabei unverändert lassen.

## Befund vom 21. Dezember 2026

Untersucht: Lenovo Idea Tab TB336FU mit Android 16 und Blabber 3.1.11 (356),
Gegenstelle iPhone mit Blabber 7.7.1 (148).

- Android hatte Benachrichtigungen, Mikrofon und Vollbild-Anrufanzeigen erlaubt;
  „Nicht stören“ war ausgeschaltet.
- Der allgemeine Kanal für eingehende Anrufe hatte hohe Wichtigkeit (4).
- Der tatsächlich verwendete individuelle Anrufkanal stand dagegen auf
  minimaler Wichtigkeit (1), „Silențios“ und „Minimizează“.
- Bei einem beobachteten Versuch antwortete Android 30 Sekunden nach dem
  Anrufvorschlag mit einer Ablehnung; die Signalisierung erreichte die App.
- Im bestehenden Kontaktkanal wurden die hörbare Variante und die
  Bildschirmeinblendung aktiviert. Android bestätigte danach Wichtigkeit 4.
- Nach der Korrektur bestätigte der Gerätetest mit minimierter Android-App
  hörbares Klingeln und die sichtbare Anrufanzeige. Die Android-Diagnose zeigte
  den eingehenden Anruf im individuellen Kanal mit Wichtigkeit HIGH,
  Klingelton und ohne Unterdrückung visueller Effekte.
- Der anschließende Gerätetest mit gesperrtem Tablet bestätigte Klingeln,
  Anrufanzeige, Annehmen und beidseitige Audioübertragung.

Dies ist eine Korrektur der Geräteeinstellung; dafür ist kein neuer App-Build
erforderlich. Beide Tests erfolgten nach Minimieren beziehungsweise Sperren;
ein erzwungenes Beenden der App wurde damit nicht geprüft.
