package com.biofeedback.kinematics.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biofeedback.kinematics.CalStep
import com.biofeedback.kinematics.MainViewModel
import com.biofeedback.kinematics.ui.theme.Pal

@Composable
fun CalibrationScreen(vm: MainViewModel) {
    val cal by vm.cal.collectAsStateWithLifecycle()
    val calInfo by vm.calInfo.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Panel("Calibrazione guidata") {
            Text("Da ripetere prima di ogni sessione e ogni volta che lo smartphone viene riposizionato.", color = Pal.text, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CalStep.values().forEach { st ->
                    Text(st.title, color = if (st == cal.step) Pal.accent else Pal.muted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                }
            }
            calInfo?.let { Note(it) }
        }

        when (cal.step) {
            CalStep.PLACEMENT -> Panel(CalStep.PLACEMENT.title) {
                Text(
                    "1. Fissare lo smartphone al segmento corporeo con il supporto dedicato, sul lato più piatto e stabile (es. faccia laterale della coscia).\n" +
                        "2. Evitare movimenti del supporto rispetto alla cute: ogni scorrimento altera le misure.\n" +
                        "3. Verificare che lo schermo sia orientato sempre nello stesso modo tra le sessioni (ripetibilità).\n" +
                        "4. Il paziente assume la posizione di partenza.",
                    color = Pal.text, fontSize = 14.sp
                )
                Button({ vm.calibrationGoTo(CalStep.AXES) }, Modifier.fillMaxWidth()) { Text("Fatto → Identificazione assi") }
            }

            CalStep.AXES -> Panel(CalStep.AXES.title) {
                Text(
                    "Premere AVVIA, quindi far eseguire per 6 s alcuni movimenti lenti e ampi nel piano principale dell'esercizio " +
                        "(es. flesso-estensione). L'app determina attorno a quale asse del telefono avviene il movimento, " +
                        "che sarà usato per angolo principale e oscillazioni.", color = Pal.text, fontSize = 14.sp
                )
                PhaseControls(cal.running, cal.progress, cal.message, cal.stepDone,
                    onStart = { vm.calibrationStartPhase(false) },
                    onNext = { vm.calibrationGoTo(CalStep.ZERO) })
            }

            CalStep.ZERO -> Panel(CalStep.ZERO.title) {
                Text(
                    "Riportare il segmento nella POSIZIONE DI PARTENZA e mantenerlo perfettamente fermo per 4 s. " +
                        "Verranno: azzerati gli angoli, misurato il bias del giroscopio, il modulo della gravità e il rumore " +
                        "(da cui si ricavano le soglie di quiete suggerite).", color = Pal.text, fontSize = 14.sp
                )
                PhaseControls(cal.running, cal.progress, cal.message, cal.stepDone,
                    onStart = { vm.calibrationStartPhase(true) },
                    onNext = { vm.calibrationVerify() })
            }

            CalStep.VERIFY -> {
                val r = cal.record
                Panel(CalStep.VERIFY.title) {
                    if (r == null) Text("Nessun dato", color = Pal.muted)
                    else {
                        Text(if (r.passed) "✔ Calibrazione superata" else "✖ Alcuni controlli non sono superati",
                            color = if (r.passed) Pal.ok else Pal.warn, fontSize = 16.sp)
                        r.checks.forEach {
                            Text((if (it.ok) "✔ " else "✖ ") + it.name + " — " + it.detail,
                                color = if (it.ok) Pal.text else Pal.warn, fontSize = 13.sp)
                        }
                        Note("Asse principale: ${r.axisName} · gravità ${fmt(r.gravityMs2, 2)} m/s² · rumore gyro ${fmt(r.gyroNoiseDegS, 2)} °/s · " +
                            "soglie quiete suggerite: ${fmt(r.suggestedQuietAcc, 2)} m/s², ${fmt(r.suggestedQuietGyro, 1)} °/s")
                        Note("Rapporto salvato in JSON e allegato a ogni registrazione successiva.")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ vm.applySuggestedQuiet() }, Modifier.weight(1f)) { Text("Applica soglie quiete") }
                            Button({ vm.calibrationReset() }, Modifier.weight(1f)) { Text("Nuova calibrazione") }
                        }
                    }
                }
            }
        }
        if (cal.step != CalStep.PLACEMENT && cal.step != CalStep.VERIFY)
            OutlinedButton({ vm.calibrationReset() }) { Text("Ricomincia") }
    }
}

@Composable
private fun PhaseControls(running: Boolean, progress: Float, message: String, done: Boolean, onStart: () -> Unit, onNext: () -> Unit) {
    if (running || done) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    if (message.isNotBlank()) Text(message, color = if (done) Pal.accent else Pal.muted, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onStart, Modifier.weight(1f), enabled = !running) { Text(if (done) "Ripeti" else "AVVIA") }
        Button(onNext, Modifier.weight(1f), enabled = done && !running) { Text("Avanti") }
    }
}
