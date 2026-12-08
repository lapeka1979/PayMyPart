# PayMyPart

- Android, Kotlin, Jetpack Compose, ML Kit. Build und Tests laufen in GitHub Actions (`.github/workflows/build.yml`),
  jeder Push auf `main` erzeugt ein Release mit `PayMyPart.apk`.
- Reine Logik (ohne Android) in `app/src/main/java/de/paymypart/app/logic/`: `ReceiptParser` (Bon lesen),
  `SplitCalculator` (centgenau aufteilen). Änderungen dort immer mit Unit-Test in `app/src/test/`.
- Texte in der App auf Deutsch, einfach formuliert.
- Keine kostenpflichtigen Dienste ohne Absprache (KI-Erkennung steht in `docs/ideen.md`).
