package com.dancaai.app.data

import android.content.Context
import com.dancaai.app.PostureIssue
import com.dancaai.app.analysis.movement.MovementMode
import com.dancaai.app.data.local.DancaDatabase
import com.dancaai.app.data.local.SessionEntity
import com.dancaai.app.data.local.UserPreferences
import com.dancaai.app.data.local.UserSettings
import com.dancaai.app.data.model.HistorySummary
import com.dancaai.app.data.model.HomeSummary
import com.dancaai.app.data.model.ModuleScores
import com.dancaai.app.data.model.ProfileSummary
import com.dancaai.app.data.model.RhythmMetrics
import com.dancaai.app.data.model.Session
import com.dancaai.app.data.model.SessionConfig
import com.dancaai.app.data.model.SessionMetrics
import com.dancaai.app.data.model.SessionOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Porta única de acesso ao histórico de sessões e às preferências do usuário.
 * As telas observam os Flows daqui — nenhuma delas conhece Room ou DataStore.
 */
class SessionRepository(context: Context) {

    private val appContext = context.applicationContext
    private val dao = DancaDatabase.get(context).sessionDao()
    private val preferences = UserPreferences(context)

    val settings: Flow<UserSettings> = preferences.settings

    val history: Flow<List<Session>> = dao.observeAll().map { entities ->
        entities.map { it.toSession() }
    }

    val historySummary: Flow<HistorySummary> = dao.observeAll().map { it.toHistorySummary() }

    val homeSummary: Flow<HomeSummary> =
        combine(dao.observeAll(), preferences.settings) { entities, user ->
            entities.toHomeSummary(user)
        }

    /** O tamanho do banco é lido do disco, daí o [Dispatchers.IO]. */
    val profile: Flow<ProfileSummary> =
        combine(dao.observeAll(), preferences.settings) { entities, user ->
            entities.toProfileSummary(user, databaseSizeBytes())
        }.flowOn(Dispatchers.IO)

    /** Grava a sessão recém-encerrada e devolve o id gerado. */
    suspend fun saveSession(
        config: SessionConfig,
        startedAtEpochMs: Long,
        actualDurationSec: Int,
        metrics: SessionMetrics = SessionMetrics(),
    ): Long = dao.insert(sessionEntityOf(config, startedAtEpochMs, actualDurationSec, metrics))

    suspend fun findSession(id: Long): Session? = dao.findById(id)?.toSession()

    /** A sessão com a anterior ao lado, para a tela de Resultado comparar as medições. */
    suspend fun findOutcome(id: Long): SessionOutcome? {
        val entity = dao.findById(id) ?: return null
        return SessionOutcome(
            session = entity.toSession(),
            previous = dao.findPrevious(entity.startedAtEpochMs)?.toSession(),
        )
    }

    suspend fun clearHistory() = dao.deleteAll()

    suspend fun completeOnboarding(name: String, levelId: String) =
        preferences.completeOnboarding(name, levelId)

    suspend fun setVibrationEnabled(enabled: Boolean) = preferences.setVibrationEnabled(enabled)

    suspend fun setVoiceFeedbackEnabled(enabled: Boolean) =
        preferences.setVoiceFeedbackEnabled(enabled)

    /** Liga ou desliga o aparato de coleta na tela de Treino. */
    suspend fun setCollectModeEnabled(enabled: Boolean) =
        preferences.setCollectModeEnabled(enabled)

    /** Participante corrente da coleta de dataset; 0 limpa o campo. */
    suspend fun setCollectParticipant(number: Int) =
        preferences.setCollectParticipant(number)

    /**
     * Espaço ocupado pelo histórico, somando os arquivos auxiliares do SQLite: o
     * WAL sozinho pode ser maior que o `.db`, e ignorá-lo subestimaria o total que
     * o usuário apaga ao limpar o histórico.
     */
    private fun databaseSizeBytes(): Long =
        listOf("", "-wal", "-shm").sumOf { suffix ->
            appContext.getDatabasePath(DancaDatabase.NAME + suffix).length()
        }
}

// ─────────────────────────── mapeamento e agregação ───────────────────────────

private const val HISTORY_WINDOW_DAYS = 30
private const val WEEK_DAYS = 7

private val LOCALE_BR: Locale = Locale.forLanguageTag("pt-BR")

/** Inicial do dia da semana, indexada por Calendar.DAY_OF_WEEK - 1 (domingo = 0). */
private val WEEKDAY_INITIALS = listOf("D", "S", "T", "Q", "Q", "S", "S")

private fun SessionEntity.sessionMetrics() = SessionMetrics(
    poseFrames = poseFrames,
    goodPostureFrames = goodPostureFrames,
    postureIssueCounts = decodeIssueCounts(postureIssuesCsv),
    correctTransitions = correctTransitions,
    errorTransitions = errorTransitions,
    rhythm = RhythmMetrics(
        onTimeTransitions = rhythmOnTime,
        earlyTransitions = rhythmEarly,
        lateTransitions = rhythmLate,
        absOffsetSumMs = rhythmAbsOffsetSumMs,
        transitionIntervalSumMs = rhythmIntervalSumMs,
        transitionIntervalCount = rhythmIntervalCount,
    ),
    movementMode = MOVEMENT_MODES_BY_NAME[movementMode],
    movementHits = movementHits,
    movementMisses = movementMisses,
)

/**
 * Modo gravado de volta para enum; nulo quando a coluna está vazia (sessão
 * anterior à migração) ou guarda um nome que o enum não tem mais — mesmo
 * princípio de [decodeIssueCounts]: um modo renomeado some do histórico em vez de
 * derrubar a leitura.
 */
private val MOVEMENT_MODES_BY_NAME: Map<String, MovementMode> =
    MovementMode.entries.associateBy { it.name }

/**
 * Índice de cada módulo, derivado das medições gravadas.
 *
 * Não é uma fórmula de pontuação: é a proporção que o módulo mediu, reescalada de
 * 0 a 100. Nenhuma ponderação entre módulos é inventada aqui — a única média é a
 * de [ModuleScores.total], e os pesos definitivos saem da calibração com
 * praticantes de forró. Por derivar na leitura, e não na gravação, vale também
 * para as sessões já no banco.
 *
 * Nulo onde o módulo não mediu nada, e isso importa: num Desafio sem o `.tflite`
 * nos assets nenhum passo é julgado, e um zero ali seria lido como desempenho
 * péssimo em vez de ausência de medição.
 */
internal fun SessionEntity.moduleScores(): ModuleScores {
    val metrics = sessionMetrics()
    return ModuleScores(
        weight = metrics.correctTransitionRatio?.toScore(),
        posture = metrics.goodPostureRatio?.toScore(),
        rhythm = metrics.rhythm.onTimeRatio?.toScore(),
        movement = metrics.movementHitRatio?.toScore(),
    )
}

/**
 * Proporção medida em índice de 0 a 100.
 *
 * O `coerceIn` não é defensividade decorativa: uma gravação antiga com
 * contadores inconsistentes (mais frames conformes que frames avaliados) sairia
 * daqui acima de 100 e pintaria a Home com um número impossível.
 */
private fun Float.toScore(): Int = (this * 100).roundToInt().coerceIn(0, 100)

private fun SessionEntity.toSession(): Session {
    val style = DanceCatalog.styleById(styleId)
    return Session(
        id = id,
        styleName = style.name,
        emoji = style.emoji,
        date = formatSessionDate(startedAtEpochMs),
        durationMin = (actualDurationSec / 60f).roundToInt().coerceAtLeast(1),
        scores = moduleScores(),
        metrics = sessionMetrics(),
    )
}

/**
 * Monta a linha do banco a partir da configuração e das medições da sessão.
 *
 * Fora da classe e longe do Room de propósito: é a única parte da gravação que dá
 * para testar sem aparelho.
 */
internal fun sessionEntityOf(
    config: SessionConfig,
    startedAtEpochMs: Long,
    actualDurationSec: Int,
    metrics: SessionMetrics,
): SessionEntity = SessionEntity(
    styleId = config.styleId,
    startedAtEpochMs = startedAtEpochMs,
    plannedDurationSec = config.durationSec,
    actualDurationSec = actualDurationSec,
    bpm = config.bpm,
    beatPattern = config.beatPattern.name,
    poseFrames = metrics.poseFrames,
    goodPostureFrames = metrics.goodPostureFrames,
    postureIssuesCsv = encodeIssueCounts(metrics.postureIssueCounts),
    correctTransitions = metrics.correctTransitions,
    errorTransitions = metrics.errorTransitions,
    rhythmOnTime = metrics.rhythm.onTimeTransitions,
    rhythmEarly = metrics.rhythm.earlyTransitions,
    rhythmLate = metrics.rhythm.lateTransitions,
    rhythmAbsOffsetSumMs = metrics.rhythm.absOffsetSumMs,
    rhythmIntervalSumMs = metrics.rhythm.transitionIntervalSumMs,
    rhythmIntervalCount = metrics.rhythm.transitionIntervalCount,
    // Da configuracao, nao das medicoes: `onMovement` so e chamado com pessoa
    // detectada, entao numa sessao em que o MediaPipe nunca viu ninguem o modo
    // chegaria vazio aqui e o cartao chamaria uma sessao de agora de "sessao
    // anterior ao modulo". A configuracao sabe o modo em que a sessao rodou.
    movementMode = config.movementMode.name,
    movementHits = metrics.movementHits,
    movementMisses = metrics.movementMisses,
)

/**
 * Serializa as contagens de desvio como `NOME:n;NOME:n`, usando o nome da
 * constante do enum — identificador estável, ao contrário do texto exibido, que
 * pode ser reescrito sem invalidar as sessões já gravadas.
 */
internal fun encodeIssueCounts(counts: Map<PostureIssue, Int>): String? =
    counts.takeIf { it.isNotEmpty() }
        ?.entries
        ?.joinToString(";") { "${it.key.name}:${it.value}" }

internal fun decodeIssueCounts(csv: String?): Map<PostureIssue, Int> =
    csv?.split(';')
        ?.mapNotNull { entry ->
            val name = entry.substringBeforeLast(':', "")
            val count = entry.substringAfterLast(':', "").toIntOrNull()
            // um desvio removido do enum some do histórico em vez de derrubar a leitura
            val issue = POSTURE_ISSUES_BY_NAME[name]
            if (issue == null || count == null) null else issue to count
        }
        ?.toMap()
        .orEmpty()

private val POSTURE_ISSUES_BY_NAME: Map<String, PostureIssue> =
    PostureIssue.entries.associateBy { it.name }

private fun List<SessionEntity>.averageScore(): Int? =
    mapNotNull { it.moduleScores().total }
        .takeIf { it.isNotEmpty() }
        ?.average()
        ?.roundToInt()

internal fun percentDelta(current: Int?, previous: Int?): Int? =
    if (current == null || previous == null || previous == 0) null
    else (((current - previous) / previous.toFloat()) * 100).roundToInt()

private fun List<SessionEntity>.toHistorySummary(): HistorySummary {
    val byDay = groupBy { daysAgo(it.startedAtEpochMs) }

    // barras do dia mais antigo da janela até hoje
    val bars = (HISTORY_WINDOW_DAYS - 1 downTo 0).map { day ->
        val ofDay = byDay[day].orEmpty()
        when {
            ofDay.isEmpty() -> 0
            // dia treinado mas sem módulo medido: 1 acende a barra, distinguindo-a de um dia parado
            else -> ofDay.averageScore() ?: 1
        }
    }

    val window = filter { daysAgo(it.startedAtEpochMs) in 0 until HISTORY_WINDOW_DAYS }
    val previous = filter {
        daysAgo(it.startedAtEpochMs) in HISTORY_WINDOW_DAYS until HISTORY_WINDOW_DAYS * 2
    }
    val average = window.averageScore()

    return HistorySummary(
        average = average,
        deltaPercent = percentDelta(average, previous.averageScore()),
        sessions = window.size,
        bars = bars,
    )
}

private fun List<SessionEntity>.toHomeSummary(user: UserSettings): HomeSummary {
    val byDay = groupBy { daysAgo(it.startedAtEpochMs) }
    val week = filter { daysAgo(it.startedAtEpochMs) in 0 until WEEK_DAYS }
    val previousWeek = filter { daysAgo(it.startedAtEpochMs) in WEEK_DAYS until WEEK_DAYS * 2 }
    val weekAverage = week.averageScore()

    return HomeSummary(
        greeting = greetingForNow(),
        firstName = user.firstName,
        initial = user.initial,
        // o DAO devolve da mais recente para a mais antiga
        lastSession = firstOrNull()?.toSession(),
        // um ponto por dia medido dos últimos 7, do mais antigo ao mais recente
        weekScores = (WEEK_DAYS - 1 downTo 0).mapNotNull { byDay[it]?.averageScore() },
        weekDays = lastWeekDayLabels(),
        weekAverage = weekAverage,
        weekDeltaPercent = percentDelta(weekAverage, previousWeek.averageScore()),
        weekSessions = week.size,
        streakDays = streakDays(),
    )
}

private fun List<SessionEntity>.toProfileSummary(
    user: UserSettings,
    storageBytes: Long,
): ProfileSummary = ProfileSummary(
    name = user.name,
    initial = user.initial,
    level = DanceCatalog.levelLabel(user.levelId),
    favoriteStyle = DanceCatalog.styleById(mostTrainedStyleId() ?: DanceCatalog.FORRO_ID).name,
    sessionsCount = size,
    streakDays = streakDays(),
    vibrationEnabled = user.vibrationEnabled,
    voiceFeedbackEnabled = user.voiceFeedbackEnabled,
    collectModeEnabled = user.collectModeEnabled,
    storageBytes = storageBytes,
)

/**
 * Estilo mais treinado no histórico; nulo sem sessões. Hoje o catálogo só tem
 * forró, mas derivar do histórico em vez de fixar o nome evita que o perfil
 * minta no dia em que um segundo estilo entrar.
 */
internal fun List<SessionEntity>.mostTrainedStyleId(): String? =
    groupingBy { it.styleId }.eachCount().maxByOrNull { it.value }?.key

/** Dias consecutivos com pelo menos um treino. A sequência só vale se houve treino hoje ou ontem. */
internal fun List<SessionEntity>.streakDays(): Int {
    val days = map { daysAgo(it.startedAtEpochMs) }.toSet()
    var day = when {
        0 in days -> 0
        1 in days -> 1
        else -> return 0
    }
    var streak = 0
    while (day in days) {
        streak++
        day++
    }
    return streak
}

// ─────────────────────────────── datas ────────────────────────────────

private fun startOfDay(epochMs: Long): Long = Calendar.getInstance().apply {
    timeInMillis = epochMs
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

/**
 * Distância em dias de calendário até hoje: 0 = hoje, 1 = ontem.
 * O arredondamento absorve dias de 23 ou 25 horas em fusos com horário de verão.
 */
private fun daysAgo(epochMs: Long): Int {
    val diff = startOfDay(System.currentTimeMillis()) - startOfDay(epochMs)
    return (diff.toDouble() / 86_400_000.0).roundToInt()
}

private fun lastWeekDayLabels(): List<String> =
    (WEEK_DAYS - 1 downTo 0).map { day ->
        val calendar = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -day) }
        WEEKDAY_INITIALS[calendar.get(Calendar.DAY_OF_WEEK) - 1]
    }

private fun greetingForNow(): String =
    when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 0..11 -> "Bom dia,"
        in 12..17 -> "Boa tarde,"
        else -> "Boa noite,"
    }

private fun formatSessionDate(epochMs: Long): String {
    val date = Date(epochMs)
    val time = SimpleDateFormat("HH:mm", LOCALE_BR).format(date)
    return when (daysAgo(epochMs)) {
        0 -> "Hoje · $time"
        1 -> "Ontem · $time"
        in 2..6 -> {
            val weekday = SimpleDateFormat("EEE", LOCALE_BR).format(date)
                .removeSuffix(".")
                .replaceFirstChar { it.uppercase() }
            "$weekday · $time"
        }
        else -> {
            val day = SimpleDateFormat("dd MMM", LOCALE_BR).format(date).removeSuffix(".")
            "$day · $time"
        }
    }
}
