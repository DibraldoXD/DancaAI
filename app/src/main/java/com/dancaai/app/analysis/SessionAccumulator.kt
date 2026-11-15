package com.dancaai.app.analysis

import com.dancaai.app.PostureIssue
import com.dancaai.app.PostureResult
import com.dancaai.app.WeightInfo
import com.dancaai.app.analysis.movement.MovementMode
import com.dancaai.app.data.model.RhythmJudgement
import com.dancaai.app.data.model.SessionMetrics

/**
 * Acumula as saídas dos módulos de análise ao longo de uma sessão.
 *
 * Recebe um [PostureResult] por frame, o estado corrente do StepCounter e os
 * eventos de ritmo, e entrega as contagens brutas gravadas ao encerrar o treino.
 * Não calcula pontuação: a fórmula de score entra depois da coleta com
 * praticantes.
 */
class SessionAccumulator(
    private val rhythm: RhythmAnalyzer = RhythmAnalyzer(),
) {
    private var poseFrames = 0
    private var goodPostureFrames = 0
    private val postureIssueCounts = mutableMapOf<PostureIssue, Int>()

    // O StepCounter mantém os contadores acumulados da sessão e reemite os totais
    // a cada frame — aqui o valor é substituído, nunca somado, senão contaria
    // a mesma transição uma vez por frame.
    private var correctTransitions = 0
    private var errorTransitions = 0

    // Mesmo contrato do peso: o ChallengeDirector mantém o placar acumulado da
    // sessão e o reemite a cada decisão, então aqui o valor é substituído, nunca
    // somado — somar contaria a mesma sequência uma vez por decisão.
    private var movementMode: MovementMode? = null
    private var movementHits = 0
    private var movementMisses = 0

    fun onPosture(result: PostureResult) {
        when (result) {
            // Sem pose válida não há o que avaliar; o frame fica fora do denominador
            // para não penalizar o usuário por ter saído do enquadramento.
            PostureResult.Unknown -> return
            PostureResult.Good -> goodPostureFrames++
            is PostureResult.Bad -> result.issues.forEach { issue ->
                postureIssueCounts[issue] = (postureIssueCounts[issue] ?: 0) + 1
            }
        }
        poseFrames++
    }

    fun onWeight(info: WeightInfo) {
        correctTransitions = info.correctCount
        errorTransitions = info.errorCount
    }

    /** Placar corrente do modo Desafio. Substitui, não soma. */
    fun onMovement(mode: MovementMode, hits: Int, misses: Int) {
        movementMode = mode
        movementHits = hits
        movementMisses = misses
    }

    fun onBeat(
        audibleAtUptimeMs: Long,
        intervalMs: Long,
        beatIndex: Int = 0,
        beatsPerBar: Int = 0,
        pauseBeatIndex: Int? = null,
    ) {
        rhythm.onBeat(audibleAtUptimeMs, intervalMs, beatIndex, beatsPerBar, pauseBeatIndex)
    }

    /** Julga a pisada contra a grade de batidas; nulo se o metrônomo não está tocando. */
    fun onStep(atUptimeMs: Long): RhythmJudgement? =
        rhythm.onStep(atUptimeMs)

    fun snapshot(): SessionMetrics = SessionMetrics(
        poseFrames = poseFrames,
        goodPostureFrames = goodPostureFrames,
        postureIssueCounts = postureIssueCounts.toMap(),
        correctTransitions = correctTransitions,
        errorTransitions = errorTransitions,
        rhythm = rhythm.snapshot(),
        movementMode = movementMode,
        movementHits = movementHits,
        movementMisses = movementMisses,
    )

    fun reset() {
        poseFrames = 0
        goodPostureFrames = 0
        postureIssueCounts.clear()
        correctTransitions = 0
        errorTransitions = 0
        movementMode = null
        movementHits = 0
        movementMisses = 0
        rhythm.reset()
    }
}
