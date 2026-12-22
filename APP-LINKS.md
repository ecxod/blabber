# Einladungslinks auf xmpp.de – Android 3.1.16 (361)

Blabber erzeugt Kontakteinladungen unter `https://xmpp.de/i/<adresse>` und
Gruppeneinladungen unter `https://xmpp.de/j/<adresse>`. Android registriert diese
beiden Pfade auf `xmpp.de` als automatisch zu bestätigende App Links. Andere
Seiten der Website werden nicht als Einladungen verarbeitet. Der interne
Datenschutzlink zeigt auf `https://xmpp.de/android/datenschutz`.

Die Website liefert eine eigenständige Einladungsseite mit einem ausdrücklichen
`xmpp:`-Link und Installationslinks. `/.well-known/assetlinks.json` enthält die
geprüften Signaturen der Play-App und der bestehenden direkten Release-Signatur.
Google bestätigt die Domain-Zuordnung mit `linked: true`; die Datei wird direkt
als JSON ausgeliefert. Die Website-Änderung ist separat dokumentiert:
https://github.com/ecxod/xmpp-de/releases/tag/xmpp-de-2026.12.22-app-links.

Build auf obsi: beide Profile mit jeweils 85 erfolgreichen Tests, darunter sieben
Prüfungen für Einladungslinks und deren tatsächliche Manifest-Zuordnung. Acht
öffentliche HTTPS-Prüfungen und die PHP-Regressionsprüfungen sind erfolgreich.
Das signierte Bundle wurde auf Paketkennung, Version, Ziel-API 36, Mindest-API 24,
Play-Speicherprofil, eingebettete R8-Zuordnung und 16-KB-Kompatibilität geprüft.
Die 150 bestehenden Lint-Fehler nehmen nicht zu; keine NewApi-/MissingPermission-Fehler.

Binär-Quellstand: `31a811f7a8f8a9b883118ed04045034797f83764` (2.029 geprüfte Dateien).
AAB SHA-256: `6fa28fc501603c8012bf266d4dfe02972ebc2f968858c3cecf785c8538e7ff49`.

Die App-Kennung bleibt `de.xmpp.blabber`. Auf dem iPhone verwenden auch Haupt-App,
Share- und Benachrichtigungserweiterung sowie der aktive Blabber-Pushdienst die
neue Kennung. Der iPhone-Quellstand enthält eine zusätzliche Identitätsprüfung:
https://github.com/ecxod/blabber-ios/releases/tag/blabber-identity-audit-20261222.
