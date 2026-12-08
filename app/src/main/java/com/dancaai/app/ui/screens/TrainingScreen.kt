package com.dancaai.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import android.widget.Toast
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dancaai.app.audio.BeatVibrator
import com.dancaai.app.audio.Metronome
import com.dancaai.app.CameraGuideResult
import com.dancaai.app.MovementDirection
import com.dancaai.app.PostureResult
import com.dancaai.app.PostureValidator
import com.dancaai.app.WeightInfo
import com.dancaai.app.WeightLeg
import android.os.SystemClock
import android.util.Log
import com.dancaai.app.analysis.MovementRecorder
import com.dancaai.app.analysis.PerformanceMeter
import com.dancaai.app.analysis.SessionAccumulator
import com.dancaai.app.camera.PoseCameraView
import com.dancaai.app.data.model.CaptureGroup
import com.dancaai.app.data.model.CaptureLabel
import com.dancaai.app.data.model.CaptureMeta
import com.dancaai.app.data.model.CaptureSubject
import com.dancaai.app.data.model.RhythmJudgement
import com.dancaai.app.data.model.RhythmTiming
import com.dancaai.app.data.model.SessionConfig
import com.dancaai.app.data.model.SessionMetrics
import com.dancaai.app.data.model.shortDisplay
import com.dancaai.app.export.SheetsUploader
import com.dancaai.app.ui.components.CaptureLabelPicker
import com.dancaai.app.ui.components.CaptureLabelPill
import com.dancaai.app.ui.components.DcaFilledButton
import com.dancaai.app.ui.components.DcaOutlinedButton
import com.dancaai.app.ui.components.FramingHintSmoother
import com.dancaai.app.ui.components.FramingPill
import com.dancaai.app.ui.components.MetronomeControl
import com.dancaai.app.ui.components.framingHint
import com.dancaai.app.ui.movement.MovementHud
import com.dancaai.app.ui.movement.MovementViewModel
import com.dancaai.app.ui.movement.toPoseSample
import com.dancaai.app.ui.components.navigationBarsOrMinPadding
import com.dancaai.app.ui.training.TrainingViewModel
import com.dancaai.app.ui.theme.DcaTheme
import com.dancaai.app.ui.theme.MonoFontFamily
import com.dancaai.app.ui.theme.Shapes
import kotlinx.coroutines.delay

private data class LandmarkXYZ(val x: Float, val y: Float, val z: Float)

private data class DebugSnapshot(
    val label:          String,
    val nose:           LandmarkXYZ,
    val leftEar:        LandmarkXYZ,
    val rightEar:       LandmarkXYZ,
    val leftShoulder:   LandmarkXYZ,
    val rightShoulder:  LandmarkXYZ,
    val leftHip:        LandmarkXYZ,
    val rightHip:       LandmarkXYZ,
    val leftKnee:       LandmarkXYZ,
    val rightKnee:      LandmarkXYZ,
    val leftAnkle:      LandmarkXYZ,
    val rightAnkle:     LandmarkXYZ,
    // métricas derivadas
    val shoulderSpan: Float,
    val zDiff:        Float,  // avgShoulderZ − avgHipZ
    // Razão span/tronco: o portão de vista frontal do PostureValidator. Sem ela no HUD
    // não há como saber, em campo, se a regra de ombros à frente foi avaliada ou apenas
    // ignorada por enquadramento — foi exatamente essa cegueira que deixou o portão
    // antigo barrando 91% das capturas sem ninguém notar.
    val frontality:   Float,
)

private fun List<DebugSnapshot>.toClipboardText(): String {
    val lines = mutableListOf("DancaAI — Dados de Debug ($size captura${if (size != 1) "s" else ""})", "")
    forEach { snap ->
        lines += snap.label
        for ((label, xyz) in listOf(
            "NAR  " to snap.nose,
            "ORE-E" to snap.leftEar,       "ORE-D" to snap.rightEar,
            "OMB-E" to snap.leftShoulder,  "OMB-D" to snap.rightShoulder,
            "QDR-E" to snap.leftHip,       "QDR-D" to snap.rightHip,
            "JOE-E" to snap.leftKnee,      "JOE-D" to snap.rightKnee,
            "TRN-E" to snap.leftAnkle,     "TRN-D" to snap.rightAnkle,
        )) {
            lines += "  $label  x=%.3f  y=%.3f  z=%.3f".format(xyz.x, xyz.y, xyz.z)
        }
        // `thr` é registro de calibração, não critério: ombros encurvados saiu das
        // regras por depender do z do MediaPipe — ver PostureValidator.
        lines += "  CALC   span=%.3f  Zdiff=%.3f  thr=-%.3f (OF fora das regras)".format(
            snap.shoulderSpan, snap.zDiff, PostureValidator.SHOULDER_FORWARD_THRESHOLD)
        lines += "  VISTA  razao=%.3f  min=%.2f  %s".format(
            snap.frontality, PostureValidator.MIN_FRONTAL_RATIO,
            if (snap.frontality >= PostureValidator.MIN_FRONTAL_RATIO) "frontal" else "fora de frente")
        lines += ""
    }
    return lines.joinToString("\n")
}

private fun List<NormalizedLandmark>.toSnapshot(label: String): DebugSnapshot {
    fun at(i: Int): LandmarkXYZ {
        val lm = getOrNull(i)
        return LandmarkXYZ(lm?.x() ?: 0f, lm?.y() ?: 0f, lm?.z() ?: 0f)
    }
    val lS = getOrNull(11); val rS = getOrNull(12)
    val lH = getOrNull(23); val rH = getOrNull(24)
    val span  = if (lS != null && rS != null) kotlin.math.abs(rS.x() - lS.x()) else 0f
    val zDiff = if (lS != null && rS != null && lH != null && rH != null)
        (lS.z() + rS.z()) / 2f - (lH.z() + rH.z()) / 2f else 0f
    val torso = if (lS != null && rS != null && lH != null && rH != null)
        kotlin.math.hypot(
            ((lS.x() + rS.x()) / 2f - (lH.x() + rH.x()) / 2f).toDouble(),
            ((lS.y() + rS.y()) / 2f - (lH.y() + rH.y()) / 2f).toDouble(),
        ).toFloat() else 0f
    return DebugSnapshot(
        label         = label,
        nose          = at(0),
        leftEar       = at(7),  rightEar      = at(8),
        leftShoulder  = at(11), rightShoulder = at(12),
        leftHip       = at(23), rightHip      = at(24),
        leftKnee      = at(25), rightKnee     = at(26),
        leftAnkle     = at(27), rightAnkle    = at(28),
        shoulderSpan  = span,
        zDiff         = zDiff,
        frontality    = PostureValidator.frontalityRatio(span, torso),
    )
}

/** Horário no formato da coluna Timestamp da planilha. */
private fun sheetTimestamp(): String =
    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
        .format(java.util.Date())

/** Uma linha pro Google Sheets, na mesma ordem sempre — ver SheetsUploader/README. */
private fun DebugSnapshot.toSheetRow(): List<Any> {
    return listOf(
        sheetTimestamp(), label,
        nose.x, nose.y, nose.z,
        leftEar.x, leftEar.y, leftEar.z,
        rightEar.x, rightEar.y, rightEar.z,
        leftShoulder.x, leftShoulder.y, leftShoulder.z,
        rightShoulder.x, rightShoulder.y, rightShoulder.z,
        leftHip.x, leftHip.y, leftHip.z,
        rightHip.x, rightHip.y, rightHip.z,
        leftKnee.x, leftKnee.y, leftKnee.z,
        rightKnee.x, rightKnee.y, rightKnee.z,
        leftAnkle.x, leftAnkle.y, leftAnkle.z,
        rightAnkle.x, rightAnkle.y, rightAnkle.z,
        shoulderSpan, zDiff, PostureValidator.SHOULDER_FORWARD_THRESHOLD,
    )
}

/**
 * Tela de Treino: feed real da câmera + esqueleto MediaPipe (PoseCameraView)
 * com HUD em Compose por cima.
 *
 * A duração e o BPM vêm do [SessionConfig] montado na tela de Nova sessão. Os
 * módulos de postura e de transferência de peso alimentam o HUD em tempo real e
 * o [SessionAccumulator], cujas contagens brutas [onEnd] entrega para gravação.
 */
@Composable
fun TrainingScreen(
    config: SessionConfig,
    onConfigChange: ((SessionConfig) -> SessionConfig) -> Unit,
    onEnd: (elapsedSec: Int, metrics: SessionMetrics) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TrainingViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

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

    var paused by remember { mutableStateOf(false) }
    var elapsed by remember { mutableIntStateOf(0) }
    val totalSeconds = config.durationSec
    // Quando a sessao passa a contar. Com inicio automatico, so no fim da contagem
    // regressiva: os segundos da caminhada ate o suporte descreveriam alguem andando
    // de costas, e entrariam no placar. Sem ele, desde a entrada na tela — quem
    // dispensa a contagem ja esta posicionado, e assim nenhuma configuracao resulta
    // numa sessao que nunca mede.
    var measuring by remember { mutableStateOf(!config.autoStartMetronome) }

    val cameraViewRef = remember { mutableStateOf<PoseCameraView?>(null) }
    var poseUnavailable by remember { mutableStateOf(false) }
    val snapshots = remember { mutableStateListOf<DebugSnapshot>() }
    var showDebugResults by remember { mutableStateOf(false) }

    // ── Seletor de coleta: o que está sendo gravado agora ──
    // O rótulo escolhido aqui é o valor que vai para a coluna Rotulo da planilha
    // e é lido direto pelos scripts de treino — ver CaptureLabel.
    var labelSelection by remember { mutableStateOf(CaptureLabel()) }
    var showLabelPicker by remember { mutableStateOf(false) }
    // O participante vem do ViewModel, e não de um remember: perder a contagem
    // ao reabrir a tela significaria gravar duas pessoas com o mesmo código.
    val participant by viewModel.participant.collectAsStateWithLifecycle()
    // Desligado, o rodape da tela mostra so o que o praticante usa.
    val collectMode by viewModel.collectMode.collectAsStateWithLifecycle()
    val vibrationEnabled by viewModel.vibrationEnabled.collectAsStateWithLifecycle()
    val captureLabel = labelSelection.copy(participant = participant)
    // Pares (participante, passo) já gravados nesta tela. Repetir um é o sinal de
    // que alguém esqueceu de trocar de participante entre duas pessoas — o erro
    // que, na coleta de 04/11, fundiu dois participantes num grupo só.
    val recordedPairs = remember { mutableSetOf<Pair<Int, CaptureSubject>>() }

    // ── Gravação de movimento: amostra a intervalo fixo enquanto ativa ──
    // Um toque avulso registra uma pose; um passo só se distingue de outro pela
    // trajetória, daí a gravação contínua por tempo (ver MovementRecorder).
    val movementRecorder = remember { MovementRecorder() }
    var recordingMovement by remember { mutableStateOf(false) }
    var recordedSamples by remember { mutableIntStateOf(0) }
    var recordingElapsedMs by remember { mutableLongStateOf(0L) }

    // ── Saída ao vivo dos módulos de análise ──
    // Execucao de movimentos (A.2.2) em ViewModel, nao em remember: a logica
    // aqui nao e trivial (janela deslizante, voto, sequencia do desafio) e o
    // CLAUDE.md pede ViewModel para as telas que a gente mexe e tem logica
    // dessas. O resto desta tela segue em remember e vai migrando aos poucos.
    val movementViewModel: MovementViewModel = viewModel()
    val movementState by movementViewModel.state.collectAsStateWithLifecycle()

    val accumulator = remember { SessionAccumulator() }
    var postureResult by remember { mutableStateOf<PostureResult>(PostureResult.Unknown) }
    var weightInfo by remember {
        mutableStateOf(WeightInfo(WeightLeg.NEUTRAL, MovementDirection.NEUTRAL, false, 0, 0))
    }
    var lastJudgement by remember { mutableStateOf<RhythmJudgement?>(null) }
    // Dica de enquadramento já suavizada, pronta para a tela. A suavização é por
    // quadro, e não por composição, então ela é alimentada nos callbacks da câmera
    // (um por quadro) em vez de calculada aqui — ver FramingHintSmoother.
    var framingHintText by remember { mutableStateOf<String?>(null) }
    val framingSmoother = remember { FramingHintSmoother() }
    // Os callbacks da câmera e do metrônomo são atribuídos uma única vez, na
    // criação da View; sem isto capturariam os valores iniciais e seguiriam
    // acumulando durante a pausa ou usando o compasso antigo.
    val pausedState = rememberUpdatedState(paused)
    val configState = rememberUpdatedState(config)
    // Mesmo motivo dos outros: o onBeat é atribuído uma única vez, então ler a
    // preferência direto congelaria o valor que ela tinha ao abrir a tela.
    val vibrationState = rememberUpdatedState(vibrationEnabled)
    val measuringState = rememberUpdatedState(measuring)
    val captureLabelState = rememberUpdatedState(captureLabel)

    // ── Desempenho do pipeline: FPS e latência, gravados uma vez no fim da sessão ──
    val perfMeter = remember { PerformanceMeter() }
    var performanceSent by remember { mutableStateOf(false) }

    // Único caminho de saída da sessão: manda o resumo de desempenho pra planilha (uma
    // linha, ao lado das colunas de coordenadas) e só então chama onEnd. O envio usa um
    // escopo independente da tela, que seria cancelado pela navegação logo em seguida.
    fun endSession() {
        if (!performanceSent) {
            performanceSent = true
            perfMeter.summary()?.let { s ->
                Log.i(
                    "Desempenho",
                    "frames=${s.frames} fps(media/mediana/max/min)=" +
                        "%.1f/%.1f/%.1f/%.1f latencia_ms(media/mediana/max/min)=%.1f/%.1f/%d/%d".format(
                            s.fpsMean, s.fpsMedian, s.fpsMax, s.fpsMin,
                            s.latencyMeanMs, s.latencyMedianMs, s.latencyMaxMs, s.latencyMinMs,
                        ),
                )
                // O Log fica incondicional: e por ele que se le FPS e latencia pelo
                // logcat sem ligar a coleta. O envio, nao: esta linha ia pra planilha
                // em TODA sessao encerrada, independente de captura, e numa
                // apresentacao publica cada participante acrescentaria uma linha.
                if (collectMode) SheetsUploader.uploadDetached(s.toSheetRow(sheetTimestamp()))
            }
        }
        onEnd(elapsed, accumulator.snapshot())
    }

    // Encerrar com capturas pendentes abre primeiro a revisão de debug; sem elas,
    // fecha a sessão direto. Vale tanto pro botão quanto pro fim do cronômetro.
    fun finish() {
        if (!collectMode || snapshots.isEmpty()) endSession() else showDebugResults = true
    }

    LaunchedEffect(paused, measuring) {
        while (!paused && measuring && elapsed < totalSeconds) {
            delay(1000)
            elapsed++
        }
        // o laço também termina quando a sessão é pausada — aí não há o que encerrar
        if (elapsed >= totalSeconds) finish()
    }

    // captura landmarks atuais com o rótulo armado no seletor, guarda localmente e
    // envia pro Sheets (se configurado — SheetsUploader.upload() é no-op silencioso
    // sem a URL). [meta] distingue toque avulso, captura contínua e gravação de
    // movimento. Devolve false quando não havia pose no enquadramento.
    fun captureAndUpload(meta: CaptureMeta? = null): Boolean {
        val lm = cameraViewRef.value?.currentLandmarks ?: return false
        val snap = lm.toSnapshot(captureLabelState.value.token(meta))
        snapshots.add(snap)
        SheetsUploader.upload(coroutineScope, snap.toSheetRow())
        return true
    }

    // ── Metrônomo: motor de áudio + estado da UI (play manual, BPM vindo da config) ──
    val metronome = remember { Metronome() }
    val beatVibrator = remember { BeatVibrator(context) }
    val metronomeBpm = config.bpm
    var metronomePlaying by remember { mutableStateOf(false) }
    // Contagem antes do metrônomo: quem treina sozinho toca no ▶ e precisa de tempo
    // para se afastar do celular até o corpo inteiro caber no quadro.
    var countingDown by remember { mutableStateOf(false) }
    var countdownLeft by remember { mutableIntStateOf(0) }
    var metronomeBeat by remember { mutableIntStateOf(-1) }
    var autoStarted by remember { mutableStateOf(false) }

    // Inicio automatico: a contagem dispara sozinha ao abrir o Treino. Atrelada a
    // permissao, e nao a entrada na tela, porque sem camera a contagem correria atras
    // do dialogo do sistema e a sessao comecaria a medir sem pose nenhuma.
    LaunchedEffect(hasPermission) {
        if (hasPermission && config.autoStartMetronome && !autoStarted) {
            autoStarted = true
            countingDown = true
        }
    }

    // ── Captura contínua: arma no ciclo atual, captura um snapshot por tempo (1-2-3-Pausa) no ciclo seguinte ──
    var continuousArmed by remember { mutableStateOf(false) }
    var continuousCapturing by remember { mutableStateOf(false) }
    var continuousCycleCount by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        metronome.onBeat = { idx, audibleAtUptimeMs ->
            metronomeBeat = idx
            val current = configState.value
            val labels = current.beatPattern.beatLabels
            if (vibrationState.value && !pausedState.value) beatVibrator.pulse()
            // a grade do módulo de ritmo vem do BPM configurado, exato por
            // construção, e não do intervalo entre callbacks, que carrega jitter
            if (!pausedState.value) {
                // a pausa não serve de referência para o ritmo: ver RhythmAnalyzer
                accumulator.onBeat(
                    audibleAtUptimeMs, current.beatIntervalMs,
                    beatIndex = idx,
                    beatsPerBar = labels.size,
                    pauseBeatIndex = current.beatPattern.pauseBeatIndex,
                )
            }
            cameraViewRef.value?.traceBeat(idx, audibleAtUptimeMs)
            // a pausa do compasso não é avaliada: o módulo de peso adia as trocas dentro dela
            if (idx == current.beatPattern.pauseBeatIndex) {
                cameraViewRef.value?.markPauseBeat(audibleAtUptimeMs, current.beatIntervalMs, labels.size)
            }
            when {
                continuousCapturing -> {
                    captureAndUpload(CaptureMeta.Beat(continuousCycleCount, labels[idx]))
                    if (idx == labels.lastIndex) continuousCapturing = false
                }
                continuousArmed && idx == 0 -> {
                    // início de um novo ciclo: a partir daqui é este ciclo que é capturado
                    continuousArmed = false
                    continuousCapturing = true
                    continuousCycleCount++
                    captureAndUpload(CaptureMeta.Beat(continuousCycleCount, labels[idx]))
                }
            }
        }
        onDispose {
            metronome.stop()
            beatVibrator.release()
        }
    }
    // Mudar BPM ou padrão, parar o metrônomo ou pausar a sessão desalinha a janela da pausa
    // até a próxima batida de pausa; melhor fechá-la do que avaliar com a grade antiga.
    LaunchedEffect(metronomeBpm) {
        metronome.bpm = metronomeBpm
        cameraViewRef.value?.clearPauseBeat()
    }
    LaunchedEffect(config.beatPattern) {
        metronome.pattern = config.beatPattern
        cameraViewRef.value?.clearPauseBeat()
    }
    // A guarda le o valor da composicao, e nao o estado vivo. No inicio automatico,
    // o efeito acima liga `countingDown` no mesmo quadro em que este efeito nasce
    // com a chave `false`; lendo o estado vivo, essa instancia velha entrava na
    // contagem, tocava o primeiro bipe e era cancelada pela troca de chave, e o
    // `finally` desligava `countingDown` antes de a instancia nova rodar. Na tela:
    // o "5" aparecia e sumia, e o metronomo nunca ligava.
    val countdownRequested = countingDown
    LaunchedEffect(countdownRequested) {
        if (!countdownRequested) return@LaunchedEffect
        // bipe a cada segundo: de longe o número na tela não é legível
        val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, COUNTDOWN_TONE_VOLUME) }.getOrNull()
        try {
            for (s in COUNTDOWN_SECONDS downTo 1) {
                countdownLeft = s
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP, COUNTDOWN_TONE_MS)
                delay(1000)
            }
            metronomePlaying = true
            // pausada, a sessão liga o metrônomo ao retomar (ver LaunchedEffect(paused))
            if (!pausedState.value) metronome.start()
        } finally {
            tone?.release()
            countdownLeft = 0
            countingDown = false
            // Tambem no caminho de cancelamento: um toque durante a contagem diz que
            // quem treina esta no controle, e nao que a sessao deva ficar sem medir.
            measuring = true
            // Guardar as chamadas de onWeight durante a contagem nao basta: o
            // StepCounter conta desde a criacao da View e reemite os totais, entao o
            // primeiro frame depois daqui traria a caminhada ate o suporte dentro do
            // placar de peso. A linha de base e o que a tira.
            accumulator.startMeasuring()
        }
    }
    // sem metrônomo tocando não há grade; o último veredito deixa de valer
    LaunchedEffect(metronomePlaying) {
        if (!metronomePlaying) {
            lastJudgement = null
            cameraViewRef.value?.clearPauseBeat()
        }
    }
    // silencia o metrônomo quando a sessão é pausada, sem perder o BPM/estado "estava tocando"
    LaunchedEffect(paused) {
        cameraViewRef.value?.clearPauseBeat()
        perfMeter.discardWindow()   // o buraco da pausa não pode virar uma amostra de FPS baixíssimo
        if (paused) metronome.stop() else if (metronomePlaying) metronome.start()
    }
    // O relógio da gravação corre independente dos frames de pose: se dependesse
    // deles, sair do enquadramento congelaria o cronômetro e esconderia o problema.
    // Tempo correndo com o contador de amostras parado é exatamente o sinal de que
    // a pessoa saiu do quadro — a leitura mais útil durante a coleta.
    LaunchedEffect(recordingMovement) {
        while (recordingMovement) {
            val now = SystemClock.uptimeMillis()
            recordingElapsedMs = movementRecorder.elapsedMs(now)
            movementRecorder.stopIfExpired(now)
            if (!movementRecorder.isRecording) recordingMovement = false
            delay(100)
        }
    }
    // trocar o rótulo no meio de uma gravação misturaria dois passos no mesmo
    // bloco r<n>, que depois não tem como separar
    LaunchedEffect(captureLabel) {
        if (movementRecorder.isRecording) {
            movementRecorder.stop()
            recordingMovement = false
        }
    }
    // pausar no meio de uma gravação truncaria o passo: encerra a gravação em vez
    // de deixá-la correndo com um buraco no meio
    LaunchedEffect(paused) {
        if (paused && movementRecorder.isRecording) {
            movementRecorder.stop()
            recordingMovement = false
        }
    }
    // se o usuário desligar o metrônomo no meio do processo, desarma a captura contínua
    LaunchedEffect(metronomePlaying) {
        if (!metronomePlaying) {
            continuousArmed = false
            continuousCapturing = false
        }
    }

    // O modo vem da tela de Nova sessao, nao de chips sobre a camera: trocar de
    // modo no meio da danca zeraria o placar da sessao em andamento.
    LaunchedEffect(config.movementMode) {
        movementViewModel.setMode(config.movementMode)
    }
    // Portao do Desafio: so pede e so julga depois que o metronomo comeca. Sem
    // isto a primeira janela fecha 4,5 s depois de a tela abrir, descrevendo
    // alguem tocando no play e andando de costas para caber no quadro, e o que
    // ela decidisse entraria no placar antes de a sessao comecar.
    // Tambem keyado em `paused`: parar a sessao nao derruba `metronomePlaying`, e
    // sem isto uma janela de 4,5 s sobrevive a uma pausa curta e emenda amostras de
    // antes com as de depois. A decisao sai de features que descrevem um movimento
    // que nunca aconteceu, e entra no placar como acerto ou erro.
    LaunchedEffect(metronomePlaying, paused) {
        movementViewModel.setJudging(metronomePlaying && !paused)
    }
    // O rastro de marcacao grava um CSV com coordenadas de tornozelo por frame no
    // armazenamento do aparelho. Nada sai dali, mas e dado derivado do corpo de quem
    // nao consentiu com coleta, e ate aqui era ligado em todo build debug. Passa a
    // depender do mesmo interrruptor que o resto do aparato.
    LaunchedEffect(collectMode, cameraViewRef.value) {
        if (collectMode) cameraViewRef.value?.startMarkingTrace()
    }

    Box(modifier = modifier.fillMaxSize().background(Color(0xFF0A0A0C))) {
        if (hasPermission) {
            AndroidView(
                factory = { ctx ->
                    PoseCameraView(ctx).also {
                        it.onPoseUnavailable = { poseUnavailable = true }
                        it.onFrameTiming = { deliveredAtMs, latencyMs ->
                            if (!pausedState.value) perfMeter.onFrame(deliveredAtMs, latencyMs)
                        }
                        it.onPostureResult = { result ->
                            postureResult = result
                            if (!pausedState.value && measuringState.value) {
                                accumulator.onPosture(result)
                            }
                        }
                        it.onCameraGuide = { result ->
                            framingHintText = framingSmoother.accept(framingHint(result))
                        }
                        it.onPersonDetected = { present ->
                            // Sem ninguém no quadro o último veredito de
                            // enquadramento deixa de valer: é isto que faz a dica
                            // virar "posicione-se" em vez de repetir o "afaste-se"
                            // de quando havia alguém. Com alguém no quadro quem
                            // alimenta o suavizador é o onCameraGuide, logo abaixo,
                            // para que cada quadro conte uma vez só.
                            if (!present) {
                                framingHintText = framingSmoother.accept(framingHint(null))
                            }
                        }
                        it.onWeightInfo = { info ->
                            weightInfo = info
                            if (!pausedState.value && measuringState.value) {
                                accumulator.onWeight(info)
                            }
                        }
                        it.onPoseFrame = { frameTimeMs ->
                            // currentLandmarks ja esta atualizado quando este
                            // callback dispara (ver PoseCameraView.onResults), entao
                            // o frame lido aqui e o corrente, nao o anterior.
                            if (!pausedState.value) {
                                cameraViewRef.value?.currentLandmarks
                                    ?.toPoseSample(frameTimeMs)
                                    ?.let(movementViewModel::onPose)
                                // Placar do Desafio para o resultado da sessao. Le o
                                // estado depois do onPose, nao o movementState da
                                // composicao, que so chega no proximo frame. Em modo
                                // Livre registra o modo com placar zero, e e isso que
                                // deixa o cartao dizer "modo livre" em vez de "0%".
                                if (measuringState.value) {
                                    movementViewModel.state.value.let { ms ->
                                        accumulator.onMovement(ms.mode, ms.hits, ms.misses)
                                    }
                                }
                            }
                            if (!pausedState.value && movementRecorder.isRecording) {
                                movementRecorder.onFrame(frameTimeMs)?.let { meta ->
                                    captureAndUpload(meta)
                                }
                                // reflete também a parada automática no limite de duração
                                recordingMovement = movementRecorder.isRecording
                                recordedSamples = movementRecorder.sampleCount
                            }
                        }
                        // O ritmo é julgado pela pisada (o pé que se moveu e parou), não pela
                        // troca de peso: na base 1 a razão do quadril chega 150–375 ms atrasada.
                        it.onFootLanding = { landing ->
                            if (!pausedState.value && measuringState.value) {
                                // nulo quando o metrônomo está desligado: sem grade, sem veredito
                                accumulator.onStep(landing.atMs)?.let { judgement ->
                                    lastJudgement = judgement
                                }
                            }
                        }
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
            PermissionPrompt(onGrant = { launcher.launch(Manifest.permission.CAMERA) }, onBack = onBack)
        }

        // ── HUD superior: timer ──────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.35f))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            TimerControl(elapsed, totalSeconds, paused) { paused = !paused }
        }

        // botão alternar câmera
        if (hasPermission) {
            HudGlassButton(
                icon = Icons.Rounded.FlipCameraAndroid,
                contentDescription = "Alternar câmera",
                onClick = {
                    perfMeter.discardWindow()   // a troca recria o detector: janela de FPS inválida
                    cameraViewRef.value?.switchCamera()
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 16.dp),
            )

            // módulo de transferência de peso — onde ficava o painel da OverlayView
            WeightBadge(
                info = weightInfo,
                modifier = Modifier.align(Alignment.TopStart).padding(top = 16.dp, start = 16.dp),
            )
        }

        // aviso: pose indisponível (ex.: emulador sem lib nativa)
        if (poseUnavailable) {
            Text(
                "Detecção de pose indisponível neste dispositivo — use um celular físico.",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 88.dp, start = 24.dp, end = 24.dp)
                    .clip(Shapes.pill)
                    .background(Color(0xFF141418).copy(alpha = 0.82f))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        // ── HUD inferior ───────────────────────────────────────────
        // Dois blocos, para poderem ser arrumados de dois jeitos. Em retrato vão
        // empilhados, como sempre. Deitado, a pilha é mais alta que a tela: o bloco do
        // passo cobria o cartão de apoio e o "Encerrar sessão" saía do quadro, sem
        // como terminar a sessão. Aí vão lado a lado — retorno à esquerda, controles à
        // direita.
        val feedbackBlocks: @Composable () -> Unit = {
            // Enquadramento vem primeiro: com o corpo fora do quadro, nenhum dos
            // outros módulos está medindo o que diz medir. Some sozinho quando o
            // enquadramento fica ideal — ver framingHint.
            if (hasPermission) FramingPill(hint = framingHintText)
            // Ordem deliberada: numa sessao de Desafio o que a pessoa precisa ler
            // primeiro, de relance, e o que fazer agora.
            if (hasPermission) {
                MovementHud(state = movementState)
            }
            if (metronomePlaying) RhythmBadge(lastJudgement)
            if (hasPermission) PostureBadge(postureResult)
        }
        val controlBlocks: @Composable () -> Unit = {
            MetronomeControl(
                bpm = metronomeBpm,
                playing = metronomePlaying,
                activeBeat = metronomeBeat,
                pattern = config.beatPattern,
                onBpmChange = { bpm -> onConfigChange { it.copy(bpm = bpm) } },
                onTogglePlay = {
                    when {
                        metronomePlaying -> { metronomePlaying = false; metronome.stop() }
                        countingDown -> countingDown = false   // toque durante a contagem cancela
                        else -> countingDown = true
                    }
                },
            )
            // Aparato de coleta de dataset: atras do interruptor do Perfil. Numa
            // apresentacao publica isto nao e so ruido na tela, e dado de coleta
            // misturado com gente que nao consentiu com coleta.
            if (collectMode) {
                CaptureLabelPill(label = captureLabel, onClick = { showLabelPicker = true })
                MovementRecordButton(
                    recording = recordingMovement,
                    samples = recordedSamples,
                    elapsedMs = recordingElapsedMs,
                    // Gravar a 10 Hz com um rótulo de postura armado despeja centenas
                    // de amostras de trajetória no dataset de postura, onde elas contam
                    // como poses — exatamente o tipo de erro que só aparece no treino.
                    enabled = captureLabel.subject.group == CaptureGroup.MOVEMENT,
                    onClick = {
                        if (movementRecorder.isRecording) {
                            movementRecorder.stop()
                            recordingMovement = false
                        } else {
                            val par = (participant?.number ?: 0) to captureLabel.subject
                            if (!recordedPairs.add(par)) {
                                Toast.makeText(
                                    context,
                                    "${participant?.token ?: "Sem participante"} já gravou " +
                                        "${captureLabel.subject.shortDisplay} — trocou de pessoa?",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                            // mesma base de tempo dos frames da câmera (uptimeMillis),
                            // senão a grade de amostragem nasce deslocada
                            movementRecorder.start(SystemClock.uptimeMillis())
                            recordingMovement = true
                            recordedSamples = 0
                            recordingElapsedMs = 0L
                        }
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RegisterButton(
                        count = snapshots.size,
                        onClick = {
                            // sem pose no enquadramento a captura não acontece; antes
                            // disso o toque falhava em silêncio e a linha que faltava
                            // só apareceria depois, na planilha
                            if (!captureAndUpload()) {
                                Toast.makeText(
                                    context,
                                    "Ninguém no enquadramento — nada foi registrado",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                    )
                    ContinuousCaptureButton(
                        armed = continuousArmed,
                        capturing = continuousCapturing,
                        enabled = metronomePlaying,
                        onClick = {
                            when {
                                continuousCapturing -> Unit // ciclo em andamento, não cancela
                                continuousArmed -> continuousArmed = false // cancela o aviso
                                else -> continuousArmed = true
                            }
                        },
                    )
                }
            }
            EndButton { finish() }
        }
        val landscape =
            LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (landscape) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp)
                    .navigationBarsOrMinPadding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) { feedbackBlocks() }
                // Com o modo coleta ligado os controles passam da altura da tela
                // deitada; a rolagem garante que o Encerrar continue alcançável.
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) { controlBlocks() }
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 20.dp, end = 16.dp)
                    .navigationBarsOrMinPadding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                feedbackBlocks()
                controlBlocks()
            }
        }

        // veil de pausa
        if (paused) {
            PausedVeil(onResume = { paused = false }, onEnd = { finish() })
        }

        // seletor do rótulo de coleta (sobrepõe a câmera enquanto está aberto)
        if (showLabelPicker && collectMode) {
            CaptureLabelPicker(
                current = captureLabel,
                onChange = { labelSelection = it },
                onParticipantNext = viewModel::nextParticipant,
                onParticipantPrevious = viewModel::previousParticipant,
                onDismiss = { showLabelPicker = false },
            )
        }

        if (countdownLeft > 0) {
            CountdownOverlay(countdownLeft, Modifier.align(Alignment.Center))
        }

        // resultados de debug (substitui a tela após encerrar)
        if (showDebugResults) {
            DebugResultsOverlay(
                snapshots = snapshots,
                onClose = { endSession() },
            )
        }
    }
}

@Composable
private fun TimerControl(elapsed: Int, totalSeconds: Int, paused: Boolean, onPause: () -> Unit) {
    val mm = (elapsed / 60).toString().padStart(2, '0')
    val ss = (elapsed % 60).toString().padStart(2, '0')
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HudGlassButton(
            icon = if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
            contentDescription = if (paused) "Continuar" else "Pausar",
            onClick = onPause,
        )
        Text(
            "$mm:$ss",
            fontFamily = MonoFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            color = Color.White,
            modifier = Modifier.clip(Shapes.pill).background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 10.dp, vertical = 3.dp),
        )
        Box(
            modifier = Modifier.width(84.dp).height(3.dp).clip(Shapes.pill).background(Color.White.copy(alpha = 0.15f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth((elapsed.toFloat() / totalSeconds).coerceIn(0f, 1f))
                    .height(3.dp)
                    .background(DcaTheme.colors.accent),
            )
        }
    }
}

/**
 * Módulo de postura em uma linha. O feedback é curto e direto por decisão de
 * projeto: quem está dançando não lê parágrafo.
 */
@Composable
private fun PostureBadge(result: PostureResult) {
    val (text, tint, icon) = when (result) {
        PostureResult.Good ->
            Triple("Postura OK", Color(0xFF34D399), Icons.Rounded.CheckCircle)

        PostureResult.Unknown ->
            Triple(
                "Procurando você no enquadramento",
                Color.White.copy(alpha = 0.55f),
                Icons.Rounded.PersonSearch,
            )

        is PostureResult.Bad -> Triple(
            result.issues.joinToString(" · ") { it.label },
            Color(0xFFF87171),
            Icons.Rounded.WarningAmber,
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .clip(Shapes.pill)
            .background(Color(0xFF141418).copy(alpha = 0.82f))
            .border(1.dp, tint.copy(alpha = 0.35f), Shapes.pill)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Módulo de ritmo: como a última transferência de peso caiu em relação à batida.
 * Enquanto nenhuma transferência foi julgada, convida a começar em vez de mostrar
 * um veredito vazio.
 */
/** Segundos de contagem antes do metrônomo começar. */
private const val COUNTDOWN_SECONDS = 5
private const val COUNTDOWN_TONE_VOLUME = 80
private const val COUNTDOWN_TONE_MS = 150

/** Número grande no centro da câmera, legível a alguns metros. */
@Composable
private fun CountdownOverlay(secondsLeft: Int, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(Shapes.lg)
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 40.dp, vertical = 20.dp),
    ) {
        Text(
            "$secondsLeft",
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 120.sp,
            color = Color.White,
        )
        Text(
            "Metrônomo em instantes · toque ▶ para cancelar",
            fontSize = 13.sp,
            color = Color.White.copy(alpha = 0.8f),
        )
    }
}

@Composable
private fun RhythmBadge(judgement: RhythmJudgement?) {
    val (text, tint) = when (judgement?.timing) {
        null -> "Dance no tempo do metrônomo" to Color.White.copy(alpha = 0.55f)
        RhythmTiming.ON_TIME -> "No tempo" to Color(0xFF34D399)
        RhythmTiming.EARLY -> "Adiantado ${-judgement.offsetMs} ms" to Color(0xFFF59E0B)
        RhythmTiming.LATE -> "Atrasado ${judgement.offsetMs} ms" to Color(0xFFF59E0B)
    }

    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = tint,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .clip(Shapes.pill)
            .background(Color(0xFF141418).copy(alpha = 0.82f))
            .border(1.dp, tint.copy(alpha = 0.35f), Shapes.pill)
            .padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

/** Módulo de transferência de peso: pé de apoio no momento e placar de acertos. */
@Composable
private fun WeightBadge(info: WeightInfo, modifier: Modifier = Modifier) {
    val (label, tint) = when (info.leg) {
        WeightLeg.LEFT -> "Esquerda" to Color(0xFF40C4FF)
        WeightLeg.RIGHT -> "Direita" to Color(0xFFFFB432)
        WeightLeg.NEUTRAL -> "Neutro" to Color.White.copy(alpha = 0.7f)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .clip(Shapes.lg)
            .background(Color(0xFF141418).copy(alpha = 0.82f))
            .border(1.dp, Color.White.copy(alpha = 0.1f), Shapes.lg)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            "APOIO",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.55f),
        )
        Text(label, style = MaterialTheme.typography.titleMedium, color = tint)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "✓ ${info.correctCount}",
                fontFamily = MonoFontFamily,
                fontSize = 12.sp,
                color = Color(0xFF34D399),
            )
            Text(
                "✗ ${info.errorCount}",
                fontFamily = MonoFontFamily,
                fontSize = 12.sp,
                color = Color(0xFFF87171),
            )
        }
        if (info.showError) {
            Text(
                "Marcação incorreta",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFF87171),
            )
        }
    }
}

@Composable
private fun RegisterButton(count: Int, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(44.dp)
            .clip(Shapes.pill)
            .background(DcaTheme.colors.accent.copy(alpha = 0.9f))
            .clickable(onClick = onClick)
            .padding(horizontal = 28.dp),
    ) {
        Text(
            if (count == 0) "Registrar" else "Registrar  ($count)",
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
        )
    }
}

/**
 * Gravação de um movimento inteiro: toca para iniciar, executa o passo, toca para
 * parar. Enquanto ativa, amostra os pontos corporais a 10 Hz ([MovementRecorder]).
 *
 * Mostra tempo e número de amostras porque uma gravação curta demais não descreve
 * a trajetória, e sem o contador não há como perceber isso antes de olhar a
 * planilha — se a pessoa sair do enquadramento, o tempo corre e as amostras não.
 */
@Composable
private fun MovementRecordButton(
    recording: Boolean,
    samples: Int,
    elapsedMs: Long,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val bg = when {
        recording -> Color(0xFFEF4444)
        enabled -> Color.White.copy(alpha = 0.12f)
        else -> Color.White.copy(alpha = 0.06f)
    }
    val label = when {
        recording -> "■  Gravando  %.1fs · %d".format(elapsedMs / 1000f, samples)
        enabled -> "●  Gravar movimento"
        // o texto da pílula não pode quebrar linha; o seletor fica logo acima,
        // então "um passo" já diz onde escolher
        else -> "●  Escolha um passo"
    }
    val fg = if (enabled || recording) Color.White else Color.White.copy(alpha = 0.35f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(44.dp)
            .clip(Shapes.pill)
            .background(bg)
            .border(1.dp, Color.White.copy(alpha = if (recording) 0.3f else 0.1f), Shapes.pill)
            .clickable(enabled = enabled || recording, onClick = onClick)
            .padding(horizontal = 22.dp),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = fg, maxLines = 1)
    }
}

/**
 * Captura contínua: sincronizada com o compasso do metrônomo. Ao ativar, avisa que a
 * captura vai acontecer no próximo ciclo (1-2-3-Pausa); quando o ciclo seguinte começa,
 * registra um snapshot em cada um dos 4 tempos. Exige o metrônomo tocando.
 */
@Composable
private fun ContinuousCaptureButton(armed: Boolean, capturing: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val bg = when {
        capturing -> Color(0xFFEF4444) // vermelho: capturando agora
        armed -> Color(0xFFF59E0B)     // laranja: aviso, captura no próximo ciclo
        enabled -> Color.White.copy(alpha = 0.12f)
        else -> Color.White.copy(alpha = 0.06f)
    }
    val label = when {
        capturing -> "Capturando…"
        armed -> "Próx. ciclo"
        else -> "Contínua"
    }
    val textColor = if (enabled || armed || capturing) Color.White else Color.White.copy(alpha = 0.35f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(44.dp)
            .clip(Shapes.pill)
            .background(bg)
            .border(1.dp, Color.White.copy(alpha = if (armed || capturing) 0.3f else 0.1f), Shapes.pill)
            .clickable(enabled = enabled || armed, onClick = onClick)
            .padding(horizontal = 20.dp),
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = textColor)
    }
}

@Composable
private fun DebugResultsOverlay(snapshots: List<DebugSnapshot>, onClose: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context   = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF0141418))
            .pointerInput(Unit) { detectTapGestures { } } // ver CaptureLabelPicker
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(48.dp))
        Text(
            "Dados Registrados — ${snapshots.size} captura${if (snapshots.size != 1) "s" else ""}",
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = Color.White,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            snapshots.forEach { snap -> SnapshotCard(snap) }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            DcaOutlinedButton(
                "Copiar tudo",
                onClick = {
                    clipboard.setText(AnnotatedString(snapshots.toClipboardText()))
                    Toast.makeText(context, "Copiado!", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.weight(1f),
            )
            DcaFilledButton(
                "Encerrar",
                onClick = onClose,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.navigationBarsOrMinPadding(24.dp))
    }
}

@Composable
private fun SnapshotCard(snap: DebugSnapshot) {
    val entries = listOf(
        "NAR  " to snap.nose,
        "ORE-E" to snap.leftEar,      "ORE-D" to snap.rightEar,
        "OMB-E" to snap.leftShoulder, "OMB-D" to snap.rightShoulder,
        "QDR-E" to snap.leftHip,      "QDR-D" to snap.rightHip,
        "JOE-E" to snap.leftKnee,     "JOE-D" to snap.rightKnee,
        "TRN-E" to snap.leftAnkle,    "TRN-D" to snap.rightAnkle,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(Shapes.md)
            .background(Color(0xFF1E1E26))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            snap.label,
            fontWeight = FontWeight.Bold,
            color = DcaTheme.colors.accent,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        entries.forEach { (label, xyz) ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold,
                    fontSize = 12.sp, color = Color.Cyan, modifier = Modifier.width(48.dp))
                Text("x=%.3f  y=%.3f  z=%.3f".format(xyz.x, xyz.y, xyz.z),
                    fontFamily = MonoFontFamily, fontSize = 12.sp, color = Color.White)
            }
        }
        // linha de métricas derivadas
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("CALC ", fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold,
                fontSize = 12.sp, color = Color.Yellow, modifier = Modifier.width(48.dp))
            Text("span=%.3f  Zdiff=%.3f  thr=-%.3f (OF fora das regras)".format(
                    snap.shoulderSpan, snap.zDiff, PostureValidator.SHOULDER_FORWARD_THRESHOLD),
                fontFamily = MonoFontFamily, fontSize = 12.sp, color = Color.White)
        }
        // portão de vista frontal — diz se a inclinação lateral foi avaliada ou ignorada
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val frontal = snap.frontality >= PostureValidator.MIN_FRONTAL_RATIO
            Text("VISTA", fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold,
                fontSize = 12.sp, color = Color.Yellow, modifier = Modifier.width(48.dp))
            Text("razao=%.3f  min=%.2f  %s".format(
                    snap.frontality, PostureValidator.MIN_FRONTAL_RATIO,
                    if (frontal) "frontal" else "fora de frente"),
                fontFamily = MonoFontFamily, fontSize = 12.sp,
                color = if (frontal) Color.White else Color(0xFFFFB300))
        }
    }
}

@Composable
private fun EndButton(onEnd: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .height(52.dp)
            .clip(Shapes.pill)
            .background(Color(0xFF141418).copy(alpha = 0.82f))
            .border(1.dp, Color.White.copy(alpha = 0.1f), Shapes.pill)
            .clickable(onClick = onEnd)
            .padding(horizontal = 28.dp),
    ) {
        Icon(Icons.Rounded.StopCircle, contentDescription = null, tint = Color(0xFFF87171), modifier = Modifier.size(20.dp))
        Text("Encerrar sessão", style = MaterialTheme.typography.titleMedium, color = Color.White)
    }
}

@Composable
private fun PausedVeil(onResume: () -> Unit, onEnd: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            // ver CaptureLabelPicker: o véu precisa consumir o toque, senão um tap
            // nele aciona os botões de captura por baixo com a sessão pausada
            .pointerInput(Unit) { detectTapGestures { } },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.Pause, contentDescription = null, tint = Color.White, modifier = Modifier.size(64.dp))
        Spacer(Modifier.height(16.dp))
        Text("Pausado", fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Color.White)
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DcaOutlinedButton("Encerrar", onClick = onEnd)
            DcaFilledButton("Continuar", onClick = onResume, leadingIcon = Icons.Rounded.PlayArrow, height = 48)
        }
    }
}

@Composable
private fun HudGlassButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Color(0xFF141418).copy(alpha = 0.7f))
            .border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape)
            .clickable(onClick = onClick),
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun PermissionPrompt(onGrant: () -> Unit, onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Rounded.Videocam, contentDescription = null, tint = Color.White, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            "Precisamos da câmera para analisar sua dança em tempo real.",
            style = MaterialTheme.typography.bodyLarge, color = Color.White, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        DcaFilledButton("Permitir câmera", onClick = onGrant)
        Spacer(Modifier.height(8.dp))
        DcaOutlinedButton("Voltar", onClick = onBack)
    }
}
