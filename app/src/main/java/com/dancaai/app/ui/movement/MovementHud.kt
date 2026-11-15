package com.dancaai.app.ui.movement

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dancaai.app.analysis.movement.MovementMode
import com.dancaai.app.ui.theme.DcaTheme

/**
 * Painel de execução de movimentos sobre a câmera.
 *
 * Fica deliberadamente curto em texto. A pessoa está dançando e olhando a tela
 * de relance: o que precisa ser legível num relance é o nome do passo e se está
 * certo. Explicação longa aqui não é lida.
 *
 * O modo não é escolhido aqui — vem do [com.dancaai.app.data.model.SessionConfig]
 * montado na tela de Nova sessão. Trocar de modo no meio da dança zeraria o
 * placar da sessão em andamento.
 */
@Composable
fun MovementHud(state: MovementUiState, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (!state.modelAvailable) {
            // if/else em vez de retorno antecipado: `return@Column` depende de
            // Column ser inline, o que é detalhe de implementação do Compose.
            // O .tflite não vai para o repositório público enquanto a publicação
            // não estiver amparada pelo consentimento e pelo CEP. Dizer isso é
            // melhor que uma tela que nunca sai de "aguardando".
            HudBox {
                Text(
                    "Modelo de movimentos não instalado",
                    color = DcaTheme.colors.warn,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Copie movement_classifier.tflite para app/src/main/assets/ " +
                        "e recompile. Os outros módulos seguem funcionando.",
                    color = DcaTheme.colors.onSurfaceVar,
                    fontSize = 11.sp,
                )
            }
        } else when (state.mode) {
            MovementMode.LIVRE -> LivreBox(state)
            MovementMode.DESAFIO -> DesafioBox(state)
        }
    }
}

@Composable
private fun LivreBox(state: MovementUiState) {
    HudBox {
        val step = state.detectedStep
        if (step == null) {
            Text(
                if (state.windowsSeen == 0) "Dance para o app reconhecer o passo"
                else "Analisando…",
                color = DcaTheme.colors.onSurfaceVar,
                fontSize = 13.sp,
            )
        } else {
            Text(
                step.display,
                color = DcaTheme.colors.onSurfaceStrong,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            // Concordância e confiança são grandezas diferentes e as duas
            // importam: o modelo pode estar muito confiante em janelas que
            // discordam entre si. Mostrar as duas evita a leitura de que um
            // número alto significa certeza.
            Text(
                "confiança ${(state.confidence * 100).toInt()}% · " +
                    "${(state.agreement * 100).toInt()}% das janelas",
                color = DcaTheme.colors.onSurfaceVar,
                fontSize = 11.sp,
            )
        }
    }
}

/**
 * O passo cobrado agora, o passo que o app está lendo, e o placar.
 *
 * A linha do passo lido não é enfeite: quem insiste no mesmo passo congela o
 * placar, porque a trava do `ChallengeDirector` segura toda decisão idêntica.
 * Sem ela a tela não daria sinal de estar vendo ninguém — e alguém travada com a
 * plateia olhando é o modo de falha que esta sessão existe para evitar.
 */
@Composable
private fun DesafioBox(state: MovementUiState) {
    HudBox {
        if (!state.showsPrompt) {
            Text(
                "Aguardando o metrônomo",
                color = DcaTheme.colors.onSurfaceVar,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Toque ▶ — a contagem dá tempo de você entrar no quadro",
                color = DcaTheme.colors.onSurfaceVar,
                fontSize = 11.sp,
            )
        } else {
            Text(
                "FAÇA AGORA",
                color = DcaTheme.colors.onSurfaceVar,
                fontSize = 11.sp,
            )
            Text(
                state.prompt?.display ?: "—",
                color = DcaTheme.colors.onSurfaceStrong,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                buildString {
                    append(state.detectedStep?.let { "vendo ${it.display}" } ?: "analisando…")
                    append("  ·  ✓ ${state.hits}  ✗ ${state.misses}")
                },
                // A cor conta como caiu a última tentativa julgada; o texto diz o
                // que o app lê agora. Duas perguntas diferentes, uma linha só.
                color = when (state.lastOutcome) {
                    MovementUiState.Outcome.HIT -> DcaTheme.colors.good
                    MovementUiState.Outcome.MISS -> DcaTheme.colors.bad
                    null -> DcaTheme.colors.onSurfaceVar
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun HudBox(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xCC161618))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}
