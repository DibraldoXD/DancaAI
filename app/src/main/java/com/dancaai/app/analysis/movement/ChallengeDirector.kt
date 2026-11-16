package com.dancaai.app.analysis.movement

import kotlin.random.Random

/**
 * Motor do modo Desafio: pede um passo, julga o que a pessoa fez e pede o
 * próximo, pela [StepGrammar], pelo tempo que a sessão durar.
 *
 * Não conhece modelo, câmera nem tela: recebe o passo que o voto majoritário
 * decidiu e responde o que mudou. É o que a mantém testável sem aparelho, como
 * o `StepCounter` e o `PostureValidator`.
 *
 * Não termina
 * ───────────
 * Não há `position` nem `isComplete`. A sessão de 5 minutos acaba pelo
 * cronômetro, não por uma lista de passos esgotada — era isso que o
 * `ChallengeSequence`, que esta classe substitui, fazia.
 *
 * Por que contar só quando o passo MUDA
 * ─────────────────────────────────────
 * O classificador decide a cada 0,5 s e uma execução leva de 2,5 a 4,0 s, então
 * o mesmo passo chega repetido em várias decisões seguidas. Tratar cada uma como
 * tentativa nova faria uma execução correta valer seis acertos. É a única ideia
 * herdada do motor anterior.
 *
 * Segue o dançarino
 * ─────────────────
 * Um passo que não é o pedido conta erro e passa a ser o estado corrente: o
 * próximo pedido é sorteado **a partir do que ela fez de fato**, não do que se
 * esperava dela. Como nenhum passo é sucessor de si mesmo ([StepGrammar]), o
 * pedido sempre muda, e ninguém fica preso num passo que não sabe executar com a
 * plateia olhando.
 *
 * O preço disso é que uma classificação errada move o estado junto com ela: lido
 * "giro em linha" onde houve Base 2, o pedido seguinte será abertura, que é a
 * saída obrigatória do giro em linha. A sequência se recompõe no passo seguinte.
 *
 * Tempo-limite do pedido
 * ───────────────────────
 * A trava acima tem um ponto cego: quando o classificador lê o passo pedido como
 * o passo recém-contado, toda decisão é engolida e o pedido não sai do lugar. O
 * replay das gravações reais (`DesafioReplayTest`) mediu isso: um participante
 * ficava até 131 s parado na abertura pedida depois do giro em linha — o par que
 * o modelo separa pior, e do giro em linha só se sai para a abertura.
 *
 * Passados [STALE_PROMPT_MS] sem veredito, o pedido cede a vez: o director segue
 * adiante como se o passo tivesse sido feito, sem contar acerto nem erro, e
 * sorteia o próximo a partir dele. Seguir a partir do pedido, e não re-sortear do
 * mesmo estado, é o que destrava os estados de saída única.
 *
 * Quem insiste no mesmo passo continua sem pontuar — o placar só anda com
 * veredito — mas o pedido passa a mudar, e a tela mostra ao lado o passo lido.
 */
class ChallengeDirector(private val random: Random = Random.Default) {

    /** O passo que a pessoa deve executar agora. Começa em [StepGrammar.FIRST]. */
    var prompt: DanceStep = StepGrammar.FIRST
        private set

    /**
     * Onde a pessoa está, segundo o classificador. `null` até a primeira decisão
     * ser contabilizada: antes disso o app não viu passo nenhum, e presumir a
     * Base 1 daria por executado algo que ela não fez.
     */
    var current: DanceStep? = null
        private set

    var hits: Int = 0
        private set

    var misses: Int = 0
        private set

    /** Último passo contabilizado, para não contar a mesma execução duas vezes. */
    private var lastCounted: DanceStep? = null

    /** Instante em que o pedido atual passou a valer; nulo até a próxima decisão. */
    private var promptSinceMs: Long? = null

    /** O que aconteceu na última decisão entregue a [onDecision]. */
    sealed interface Outcome {
        /** Mesma execução de antes, ou o voto sem decisão. */
        data object Waiting : Outcome
        data class Hit(val step: DanceStep) : Outcome
        data class Miss(val expected: DanceStep, val actual: DanceStep) : Outcome
        /** O pedido venceu sem veredito e cedeu a vez; não conta acerto nem erro. */
        data class Skipped(val prompt: DanceStep) : Outcome
    }

    /**
     * Entrega ao desafio o passo que o voto majoritário decidiu.
     *
     * [decided] nulo é o caso normal na transição entre dois passos, e não conta
     * como erro: a pessoa não errou, o modelo ainda não decidiu. Soltar a trava
     * ali é também o que permite a mesma execução contar de novo depois de uma
     * pausa.
     */
    fun onDecision(decided: DanceStep?, nowMs: Long = 0L): Outcome {
        val since = promptSinceMs ?: nowMs.also { promptSinceMs = it }

        if (decided == null || decided == lastCounted) {
            if (decided == null) lastCounted = null
            return if (nowMs - since >= STALE_PROMPT_MS) skip(nowMs) else Outcome.Waiting
        }

        lastCounted = decided
        val expected = prompt
        val previous = current
        current = decided
        prompt = StepGrammar.draw(from = decided, avoid = previous, random = random)
        promptSinceMs = nowMs

        return if (decided == expected) {
            hits++
            Outcome.Hit(decided)
        } else {
            misses++
            Outcome.Miss(expected = expected, actual = decided)
        }
    }

    private fun skip(nowMs: Long): Outcome {
        val skipped = prompt
        val previous = current
        current = skipped
        prompt = StepGrammar.draw(from = skipped, avoid = previous, random = random)
        // Se o pedido novo é justamente o passo que a trava segura, soltá-la: senão
        // quem está fazendo o passo pedido nunca seria contado.
        if (prompt == lastCounted) lastCounted = null
        promptSinceMs = nowMs
        return Outcome.Skipped(skipped)
    }

    /**
     * Recomeça a contagem do tempo-limite na próxima decisão. Para quando o
     * julgamento para (pausa, metrônomo desligado): o tempo parado não é da pessoa.
     */
    fun restartPromptTimer() {
        promptSinceMs = null
    }

    fun reset() {
        prompt = StepGrammar.FIRST
        current = null
        hits = 0
        misses = 0
        lastCounted = null
        promptSinceMs = null
    }

    companion object {
        /**
         * Três ciclos de passo sem veredito (uma execução leva 2,5 a 4,0 s). Ponto de
         * partida a calibrar com praticantes; o `DesafioReplayTest` mede o efeito.
         */
        const val STALE_PROMPT_MS = 12_000L
    }
}
