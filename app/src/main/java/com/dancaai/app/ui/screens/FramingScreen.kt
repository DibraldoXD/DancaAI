package com.dancaai.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dancaai.app.CameraGuideResult
import com.dancaai.app.camera.PoseCameraView
import com.dancaai.app.ui.components.DcaFilledButton
import com.dancaai.app.ui.components.DcaOutlinedButton
import com.dancaai.app.ui.components.navigationBarsOrMinPadding
import com.dancaai.app.ui.theme.Shapes

/**
 * Tela de posicionamento: a câmera com os três critérios do guia de enquadramento.
 *
 * Existe porque o enquadramento é a variável livre que mais atrapalha as medições —
 * a distância da câmera é o que inviabiliza limiar fixo sobre o eixo z da postura —
 * e porque até aqui o guia só era alcançável pela activity de protótipo. Ao
 * contrário da dica no Treino, que fala uma linha por vez, aqui os três critérios
 * ficam visíveis: quem está ajustando o celular quer ver o que falta.
 */
@Composable
fun FramingScreen(
    onDone: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasPermission = it
    }
    LaunchedEffect(Unit) { if (!hasPermission) launcher.launch(Manifest.permission.CAMERA) }

    var guide by remember { mutableStateOf<CameraGuideResult?>(null) }
    val cameraViewRef = remember { mutableStateOf<PoseCameraView?>(null) }

    Box(modifier = modifier.fillMaxSize().background(Color(0xFF0A0A0C))) {
        if (hasPermission) {
            AndroidView(
                factory = { ctx ->
                    PoseCameraView(ctx).also {
                        it.onCameraGuide = { result -> guide = result }
                        it.onPersonDetected = { present -> if (!present) guide = null }
                        it.bind(lifecycleOwner)
                        cameraViewRef.value = it
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            DisposableEffect(Unit) {
                onDispose { cameraViewRef.value?.release() }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(48.dp),
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    "Precisamos da câmera para conferir seu enquadramento.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                DcaFilledButton(
                    "Permitir câmera",
                    onClick = { launcher.launch(Manifest.permission.CAMERA) },
                )
                Spacer(Modifier.height(8.dp))
                DcaOutlinedButton("Voltar", onClick = onBack)
            }
        }

        if (hasPermission) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp)
                    .navigationBarsOrMinPadding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(Shapes.lg)
                        .background(Color(0xFF141418).copy(alpha = 0.88f))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val current = guide
                    if (current == null) {
                        CriterionRow(ok = false, text = "Posicione-se na câmera")
                    } else {
                        CriterionRow(ok = current.bodyScore >= 1f, text = current.bodyMessage)
                        CriterionRow(
                            ok = current.distanceScore >= 1f,
                            text = current.distanceMessage,
                        )
                        CriterionRow(ok = current.centerScore >= 1f, text = current.centerMessage)
                    }
                }
                DcaFilledButton("Pronto", onClick = onDone, modifier = Modifier.fillMaxWidth())
                DcaOutlinedButton("Voltar", onClick = onBack, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** Uma linha de critério do guia: verde quando satisfeito, âmbar quando falta ajustar. */
@Composable
private fun CriterionRow(ok: Boolean, text: String) {
    val tint = if (ok) Color(0xFF34D399) else Color(0xFFFBBF24)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text.removePrefix("✓ "),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
        )
    }
}
