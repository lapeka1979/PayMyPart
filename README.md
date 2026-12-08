# PayMyPart

Android-App zum Aufteilen von Rechnungen: Bon fotografieren, Positionen den Personen zuweisen, fertig.
Service, Mehrwertsteuer, Trinkgeld und Rabatte werden mit verteilt, alles centgenau.

## Installieren

Unter [Releases](../../releases/latest) auf **PayMyPart.apk** tippen und installieren.
Jeder Push auf `main` baut automatisch eine neue Version (GitHub Actions).

## Ablauf

1. **Bon scannen** – Dokumentscanner findet den Bon, zieht ihn gerade und schneidet zu (bis zu 4 Bilder für lange Bons).
   Alternativ Foto aus der Galerie oder manuelle Eingabe.
2. **Positionen prüfen** – unsichere Zeilen sind gelb markiert; die App prüft die Summe gegen den Bon.
3. **Personen** – zuletzt benutzte Namen lassen sich mit einem Tipp hinzufügen.
4. **Zuweisen** – Position antippen und Personen wählen (auch gewichtet, z. B. 2 : 1), oder Schnellmodus:
   Person wählen und alle ihre Positionen nacheinander antippen.
5. **Steuern & Gebühren** – Service anteilig/gleich/ignorieren, MwSt. enthalten oder obendrauf, Trinkgeld, Rabatt.
6. **Ergebnis** – wer zahlt wem wie viel, mit Aufschlüsselung; als Text teilen (z. B. WhatsApp).

## Texterkennung

Läuft kostenlos auf dem Handy (Google ML Kit), ohne Internet:

- Jedes Bild wird dreimal gelesen: Original, kontrastreiches Graubild, Schwarz-Weiß mit örtlicher Schwelle
  (für verblasste Thermobons). Der stimmigste Durchgang gewinnt.
- Wörter werden über ihre Position zu Zeilen zusammengesetzt, auch auf schiefen Fotos.
- Erkennt Mengen (`2 x`, `3 Stk x 0,65`), Pfand, Rabatte, Service, Trinkgeld, Steuertabellen (A/B),
  deutsche, englische, türkische und polnische Bons.
- Summenabgleich: Passt die Summe nicht, sucht die App die falsch gelesene Ziffer (z. B. 3↔8, 6↔8) und korrigiert sie,
  wenn das eindeutig ist.

Die Logik liegt in `app/src/main/java/de/paymypart/app/logic/` und ist mit Unit-Tests abgedeckt.

Weitere Ideen: [docs/ideen.md](docs/ideen.md)
