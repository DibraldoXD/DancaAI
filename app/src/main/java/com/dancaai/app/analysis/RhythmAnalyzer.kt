package com.dancaai.app.analysis

import com.dancaai.app.data.model.RhythmJudgement
import com.dancaai.app.data.model.RhythmMetrics
import com.dancaai.app.data.model.RhythmTiming
import kotlin.math.abs

/**
 * Compara as pisadas do praticante com a grade de batidas do metrônomo.
 *
 * O julgamento é de fase, não de contagem: cada pisada é medida até a batida mais
 * próxima da grade, o que torna o módulo indiferente a quantos tempos do compasso
 * não recebem passo. A pisada vem do [FootStepTimer] (o pé que se moveu e parou), e
 * não da troca de peso pela razão do quadril, que na base 1 chegou 150–375 ms atrasada
 * e perdeu um terço das trocas.
 *
 * O tempo de pausa do compasso, quando informado em [onBeat], não serve de referência:
 * nele não há passo, então uma pisada perto dele é um 3 atrasado ou um 1 adiantado.
 * Comparada com a pausa, sairia "no tempo" ou com o desvio errado.
 *
 * Todos os instantes estão na base de `SystemClock.uptimeMillis`: a batida chega
 * com o instante audível estimado pelo Metronome, e a pisada com o instante de
 * captura do frame, não o da inferência.
 */
class RhythmAnalyzer(
    private val toleranceFraction: Float = DEFAULT_TOLERANCE_FRACTION,
) {
    companion object {
        /**
         * Tolerância como fração do intervalo entre batidas — ±15% equivale a
         * ±75 ms a 120 BPM. Proporcional em vez de fixa em ms para não ficar
         * severa demais em andamento lento. É um limiar a calibrar nas sessões
         * piloto (atividade A.3.3 do cronograma).
         */
        const val DEFAULT_TOLERANCE_FRACTION = 0.15f

        /**
         * Passada esta distância da última batida conhecida, a grade é
         * considerada vencida e nada é julgado. Cobre o caso de o praticante
         * continuar dançando depois de desligar o metrônomo.
         */
        private const val MAX_BEAT_AGE_FACTOR = 2
    }

    private var lastBeatUptimeMs: Long? = null
    private var beatIntervalMs: Long? = null
    private var lastBeatIndex = 0
    private var beatsPerBar = 0
    private var pauseBeatIndex: Int? = null
    private var lastTransitionUptimeMs: Long? = null

    private var onTime = 0
    private var early = 0
    private var late = 0
    private var absOffsetSumMs = 0L
    private var transitionIntervalSumMs = 0L
    private var transitionIntervalCount = 0

    /**
     * Registra uma batida. [beatIndex], [beatsPerBar] e [pauseBeatIndex] são opcionais:
     * sem eles todas as batidas valem como referência.
     */
    fun onBeat(
        audibleAtUptimeMs: Long,
        intervalMs: Long,
        beatIndex: Int = 0,
        beatsPerBar: Int = 0,
        pauseBeatIndex: Int? = null,
    ) {
        lastBeatUptimeMs = audibleAtUptimeMs
        beatIntervalMs = intervalMs.takeIf { it > 0 }
        lastBeatIndex = beatIndex
        this.beatsPerBar = beatsPerBar
        this.pauseBeatIndex = pauseBeatIndex.takeIf { beatsPerBar > 1 }
    }

    /**
     * Julga uma pisada. Devolve nulo quando não há grade de batidas válida —
     * metrônomo desligado ou parado há tempo demais.
     */
    fun onStep(atUptimeMs: Long): RhythmJudgement? {
        lastTransitionUptimeMs?.let { previous ->
            val delta = atUptimeMs - previous
            if (delta > 0) {
                transitionIntervalSumMs += delta
                transitionIntervalCount++
            }
        }
        lastTransitionUptimeMs = atUptimeMs

        val beat = lastBeatUptimeMs ?: return null
        val interval = beatIntervalMs ?: return null
        if (atUptimeMs - beat > interval * MAX_BEAT_AGE_FACTOR) return null

        // Distância até a batida mais próxima da grade, que pode ser a seguinte: um
        // passo adiantado acontece antes de ela soar, e aí o desvio é negativo. As
        // candidatas cobrem uma batida para cada lado, para que, descartada a pausa,
        // ainda haja vizinhas dos dois lados.
        val elapsed = atUptimeMs - beat
        val base = Math.floorDiv(elapsed, interval)
        val offsetMs = (base - 1..base + 2)
            .filter { !isPause(it) }
            .map { n -> elapsed - n * interval }
            .minByOrNull { abs(it) }
            ?: return null

        val timing = when {
            abs(offsetMs) <= (interval * toleranceFraction).toLong() -> RhythmTiming.ON_TIME
            offsetMs < 0 -> RhythmTiming.EARLY
            else -> RhythmTiming.LATE
        }

        when (timing) {
            RhythmTiming.ON_TIME -> onTime++
            RhythmTiming.EARLY -> early++
            RhythmTiming.LATE -> late++
        }
        absOffsetSumMs += abs(offsetMs)

        return RhythmJudgement(timing, offsetMs)
    }

    /** A batida [n] intervalos depois da última ouvida é o tempo de pausa do compasso? */
    private fun isPause(n: Long): Boolean {
        val pause = pauseBeatIndex ?: return false
        val index = Math.floorMod(lastBeatIndex + n, beatsPerBar.toLong()).toInt()
        return index == pause
    }

    fun snapshot(): RhythmMetrics = RhythmMetrics(
        onTimeTransitions = onTime,
        earlyTransitions = early,
        lateTransitions = late,
        absOffsetSumMs = absOffsetSumMs,
        transitionIntervalSumMs = transitionIntervalSumMs,
        transitionIntervalCount = transitionIntervalCount,
    )

    fun reset() {
        lastBeatUptimeMs = null
        beatIntervalMs = null
        lastBeatIndex = 0
        beatsPerBar = 0
        pauseBeatIndex = null
        lastTransitionUptimeMs = null
        onTime = 0
        early = 0
        late = 0
        absOffsetSumMs = 0L
        transitionIntervalSumMs = 0L
        transitionIntervalCount = 0
    }
}
