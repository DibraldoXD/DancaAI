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
 * O que esta classe não resolve
 * ─────────────────────────────
 * Quem insiste no mesmo passo congela o placar: a trava segura toda decisão
 * idêntica, e só uma indecisão — a pessoa parando — a solta. O pedido exibido
 * continua correto, mas nada avança. Quem dá sinal de vida nesse caso é a tela,
 * que mostra ao lado do pedido o passo sendo lido agora. Resolver também o
 * placar exigiria um tempo-limite, e com ele uma constante a calibrar com
 * praticantes — fica para depois, junto da pontuação.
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

    /** O que aconteceu na última decisão entregue a [onDecision]. */
    sealed interface Outcome {
        /** Mesma execução de antes, ou o voto sem decisão. */
        data object Waiting : Outcome
        data class Hit(val step: DanceStep) : Outcome
        data class Miss(val expected: DanceStep, val actual: DanceStep) : Outcome
    }

    /**
     * Entrega ao desafio o passo que o voto majoritário decidiu.
     *
     * [decided] nulo é o caso normal na transição entre dois passos, e não conta
     * como erro: a pessoa não errou, o modelo ainda não decidiu. Soltar a trava
     * ali é também o que permite a mesma execução contar de novo depois de uma
     * pausa.
     */
    fun onDecision(decided: DanceStep?): Outcome {
        if (decided == null) {
            lastCounted = null
            return Outcome.Waiting
        }
        if (decided == lastCounted) return Outcome.Waiting

        lastCounted = decided
        val expected = prompt
        val previous = current
        current = decided
        prompt = StepGrammar.draw(from = decided, avoid = previous, random = random)

        return if (decided == expected) {
            hits++
            Outcome.Hit(decided)
        } else {
            misses++
            Outcome.Miss(expected = expected, actual = decided)
        }
    }

    fun reset() {
        prompt = StepGrammar.FIRST
        current = null
        hits = 0
        misses = 0
        lastCounted = null
    }
}
