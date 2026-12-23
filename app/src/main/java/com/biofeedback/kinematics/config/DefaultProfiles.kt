package com.biofeedback.kinematics.config

object DefaultProfiles {

    private fun off(q: QuietConfig = QuietConfig()) = q.copy(enabled = false)

    fun all(): List<Profile> = listOf(
        Profile(
            id = "builtin-demo", name = "Prova rapida (tutti i feedback)", builtIn = true,
            description = "Quiete + accelerazione (tono ascendente) + decelerazione (tono discendente) sul movimento angolare. Ideale per provare il sistema.",
            quiet = QuietConfig(enabled = true),
            accel = DynamicsConfig(enabled = true, source = DynSource.ANGULAR, threshold = Param(150f), fullScale = Param(600f)),
            decel = DynamicsConfig(enabled = true, source = DynSource.ANGULAR, threshold = Param(150f), fullScale = Param(600f))
        ),
        Profile(
            id = "builtin-quiet", name = "Controllo della quiete", builtIn = true,
            description = "Segnala il raggiungimento della quiete e il suo mantenimento per 5 s.",
            quiet = QuietConfig(enabled = true, minDurationMs = Param(1000f)),
            rules = listOf(
                EventRule(name = "Quiete mantenuta 5 s", metric = Metric.QUIET_TIME, threshold = 5f,
                    minDurationMs = Param(0f, false), toneHz = 990f, beepMs = 300f,
                    out = OutputSel(sound = true, vibration = true, visual = true)),
                EventRule(name = "Movimento involontario (> 25 °/s)", metric = Metric.ANG_VEL, threshold = 25f,
                    minDurationMs = Param(150f), out = OutputSel(sound = true, vibration = false, visual = true), toneHz = 330f)
            )
        ),
        Profile(
            id = "builtin-osc", name = "Controllo delle oscillazioni", builtIn = true,
            description = "Conta le oscillazioni e segnala ampiezze eccessive o scarsa regolarità.",
            general = GeneralConfig(oscMinAmplitudeDeg = Param(3f)),
            quiet = off(),
            rules = listOf(
                EventRule(name = "Oscillazione troppo ampia", metric = Metric.OSC_AMPLITUDE, threshold = 20f,
                    minDurationMs = Param(0f, false), cooldownMs = Param(1000f)),
                EventRule(name = "Oscillazione troppo veloce", metric = Metric.OSC_FREQUENCY, threshold = 2f,
                    minDurationMs = Param(500f), out = OutputSel(true, false, true)),
                EventRule(name = "Regolarità raggiunta (> 80 %)", metric = Metric.REGULARITY, threshold = 80f,
                    minDurationMs = Param(1000f), cooldownMs = Param(5000f), toneHz = 1200f,
                    out = OutputSel(true, true, true))
            )
        ),
        Profile(
            id = "builtin-fluency", name = "Controllo della fluidità", builtIn = true,
            description = "Tono ascendente/discendente su accelerazione/decelerazione angolare + segnalazione di scatti improvvisi.",
            quiet = off(),
            accel = DynamicsConfig(enabled = true, source = DynSource.ANGULAR, threshold = Param(120f), fullScale = Param(500f)),
            decel = DynamicsConfig(enabled = true, source = DynSource.ANGULAR, threshold = Param(120f), fullScale = Param(500f)),
            rules = listOf(
                EventRule(name = "Scatto improvviso", metric = Metric.JERK, threshold = 40f,
                    minDurationMs = Param(30f), out = OutputSel(false, true, true)),
                EventRule(name = "Movimento poco regolare (< 50 %)", metric = Metric.REGULARITY, comparator = Comparator.BELOW,
                    threshold = 50f, minDurationMs = Param(1500f), onlyWhileMoving = true, cooldownMs = Param(4000f),
                    out = OutputSel(false, false, true))
            )
        ),
        Profile(
            id = "builtin-speed", name = "Controllo della velocità", builtIn = true,
            description = "Segnala movimenti troppo rapidi o troppo lenti (velocità angolare).",
            quiet = off(),
            rules = listOf(
                EventRule(name = "Movimento troppo rapido", metric = Metric.ANG_VEL, threshold = 90f,
                    minDurationMs = Param(100f), toneHz = 1500f),
                EventRule(name = "Movimento troppo lento", metric = Metric.ANG_VEL, comparator = Comparator.BELOW,
                    threshold = 10f, minDurationMs = Param(800f), onlyWhileMoving = false,
                    toneHz = 300f, out = OutputSel(true, false, true))
            )
        ),
        Profile(
            id = "builtin-angular", name = "Controllo del movimento angolare", builtIn = true,
            description = "Soglie di escursione diverse per movimento positivo (es. flessione) e negativo (es. estensione).",
            quiet = off(),
            rules = listOf(
                EventRule(name = "Escursione oltre il limite", metric = Metric.ANGLE_PRIMARY, threshold = 45f,
                    negThreshold = Param(20f, true), minDurationMs = Param(100f), toneHz = 1000f),
                EventRule(name = "Escursione totale > 60°", metric = Metric.TILT, threshold = 60f,
                    out = OutputSel(true, true, true), toneHz = 1400f)
            )
        ),
        Profile(
            id = "builtin-linear", name = "Controllo del movimento lineare", builtIn = true,
            description = "Accelerazione/decelerazione lineare e segnalazione dello spostamento stimato (solo se attendibile).",
            quiet = QuietConfig(enabled = true, minDurationMs = Param(500f)),
            accel = DynamicsConfig(enabled = true, source = DynSource.LINEAR, threshold = Param(1.0f), fullScale = Param(4f)),
            decel = DynamicsConfig(enabled = true, source = DynSource.LINEAR, threshold = Param(1.0f), fullScale = Param(4f)),
            rules = listOf(
                EventRule(name = "Spostamento raggiunto (0,30 m)", metric = Metric.DISPLACEMENT, threshold = 0.3f,
                    minDurationMs = Param(0f, false), cooldownMs = Param(2000f), toneHz = 1200f)
            )
        )
    )
}
