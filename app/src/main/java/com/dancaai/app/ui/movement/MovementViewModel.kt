package com.dancaai.app.ui.movement

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.dancaai.app.analysis.movement.ChallengeDirector
import com.dancaai.app.analysis.movement.DanceStep
import com.dancaai.app.analysis.movement.FrameSignals
import com.dancaai.app.analysis.movement.MovementClassifier
import com.dancaai.app.analysis.movement.MovementMode
import com.dancaai.app.analysis.movement.MovementVote
import com.dancaai.app.analysis.movement.MovementWindow
import com.dancaai.app.analysis.movement.PoseSample
import com.dancaai.app.analysis.movement.VoteResult
import com.dancaai.app.analysis.movement.signalsOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * O que a tela mostra. Imutável e completo: a UI só lê, nunca calcula.
 */
data class MovementUiState(
    val mode: MovementMode = MovementMode.LIVRE,
    /**
     * `false` quando o `.tflite` não está nos assets. A tela usa isto para
     * explicar a ausência em vez de ficar eternamente "aguardando".
     */
    val modelAvailable: Boolean = false,
    /**
     * `false` até o metrônomo começar. Sem ele não há grade de tempo, e as
     * primeiras janelas de 4,5 s descrevem a pessoa se posicionando — ver
     * [MovementViewModel.setJudging].
     */
    val judging: Boolean = false,
    /** Passo que o voto majoritário está lendo agora, ou `null` sem acordo. */
    val detectedStep: DanceStep? = null,
    val confidence: Float = 0f,
    val agreement: Float = 0f,
    /** Janelas já acumuladas, para a tela mostrar o aquecimento do buffer. */
    val windowsSeen: Int = 0,
    // ── modo Desafio ──
    /** Passo que está sendo cobrado agora. */
    val prompt: DanceStep? = null,
    val hits: Int = 0,
    val misses: Int = 0,
    /** Último veredito, para a tela piscar acerto ou erro. */
    val lastOutcome: Outcome? = null,
) {
    enum class Outcome { HIT, MISS }

    /**
     * Se o bloco cobra um passo agora. Exige as três condições: modo Desafio,
     * modelo instalado e metrônomo tocando. Sem modelo nenhuma decisão chega
     * nunca, e um pedido eterno seria pior que dizer que falta o arquivo.
     */
    val showsPrompt: Boolean
        get() = mode == MovementMode.DESAFIO && modelAvailable && judging && prompt != null
}

/**
 * Liga a câmera ao classificador de passos e expõe o estado da tela.
 *
 * O ViewModel não conhece Compose nem MediaPipe: recebe [PoseSample] de quem
 * observa a câmera e devolve estado. A lógica de verdade mora nas classes puras
 * (`MovementWindow`, `MovementVote`, `ChallengeDirector`), que têm teste
 * unitário; aqui só se faz a costura.
 *
 * Por que o classificador pode não existir
 * ────────────────────────────────────────
 * O `.tflite` é treinado sobre dados corporais de participantes e não vai para o
 * repositório público enquanto a publicação não estiver amparada pelo
 * consentimento e pelo CEP — ele vive no repositório privado de modelos. Quando
 * falta, [MovementUiState.modelAvailable] fica `false` e a tela diz isso, em vez
 * de a sessão quebrar.
 */
class MovementViewModel(application: Application) : AndroidViewModel(application) {

    private val classifier: MovementClassifier? = MovementClassifier.load(application)
    private val window = MovementWindow()
    private val vote = MovementVote()
    private val director = ChallengeDirector()

    private val _state = MutableStateFlow(
        MovementUiState(
            modelAvailable = classifier != null,
            prompt = director.prompt,
        )
    )
    val state: StateFlow<MovementUiState> = _state.asStateFlow()

    /**
     * Troca o modo. Zera a análise e o placar: o histórico de janelas foi
     * acumulado sob outra pergunta, e aproveitá-lo faria o Desafio começar
     * julgando um passo executado antes de entrar nele.
     */
    fun setMode(mode: MovementMode) {
        if (_state.value.mode == mode) return
        window.reset()
        vote.reset()
        director.reset()
        _state.update {
            MovementUiState(
                mode = mode,
                modelAvailable = classifier != null,
                judging = it.judging,
                prompt = director.prompt,
            )
        }
    }

    /**
     * Liga o julgamento quando o metrônomo começa.
     *
     * Sem este portão, a primeira janela fecha 4,5 s depois de a tela abrir,
     * descrevendo alguém tocando no ▶ e andando de costas para caber no quadro —
     * e o que ela decidisse entraria no placar antes de a sessão começar. Cada
     * participante abriria a sessão com um ou dois erros fantasma.
     *
     * Desligar descarta janelas e voto, que ficaram sem grade, e solta a trava do
     * director (uma decisão nula) para que a próxima execução conte como
     * tentativa nova. O placar **não** é zerado: ele é o que a sessão grava, e
     * quem desliga o metrônomo no meio não perdeu o que já fez.
     */
    fun setJudging(enabled: Boolean) {
        if (_state.value.judging == enabled) return
        if (!enabled) {
            window.reset()
            vote.reset()
            director.onDecision(null)
            director.restartPromptTimer()
        }
        _state.update {
            it.copy(
                judging = enabled,
                detectedStep = if (enabled) it.detectedStep else null,
                windowsSeen = if (enabled) it.windowsSeen else 0,
                prompt = director.prompt,
                lastOutcome = if (enabled) it.lastOutcome else null,
            )
        }
    }

    /**
     * Recebe um quadro de pose.
     *
     * Chamado na **thread principal**: a `PoseCameraView` entrega os resultados
     * dentro de um `post { }`, então janela, voto e director são todos tocados por
     * uma thread só, junto de [setMode] e [setJudging]. Não há corrida a proteger
     * aqui — e mover esta chamada para o executor da câmera criaria uma.
     *
     * Quadros sem pose no enquadramento não devem chegar aqui: quem observa a
     * câmera só passa adiante o que o MediaPipe resolveu. O buraco aparece como
     * salto no tempo, que é o que as features de velocidade usam.
     */
    fun onPose(sample: PoseSample) {
        val classifier = classifier ?: return
        // O modo Livre não precisa de portão: ele reconhece sem pontuar.
        if (_state.value.mode == MovementMode.DESAFIO && !_state.value.judging) return

        val signals = signalsOf(sample) ?: return
        val completed: List<FrameSignals> = window.offer(signals) ?: return
        val prediction = classifier.classify(completed) ?: return

        when (val result = vote.add(prediction)) {
            VoteResult.Undecided -> publish(decided = null, nowMs = sample.timeMs)
            is VoteResult.Decided -> publish(
                decided = result.step,
                confidence = result.confidence,
                agreement = result.agreement,
                nowMs = sample.timeMs,
            )
        }
    }

    private fun publish(
        decided: DanceStep?,
        confidence: Float = 0f,
        agreement: Float = 0f,
        nowMs: Long,
    ) {
        val outcome = if (_state.value.mode == MovementMode.DESAFIO) {
            // o tempo do quadro alimenta o tempo-limite do pedido
            director.onDecision(decided, nowMs)
        } else {
            ChallengeDirector.Outcome.Waiting
        }

        _state.update { current ->
            current.copy(
                detectedStep = decided,
                confidence = confidence,
                agreement = agreement,
                windowsSeen = vote.size,
                prompt = director.prompt,
                hits = director.hits,
                misses = director.misses,
                lastOutcome = when (outcome) {
                    is ChallengeDirector.Outcome.Hit -> MovementUiState.Outcome.HIT
                    is ChallengeDirector.Outcome.Miss -> MovementUiState.Outcome.MISS
                    // pedido trocado por tempo: não houve veredito, a cor volta ao neutro
                    is ChallengeDirector.Outcome.Skipped -> null
                    ChallengeDirector.Outcome.Waiting -> current.lastOutcome
                },
            )
        }
    }

    override fun onCleared() {
        classifier?.close()
        super.onCleared()
    }
}
