package com.dancaai.app.analysis.movement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class StepGrammarTest {

    private val semente = Random(20261116)

    @Test
    fun `nenhum passo e sucessor de si mesmo`() {
        // É isto que garante que o pedido sempre difere do passo que a pessoa
        // acabou de fazer, e é o que impede o Desafio de travar.
        for (passo in DanceStep.entries) {
            assertFalse(passo.name, StepGrammar.successorsOf(passo).contains(passo))
        }
    }

    @Test
    fun `a tabela de transicoes e a que o praticante descreveu`() {
        assertEquals(
            listOf(DanceStep.BASE_2, DanceStep.GIRO_INVERTIDO, DanceStep.BALANCO),
            StepGrammar.successorsOf(DanceStep.BASE_1),
        )
        assertEquals(
            listOf(DanceStep.BASE_1, DanceStep.ABERTURA, DanceStep.BALANCO),
            StepGrammar.successorsOf(DanceStep.BASE_2),
        )
        assertEquals(
            listOf(DanceStep.GIRO_LINHA, DanceStep.BASE_2),
            StepGrammar.successorsOf(DanceStep.ABERTURA),
        )
        assertEquals(listOf(DanceStep.BASE_1), StepGrammar.successorsOf(DanceStep.GIRO_INVERTIDO))
        assertEquals(listOf(DanceStep.ABERTURA), StepGrammar.successorsOf(DanceStep.GIRO_LINHA))
        assertEquals(
            listOf(DanceStep.BASE_1, DanceStep.BASE_2),
            StepGrammar.successorsOf(DanceStep.BALANCO),
        )
    }

    @Test
    fun `o primeiro passo pedido e a base 1`() {
        assertEquals(DanceStep.BASE_1, StepGrammar.FIRST)
    }

    @Test
    fun `todo sorteio cai num sucessor legal`() {
        for (passo in DanceStep.entries) {
            repeat(200) {
                val sorteado = StepGrammar.draw(from = passo, random = semente)
                assertTrue(
                    "$passo -> $sorteado",
                    StepGrammar.successorsOf(passo).contains(sorteado),
                )
            }
        }
    }

    @Test
    fun `os dois giros nunca se encadeiam`() {
        // Sempre há uma base entre duas figuras: é o respiro que o classificador
        // precisa entre abertura e giro em linha, o par que ele separa pior.
        val figuras = setOf(DanceStep.GIRO_INVERTIDO, DanceStep.GIRO_LINHA)
        for (figura in figuras) {
            assertTrue(StepGrammar.successorsOf(figura).none { it in figuras })
        }
    }

    @Test
    fun `o sorteio evita o passo anterior quando ha alternativa`() {
        repeat(200) {
            val sorteado = StepGrammar.draw(
                from = DanceStep.BASE_1,
                avoid = DanceStep.BASE_2,
                random = semente,
            )
            assertNotEquals(DanceStep.BASE_2, sorteado)
        }
    }

    @Test
    fun `com sucessor unico o passo a evitar sai mesmo assim`() {
        // Do giro invertido só há a Base 1. Evitar aqui seria não ter saída.
        assertEquals(
            DanceStep.BASE_1,
            StepGrammar.draw(
                from = DanceStep.GIRO_INVERTIDO,
                avoid = DanceStep.BASE_1,
                random = semente,
            ),
        )
    }
}
