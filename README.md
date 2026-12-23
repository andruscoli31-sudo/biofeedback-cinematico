# Biofeedback Cinematico (Android)

App Android nativa (Kotlin + Jetpack Compose) per misurare il movimento di un segmento corporeo con i sensori
dello smartphone e restituire biofeedback sonoro, vibratorio e visivo con soglie programmabili dal fisioterapista.

- Architettura, algoritmi e **limiti fisici delle misure**: `docs/ARCHITETTURA.md`
- Stato: **fasi 1 e 2 complete**, fase 3 (doppio smartphone) non implementata, fase 4 parziale (vedi documento)
- Android 10 (API 29) o successivo, nessun permesso di rete, funziona offline

---

## A. Installare l'app sul telefono SENZA compilare nulla (solo l'APK)

Il file `BiofeedbackCinematico-0.3.0.apk` è già compilato.

1. Copiare il file `BiofeedbackCinematico-0.3.0.apk` sul telefono (cavo USB, Google Drive, e-mail a se stessi…).
2. Sul telefono aprire l'app **File** (o "I miei file"), toccare il file `.apk`.
3. Android chiede di consentire l'installazione da questa fonte: toccare **Impostazioni**, attivare **Consenti da questa fonte**, tornare indietro.
4. Se è già installata la versione 0.2.0, prima esportare le registrazioni da conservare (scheda Registrazioni) e disinstallarla: Android rifiuta l'aggiornamento perché la chiave di firma è cambiata. Dalla 0.3.0 in poi basta installare sopra.
   Toccare **Installa**. Se compare l'avviso di Play Protect ("app non riconosciuta"), toccare **Installa comunque**:
   è normale, l'APK è firmato con la chiave di debug e non proviene dal Play Store.
5. Aprire **Biofeedback Cinematico** dal menu delle app.

## B. Compilare il progetto con Android Studio (consigliato per modificare il codice)

### B1. Strumenti da installare (una volta sola)
1. Scaricare **Android Studio** da https://developer.android.com/studio (versione stabile più recente) e installarlo con le opzioni predefinite.
   Android Studio include già Java (JDK) e Gradle: non serve installare altro.
2. Al primo avvio lasciare che scarichi l'**Android SDK** (accettare le licenze con "Accept" e attendere la fine; servono alcuni GB).

### B2. Aprire il progetto
1. Decomprimere `BiofeedbackCinematico-progetto.zip` in una cartella, per esempio `C:\Progetti\` (Windows) o `~/Progetti/` (Mac/Linux).
   Si ottiene la cartella `BiofeedbackCinematico` che contiene `settings.gradle.kts`, `app`, `docs`…
2. In Android Studio: **File → Open…**, selezionare la cartella `BiofeedbackCinematico` (quella con `settings.gradle.kts`), premere **OK**.
3. Se chiede "Trust project", scegliere **Trust Project**.
4. Attendere la barra di avanzamento in basso ("Gradle sync"): la prima volta scarica le librerie e può richiedere alcuni minuti.
   Se compare "Install missing SDK platform" (Android 14 / API 34), cliccare il link e confermare.

### B3. Preparare il telefono per l'esecuzione da cavo
1. **Impostazioni → Info sul telefono** → toccare 7 volte **Numero di build**: compare "Sei uno sviluppatore".
2. **Impostazioni → Sistema → Opzioni sviluppatore** → attivare **Debug USB**.
3. Collegare il telefono al computer con un cavo USB (dati, non solo ricarica) e, sul telefono, toccare **Consenti** alla richiesta "Consentire il debug USB?".

### B4. Avviare
1. In Android Studio, nella barra in alto, accanto al triangolo verde ▶ deve comparire il nome del telefono. Se non compare, riscollegare il cavo.
2. Premere ▶ (**Run 'app'**). L'app viene compilata, installata e aperta.

### B5. Compilare solo l'APK da terminale (facoltativo)
Aprire in Android Studio la scheda **Terminal** (in basso) – si apre già nella cartella del progetto – e digitare:
- Windows: `gradlew.bat assembleDebug`
- Mac/Linux: `./gradlew assembleDebug`

Premere Invio. Alla fine (`BUILD SUCCESSFUL`) l'APK si trova in `app/build/outputs/apk/debug/app-debug.apk`.
Per eseguire i test automatici: `gradlew.bat testDebugUnitTest` (Windows) oppure `./gradlew testDebugUnitTest`.

---

## C. Primo collaudo (da fare prima di qualunque uso con i pazienti)

L'app non è stata provata su un telefono reale durante lo sviluppo. Provare in quest'ordine:

1. Aprire l'app → scheda **Monitor** → **Avvia**. A telefono fermo il riquadro in alto diventa blu, "In quiete"; a destra compare la frequenza reale (circa 200 Hz).
2. Con il profilo predefinito "Prova rapida": ruotare il telefono rapidamente → si sente un tono che **sale** mentre la rotazione accelera e un tono che **scende** mentre rallenta; al punto di velocità massima un segnale breve; a telefono fermo uno squillo di campanella e poi un suono continuo finché non ci si muove.
   Se la rotazione è molto brusca e supera la tolleranza massima il tono tace: è voluto (zona rossa).
3. Scheda **Calibrazione** → seguire i 4 passi con il telefono fissato al segmento. Alla fine tutti i controlli devono essere ✔.
4. Verificare le misure contro un riferimento semplice: ruotare il telefono di 90° appoggiandolo a uno spigolo di tavolo → "Escursione angolare" ≈ 90°.
5. Per lo spostamento lineare: spostare il telefono di 30 cm in 1 s e fermarlo. L'ordine di grandezza deve essere corretto; il valore è sempre accompagnato dall'etichetta di affidabilità. **Non** usarlo per misure assolute di distanza.
6. Se si sente un ritardo o scatti nel suono, o la frequenza misurata è molto inferiore a quella richiesta, abbassare a 50 Hz in **Profili → Sensori e sensibilità** e segnalarlo.

## D. Come si usa

| Scheda | Funzione |
|---|---|
| **Monitor** | Avvia/Arresta sensori, ● Registra, Azzera angoli, accensione rapida dei quattro feedback, misure selezionabili ("Scegli misure"), grafici in tempo reale (accelerazione, velocità angolare, angolo, spostamento, oscillazioni), ultimi eventi |
| **Calibrazione** | Procedura guidata a 4 passi, rapporto salvato e allegato alle registrazioni |
| **Profili** | Scelta/duplicazione/ripristino profili; intervalli a due cursori, frequenze, timbro, prova dei suoni (♪ Ascolta); regole evento personalizzate |
| **Registrazioni** | Elenco, grafici, **confronto A/B** di due sessioni con tabella riassuntiva, esportazione ZIP (CSV + meta.json), eliminazione |

Colori: **blu** = quiete · **verde** = movimento entro i parametri · **ambra** = evento segnalato. Nelle barre a gradini: **verde** = attiva il feedback · **giallo** = tollerato · **rosso** = escluso.

Note d'uso:
- L'app tiene lo schermo acceso e **ferma i sensori quando esce dal primo piano** (risparmio energetico, nessun suono in background). Una registrazione in corso viene salvata.
- Il volume del telefono (contenuti multimediali) determina il volume massimo del tono; "Volume" è la frazione di quel volume.
- Distanza/spostamento: leggere sempre la dicitura *attendibile / incertezza elevata / non disponibile*.

## E. Dove sono i file registrati
Collegando il telefono al PC: `Memoria interna → Android → data → com.biofeedback.kinematics → files → sessions → <data_ora>`.
(Alcune versioni di Android nascondono `Android/data` ai file manager del telefono: usare il pulsante **Esporta** nella scheda Registrazioni, che crea uno ZIP condivisibile.)
Aprire i `.csv` con Excel: separatore virgola, punto decimale.

## F. Struttura del progetto
```
settings.gradle.kts, build.gradle.kts, gradle/, gradlew(.bat)   build Gradle (wrapper 8.9, AGP 8.5.2, Kotlin 2.0.21)
app/src/main/java/com/biofeedback/kinematics/   codice (moduli: sensor, dsp, core, config, feedback, calibration, recording, ui)
app/src/test/                                   test unitari
docs/ARCHITETTURA.md                            architettura, algoritmi, limiti fisici, predisposizione fase 3
strumenti/registra.mjs                           scrive gli aggiornamenti sulla Lavagna Condivisa
```

Avvertenza: strumento di supporto all'allenamento e alla ricerca; non è un dispositivo medico certificato né clinicamente validato.
