package com.dancaai.app.analysis.movement

import kotlin.random.Random

/**
 * Quais passos de forró podem seguir quais, e o sorteio do próximo.
 *
 * A tabela vem do praticante, não do classificador: é a ordem em que os passos
 * se encaixam quando alguém dança de verdade. O giro invertido sai da Base 1 e
 * volta para ela; a abertura exige a Base 2 antes; o giro em linha exige a
 * abertura antes e volta para ela; o balanço entra e sai das duas bases.
 *
 * Duas propriedades da tabela sustentam o modo Desafio, e as duas têm teste
 * ────────────────────────────────────────────────────────────────────────────
 * **Nenhum passo é sucessor de si mesmo.** Então o passo pedido é sempre
 * diferente daquele que a pessoa acabou de fazer, e o [ChallengeDirector] nunca
 * fica pedindo o que já foi executado — é o que garante que a sessão não trava.
 *
 * **Os dois giros não se encadeiam.** Sempre há uma base entre duas figuras, o
 * que dá ao classificador um passo fácil entre os difíceis: abertura (0,77) e
 * giro em linha (0,86) são o par que ele separa pior, porque as três primeiras
 * pisadas dos dois são iguais.
 *
 * [successorsOf] usa `getValue` de propósito: um passo novo em [DanceStep] sem
 * linha aqui estoura no primeiro teste que percorre o enum, em vez de devolver
 * lista vazia e travar o Desafio em campo.
 */
object StepGrammar {

    /** O primeiro passo **pedido** numa sessão — não um estado presumido. */
    val FIRST: DanceStep = DanceStep.BASE_1

    private val transitions: Map<DanceStep, List<DanceStep>> = mapOf(
        DanceStep.BASE_1 to listOf(DanceStep.BASE_2, DanceStep.GIRO_INVERTIDO, DanceStep.BALANCO),
        DanceStep.BASE_2 to listOf(DanceStep.BASE_1, DanceStep.ABERTURA, DanceStep.BALANCO),
        DanceStep.ABERTURA to listOf(DanceStep.GIRO_LINHA, DanceStep.BASE_2),
        DanceStep.GIRO_INVERTIDO to listOf(DanceStep.BASE_1),
        DanceStep.GIRO_LINHA to listOf(DanceStep.ABERTURA),
        DanceStep.BALANCO to listOf(DanceStep.BASE_1, DanceStep.BASE_2),
    )

    /** Os passos que podem seguir [step], na ordem em que a tabela os declara. */
    fun successorsOf(step: DanceStep): List<DanceStep> = transitions.getValue(step)

    /**
     * Sorteia o próximo passo a pedir a partir de [from].
     *
     * [avoid] é o passo em que a pessoa estava antes do atual. Evitá-lo impede a
     * sequência de ficar oscilando Base 1 ↔ Base 2 por azar do sorteio — mas só
     * quando há alternativa: do giro invertido existe apenas a Base 1, e evitar
     * ali seria não ter saída.
     */
    fun draw(
        from: DanceStep,
        avoid: DanceStep? = null,
        random: Random = Random.Default,
    ): DanceStep {
        val todos = successorsOf(from)
        return todos.filterNot { it == avoid }.ifEmpty { todos }.random(random)
    }
}
