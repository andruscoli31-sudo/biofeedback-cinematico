# Biofeedback Cinematico – Architettura tecnica

Versione 0.3.0 · Android nativo (Kotlin) · minSdk 29 (Android 10) · targetSdk 34

## 1. Stato di avanzamento rispetto alle fasi del prompt

| Fase | Contenuto | Stato |
|---|---|---|
| 1 | Sensori, 3 assi, angoli, quiete, accel/decel, tono ↑/↓, vibrazione, soglie | **Completa** |
| 2 | Oscillazioni, velocità angolare, spostamento lineare stimato, grafici, registrazione, CSV | **Completa** (export CSV; Excel apribile da CSV, nessun `.xlsx` nativo) |
| 3 | Doppio smartphone (sincronizzazione, registrazione simultanea, confronto arti) | **Non implementata** – architettura predisposta (vedi §7) |
| 4 | Profili, variabilità, confronto sessioni, report | **Parziale**: profili ✔, variabilità/regolarità ✔, confronto fra due sessioni ✔ (grafico + tabella). Report PDF ✘ |

Non è stato possibile provare l'app su uno smartphone fisico nell'ambiente di sviluppo: la logica numerica è
verificata con 30 test (logica, suono e schermate) su dati sintetici (`app/src/test`), l'interfaccia compila e l'APK si genera, ma
**la prova sul dispositivo reale è il primo passo da fare** (vedi README, "Primo collaudo").

## 2. Librerie

| Libreria | Uso |
|---|---|
| Android SDK `SensorManager` | accelerometro (`TYPE_ACCELEROMETER`) e giroscopio (`TYPE_GYROSCOPE`) |
| Android SDK `AudioTrack` | sintesi in tempo reale del tono (PCM 16 bit, 44,1 kHz, bassa latenza) |
| Android SDK `Vibrator` / `VibrationEffect` | impulsi vibratori con ampiezza regolabile |
| Jetpack Compose + Material 3 | interfaccia (grafici disegnati con `Canvas`, nessuna libreria di grafici) |
| AndroidX Lifecycle ViewModel | stato dell'app, sopravvive alle rotazioni |
| Kotlin Coroutines | scrittura registrazioni su thread I/O senza bloccare i sensori |
| kotlinx.serialization (JSON) | profili, calibrazioni e metadati: modifica del comportamento **senza toccare il codice** |

Nessun permesso di rete, nessun accesso a internet: funzionamento interamente offline.
Permessi: `VIBRATE`, `HIGH_SAMPLING_RATE_SENSORS` (solo per > 200 Hz su Android 12+).

## 3. Moduli (package `com.biofeedback.kinematics`)

```
sensor/        SensorHub            registrazione listener, thread dedicato, accoppiamento acc+gyro
dsp/           Quat                 algebra dei quaternioni, angoli di Eulero
               OrientationFilter    fusione acc+gyro (Mahony, guadagno adattivo)
               QuietDetector        quiete con isteresi/tolleranza
               OscillationAnalyzer  conteggio, ampiezza, frequenza, regolarità
               LinearMotionEstimator velocità/spostamento + ZUPT + classificazione affidabilità
core/          KinematicsEngine     pipeline completa campione→KinematicState (pura, testabile)
               ChartBuffers         buffer circolari per i grafici in tempo reale
               Model                SensorSample, KinematicState, FeedbackEvent
config/        Config               modello dei profili (tutti i parametri, ciascuno con ON/OFF)
               DefaultProfiles      6 profili terapeutici + "Prova rapida"
               ProfileRepository    persistenza JSON
feedback/      FeedbackEngine       valuta soglie/regole → suono, vibrazione, indicatori
               ToneSynth            2 voci continue (accel ↑, decel ↓), campanella di quiete, segnali brevi, 3 timbri
               Haptics              impulsi vibratori
calibration/   Calibrator, Calibration   procedura guidata e rapporto JSON
recording/     SessionRecorder      raw.csv, processed.csv, events.csv, meta.json
               SessionRepository    elenco, caricamento, confronto, esportazione ZIP
ui/            Monitor, Profili (Settings), Calibrazione, Registrazioni, grafici, tema
MainViewModel  orchestrazione sensori → motore → feedback → registrazione
```

Flusso dei dati (thread dei sensori, ~200 Hz):

```
SensorHub ─► KinematicsEngine ─► FeedbackEngine ─► ToneSynth / Haptics
                  │                    │
                  │                    └─► eventi ─┐
                  └──────────────► SessionRecorder (coda → thread I/O)
                  └─ ogni 50 ms ─► LiveSnapshot (StateFlow) ─► UI Compose
```

### Il principio di progetto: comportamento programmabile
Nel codice non c'è alcuna soglia fissa. Il `FeedbackEngine` legge un `Profile` (JSON) contenente:
- `quiet`, `accel`, `decel`: i tre feedback principali, indipendenti;
- `rules`: elenco libero di **regole evento** (grandezza + confronto + soglia [+ soglia diversa per valori negativi],
  durata minima, ritardo, intervallo minimo, ripetizione, "solo durante il movimento", uscite: suono / vibrazione / visivo / nessuna);
- `general`: frequenza di campionamento, sensibilità, intensità sonora e vibratoria, soglia di oscillazione.

Ogni valore numerico è un `Param(value, enabled)`: interruttore ON/OFF indipendente. Aggiungere una nuova
*grandezza* osservabile richiede una riga in `Metric` e una in `metricValue()`; aggiungere regole, soglie o profili no.

## 4. Algoritmi

### 4.1 Fusione dei sensori (orientamento)
Filtro complementare non lineare **Mahony** su quaternione:
1. il giroscopio (bias sottratto, misurato in calibrazione) è integrato: `q̇ = ½ q ⊗ (0, ω + k·e)`;
2. l'accelerometro dà la direzione della gravità; l'errore `e = û × v̂` (misurata × stimata) corregge **roll e pitch**;
3. il guadagno `k` scende linearmente a 0 quando `| |a| − g |` supera 3 m/s²: durante accelerazioni dinamiche
   l'inclinazione si affida al giroscopio (testato: una spinta laterale di 6 m/s² sposta il pitch < 6°).

Angoli: `q_rel = q_ref⁻¹ ⊗ q`, con `q_ref` = posizione di partenza (azzeramento). Si riportano roll/pitch/yaw (Tait-Bryan ZYX),
l'**escursione totale** (angolo di rotazione di `q_rel`, indipendente dagli assi) e l'**angolo sull'asse principale**
(asse trovato in calibrazione).

### 4.2 Cinematica angolare
`|ω|` (°/s) da giroscopio filtrato (passa-basso τ = 20 ms); accelerazione angolare `|dω/dt|` e variazione della
velocità angolare `d|ω|/dt` (con segno: + accelera, − decelera), entrambe filtrate (τ = 50–80 ms).

### 4.3 Quiete
`QuietDetector`: quiete se `|a_lin| ≤ soglia_acc` **e** `|ω| ≤ soglia_gyro` per ≥ durata minima. L'uscita avviene solo oltre
`soglia × (1 + tolleranza)` (isteresi = tolleranza alle piccole oscillazioni fisiologiche). Ogni condizione può essere disattivata.

### 4.4 Accelerazione e decelerazione (biofeedback sonoro)
Grandezza selezionabile:
- **Angolare**: `d|ω|/dt` (°/s²) – raccomandata per segmenti che oscillano (arto inferiore, tronco);
- **Lineare**: componente dell'accelerazione lungo la direzione del moto (m/s²), con la direzione data da una velocità a memoria
  breve (integratore con perdita, τ = 1 s) usata solo per orientare l'asse, non per lo spostamento.

Il feedback è attivo solo se `x` è fra tolleranza minima e massima (`Band`); con la massima a fondo scala non c'è limite superiore.
La posizione nell'intervallo `n = (x − min)/(max − min) ∈ [0,1]` pilota il tono:
accelerazione `f = f_min + (f_max − f_min)·n` (ascendente), decelerazione `f = f_max − (f_max − f_min)·n` (discendente).
La frequenza è limitata in velocità di variazione (Hz/s, regolabile) e l'ampiezza ha rampe di 10 ms (niente click).

### 4.5 Oscillazioni
Zig-zag con isteresi sull'angolo dell'asse principale: un estremo vale solo se il segnale si è allontanato di ≥ soglia di oscillazione
(rumore sotto soglia non viene contato: test dedicato). Si ricavano numero, ampiezza picco-picco, frequenza (media degli ultimi 8 periodi)
e **regolarità** = 100·(1 − CV̄/0,5), con CV̄ media dei coefficienti di variazione di periodo e ampiezza (0 % se CV̄ ≥ 50 %).

### 4.6 Spostamento lineare stimato (con onestà)
1. accelerazione nel mondo: `a_w = R(q)·a_misurata − [0,0,g]` (g misurata in calibrazione), filtrata;
2. doppia integrazione `v += a·dt`, `p += v·dt` **solo tra due quiete**;
3. **ZUPT** (Zero-Velocity Update): a quiete rilevata `v = 0` e `p = 0`; a fine movimento la velocità residua (deriva) viene
   sottratta linearmente nel segmento e si ricalcola il percorso;
4. **incertezza** `σ ≈ ½·b·t²` (t = tempo dall'ultima quiete, `b` = bias efficace, 0,06–0,3 m/s², dal rumore misurato in calibrazione).

Classificazione, mostrata sempre accanto al valore:

| Classe | Criterio | Uso |
|---|---|---|
| **Attendibile** | σ ≤ 6 cm **e** σ ≤ 25 % del percorso | contata in "distanza attendibile" |
| **Incertezza elevata** | σ ≤ 50 cm | contata a parte in "distanza con incertezza elevata" |
| **Non disponibile** | oltre | valore mostrato "n/d", omesso dai grafici, non contato, non innesca regole |

La regola `DISPLACEMENT` non scatta mai quando la stima è non disponibile.

## 5. Limiti fisici delle misure (da leggere prima di usare i numeri)

1. **Distanza**: i MEMS di uno smartphone hanno bias e rumore tali che la doppia integrazione diverge come t². Con ZUPT i
   movimenti brevi (< ~1–2 s, tra due fermate) danno ordine di grandezza utile (nei test sintetici ±25 %), non una misura
   assoluta. Per distanze lunghe o movimenti continui (cammino) l'app dichiara l'incertezza o rifiuta la stima.
   Il percorso sul segmento tende comunque a **sovrastimare** (il rumore si somma in valore assoluto).
2. **Imbardata (yaw)**: senza magnetometro (non usato: disturbato da ferro/elettronica, inaffidabile al chiuso) la rotazione
   attorno alla verticale non è corretta e deriva (tipicamente alcuni °/min). Roll e pitch sono stabili; lo yaw è **relativo e a breve termine**.
3. **Inclinazione sotto accelerazione**: l'accelerometro non distingue gravità e accelerazione; durante movimenti rapidi
   il filtro si affida al giroscopio, e la componente di accelerazione "lineare" contiene un errore di inclinazione
   ≈ g·sin(errore) (0,5° ≈ 0,09 m/s²). Per questo le soglie di quiete non scendono sotto ~0,2 m/s².
4. **Angoli ≠ angoli articolari**: si misura l'orientamento del *segmento* a cui è fissato il telefono. L'angolo di
   un'articolazione richiede due sensori (fase 3) e un modello del giunto. Gli scivolamenti del supporto sulla cute sono artefatti.
5. **Frequenza e temporizzazione**: Android non garantisce la frequenza richiesta; l'app la misura e la mostra (controllo in calibrazione).
   La latenza sensore→suono è dell'ordine di 20–60 ms (buffer sensore + buffer audio), variabile per dispositivo.
6. **Deriva termica/bias del giroscopio**: stimato a ogni calibrazione; ripetere se il telefono si scalda o resta acceso a lungo.
7. **Strumento non certificato**: non è un dispositivo medico, non è clinicamente validato. Le misure vanno usate come
   supporto all'allenamento e alla ricerca esplorativa, con confronto contro un riferimento prima di qualsiasi uso clinico.

## 6. Dati registrati

Cartella `Android/data/com.biofeedback.kinematics/files/sessions/<aaaaMMgg_HHmmss>/` (visibile collegando il telefono al PC):

- `raw.csv` – t, accelerometro (m/s²), giroscopio (rad/s), campione per campione
- `processed.csv` – 22 colonne: angoli, velocità/accelerazione angolare, accelerazione lineare, jerk, velocità e spostamento stimati,
  incertezza, **affidabilità**, distanze attendibile/incerta, quiete, oscillazioni, ampiezza, frequenza, regolarità
- `events.csv` – inizio/fine degli eventi di feedback, valore, uscite
- `meta.json` – data, durata, dispositivo, versione Android, frequenza misurata, **profilo completo con tutte le soglie**,
  **rapporto di calibrazione**

Le calibrazioni sono salvate anche in `files/calibrations/` (privata dell'app).

## 7. Predisposizione alla fase 3 (due smartphone)

- `SensorSample` e `KinematicState` sono classi di dati senza dipendenze Android → serializzabili e trasmissibili così come sono.
- I timestamp sono `SensorEvent.timestamp` (clock monotono del dispositivo): per due telefoni serve la stima dell'offset
  di orologio (scambio di pacchetti ping/pong stile NTP, prendendo l'RTT minimo) e la correzione della deriva relativa.
- Trasporto proposto: Wi-Fi Direct / socket TCP sulla stessa rete locale (latenza più bassa e stabile del Bluetooth classico);
  protocollo: telefono "secondario" invia `KinematicState` decimati (25–50 Hz) + eventi, il "principale" li allinea per tempo e calcola
  differenze (escursione dx/sx, sfasamento temporale, simmetria). `SessionRecorder` è già per-dispositivo e `meta.json` è estendibile (`mode`).
- Gestione perdita connessione: heartbeat + indicatore di qualità sincronizzazione nella barra di stato del Monitor.
- Il `FeedbackEngine` accetta già uno `KinematicState` qualunque: un feedback "combinato" è una regola in più alimentata da una grandezza differenziale.

## 8. Test

`./gradlew :app:testDebugUnitTest` – 30 test JVM: quaternioni, convergenza dell'orientamento con bias del giroscopio,
robustezza a spinte dinamiche, isteresi della quiete (incluso parametro OFF), oscillazioni (regolari/irregolari/rumore),
spostamento noto con ZUPT, stima dichiarata non disponibile su movimenti lunghi, azzeramento angoli, tono ascendente/discendente,
indipendenza dei tre feedback, sensibilità, soglie negative separate, regole senza uscita (solo registro), "troppo lento" solo in movimento,
serializzazione dei profili, sintesi audio.

## Novità della versione 0.3.0

- **Quiete** (`ToneSynth.Bell`): squillo tipo sveglia di 0,7 s all'inizio, poi suono di campana continuo per tutta la quiete
  o per `soundDurationS` secondi. Tace entro circa 30 ms dalla fine della quiete.
- **Intervallo** (`Band`): sostituisce soglia e fondo scala. Fuori dall'intervallo il suono è spento.
- **Timbri** (`Timbre`): sinusoidale (predefinito), organo, archi. Le armoniche oltre la banda campionabile sono escluse.
- **Punto di velocità massima** (`PeakDetector`): il picco è confermato quando la velocità angolare cala dell'8 % (almeno 5 °/s),
  quindi il segnale arriva poco dopo il massimo vero. È un picco angolare, non della velocità lineare, che è solo una stima.
- **Predefiniti**: 200 Hz, 100–2000 Hz, onda sinusoidale.
- I profili salvati con la 0.2.0 non hanno l'intervallo: in quel caso si usano i valori predefiniti.
