package com.dancaai.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dancaai.app.CameraGuideResult
import com.dancaai.app.ui.theme.Shapes

/** O que a tela diz quando ninguém foi encontrado no enquadramento. */
private const val NO_PERSON_HINT = "Posicione-se na câmera"

/**
 * Uma dica de enquadramento por vez: a do critério que está pior.
 *
 * O [CameraGuide][com.dancaai.app.CameraGuide] avalia corpo completo, distância e
 * centralização a cada quadro. Mostrar os três ao mesmo tempo seria ilegível a dois
 * metros do celular, que é a distância de uso. Com o enquadramento ideal devolve
 * nulo e a tela não desenha nada — o guia só fala quando tem o que corrigir.
 *
 * O empate vai para corpo completo, na mesma ordem de peso do `overallScore`: é o
 * critério sem o qual os outros dois não significam nada. É também o que faz o
 * resultado desconhecido, que tem os três scores em zero, cair na mensagem de
 * posicionar-se em vez de nos travessões dos outros dois campos.
 */
internal fun framingHint(result: CameraGuideResult?): String? {
    if (result == null) return NO_PERSON_HINT
    if (result.isIdeal) return null
    return listOf(
        result.bodyScore to result.bodyMessage,
        result.distanceScore to result.distanceMessage,
        result.centerScore to result.centerMessage,
    ).minByOrNull { it.first }?.second
}

/**
 * Histerese da dica, para a pílula não piscar sobre a câmera.
 *
 * [framingHint] é função pura do quadro corrente, e o guia reavalia a cada quadro.
 * A janela de distâncias foi ajustada sobre as médias por gravação, mas é aplicada
 * quadro a quadro: 5,5% dos quadros das 50 gravações caem fora da banda, e na pior
 * delas a dica trocaria 24 vezes em 10,6 s. Como a pílula ocupa um lugar no HUD, o
 * painel inteiro pularia junto, na tela que a banca mais vê.
 *
 * Uma mudança exige [framesToChange] quadros seguidos pedindo a mesma coisa, e uma
 * dica já mostrada fica no mínimo [framesToHold] quadros. Os padrões valem para os
 * ~30 fps do pipeline: cerca de 0,3 s para aparecer e 1 s de permanência.
 */
class FramingHintSmoother(
    private val framesToChange: Int = 10,
    private val framesToHold: Int = 30,
) {
    private var shown: String? = null
    private var candidate: String? = null
    private var candidateFrames = 0
    // Começa saturado: a primeira dica da sessão não espera a permanência de uma
    // anterior que não existiu.
    private var framesSinceChange = Int.MAX_VALUE

    /** Recebe a dica crua do quadro e devolve a que a tela deve mostrar. */
    fun accept(hint: String?): String? {
        if (framesSinceChange < Int.MAX_VALUE) framesSinceChange++
        if (hint == shown) {
            candidate = shown
            candidateFrames = 0
            return shown
        }
        if (hint == candidate) candidateFrames++ else { candidate = hint; candidateFrames = 1 }
        if (candidateFrames >= framesToChange && framesSinceChange >= framesToHold) {
            shown = hint
            framesSinceChange = 0
            candidateFrames = 0
        }
        return shown
    }
}

/**
 * A dica sobre a câmera, no mesmo formato de pílula dos outros módulos do HUD.
 * Não desenha nada com [hint] nulo, e nunca bloqueia a tela.
 */
@Composable
fun FramingPill(hint: String?, modifier: Modifier = Modifier) {
    if (hint == null) return
    val tint = Color.White.copy(alpha = 0.75f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .clip(Shapes.pill)
            .background(Color(0xFF141418).copy(alpha = 0.82f))
            .border(1.dp, tint.copy(alpha = 0.35f), Shapes.pill)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Icon(
            Icons.Rounded.PersonSearch,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            hint,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
    }
}
