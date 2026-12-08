# Ideen für später

## KI-Erkennung (optional, kostenpflichtig)

Für sehr schlechte oder handgeschriebene Bons ein Bildmodell (z. B. Gemini Flash, Claude) als zusätzlicher Weg:

- Foto geht an die KI, Antwort kommt direkt als strukturierte Positionen (Name, Menge, Preis, Steuersatz).
- Der API-Schlüssel darf **nicht** in die App: kleiner Weiterleitungs-Server (Cloudflare Worker oder PHP auf eigenem Webspace).
- Kosten: Bruchteile eines Cents bis wenige Cent je Bon; bei Veröffentlichung Begrenzung je Gerät.
- Nur auf Wunsch und mit Hinweis zum Datenschutz.
- ML Kit bleibt als kostenloser Weg ohne Internet.

## Weitere Funktionen

1. Mehrere Fotos kurz nacheinander kombinieren (gegen Spiegelungen und Unschärfe)
2. Live-Hinweise beim Fotografieren („näher ran“, „Bon glätten“), automatisches Auslösen
3. Lernen aus Korrekturen („Kafe Cr.“ → „Kaffee Crema“) je Geschäft
4. PDF und E-Bons einlesen
5. Live-Link/QR-Code: jeder tippt am eigenen Handy an, was er hatte (braucht Server)
6. Gruppen (WG, Urlaub) mit Salden über mehrere Bons und Schuldenvereinfachung
7. Währungsumrechnung mit Tageskurs
8. PayPal-Links, Wero, EPC-QR-Code für Überweisungen
9. Abhaken, wer bezahlt hat, mit Erinnerung
10. Verlauf mit Suche, Export als CSV/PDF
11. Widget: Bon direkt vom Startbildschirm scannen
12. Neuigkeiten-Fenster nach Updates (wie im Schichtkalender)
