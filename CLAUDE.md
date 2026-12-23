# Biofeedback Cinematico: istruzioni per Claude Code

App Android (Kotlin, Jetpack Compose) di biofeedback sonoro del movimento. Sulla Lavagna Condivisa il progetto si chiama «Sonificazione gait».

- Leggere `README.md` e `docs/ARCHITETTURA.md` per la struttura.
- Interfaccia in italiano, parole semplici.
- Prima di ogni commit: `./gradlew :app:testDebugUnitTest`.
- Il repository è pubblico: mai registrazioni di pazienti, chiavi o dati personali.
- A ogni versione consegnata aumentare `versionCode` e `versionName` in `app/build.gradle.kts`.

## Lavagna Condivisa
Alla fine di ogni sessione in cui hai cambiato qualcosa, esegui:
`node strumenti/registra.mjs "Cosa è stato fatto, in una frase semplice" --progetto "Sonificazione gait"`
Scrivi per una persona non esperta, senza termini tecnici e senza dati personali.
