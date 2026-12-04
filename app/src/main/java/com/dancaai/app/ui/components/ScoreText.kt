package com.dancaai.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.dancaai.app.ui.theme.DcaTheme
import com.dancaai.app.ui.theme.MonoFontFamily

/**
 * Número de índice em mono. Nulo — módulo que ainda não mediu a sessão — vira um
 * travessão neutro, para não ser lido como nota zero.
 *
 * A cor não julga o valor: o índice é uma proporção medida reescalada, e sem a
 * ponderação calibrada com praticantes não há limiar defensável para pintar 62 de
 * âmbar. É a mesma razão que o `ModuleCard` já registra para as porcentagens por
 * módulo.
 */
@Composable
fun ScoreNumber(
    value: Int?,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 36.sp,
) {
    Text(
        text = value?.toString() ?: "—",
        fontFamily = MonoFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = fontSize,
        color = if (value != null) DcaTheme.colors.onSurface else DcaTheme.colors.onSurfaceDim,
        modifier = modifier,
    )
}

/** Score compacto com rótulo embaixo (usado em listas/cards). */
@Composable
fun ScoreInline(
    label: String,
    value: Int?,
    modifier: Modifier = Modifier,
) {
    Column(horizontalAlignment = Alignment.End, modifier = modifier) {
        ScoreNumber(value = value, fontSize = 18.sp)
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = DcaTheme.colors.onSurfaceDim,
            textAlign = TextAlign.End,
        )
    }
}
