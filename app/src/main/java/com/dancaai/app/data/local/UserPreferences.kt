package com.dancaai.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.preferencesDataStore: DataStore<Preferences> by preferencesDataStore(name = "user_prefs")

/** Preferências e identificação do usuário, escolhidas no onboarding e no perfil. */
data class UserSettings(
    val name: String = "",
    val levelId: String = DEFAULT_LEVEL_ID,
    val onboardingDone: Boolean = false,
    /**
     * Pulso no beat do metrônomo.
     *
     * Padrão desligado, e o padrão importa desde que o interruptor passou a ter
     * efeito: o uso previsto é o celular num suporte a alguns metros, onde ninguém
     * sente o pulso e o aparelho só vibra contra o apoio durante a sessão inteira.
     * Serve a quem treina perto do aparelho, e essa pessoa liga.
     */
    val vibrationEnabled: Boolean = false,
    /**
     * Se o aparato de coleta de dataset aparece na tela de Treino.
     *
     * Padrão desligado, e o padrão importa: enquanto a primeira emissão do
     * DataStore não chega, é este valor que vale. Ligado, piscaria código de
     * participante na tela de quem nunca consentiu com coleta.
     */
    val collectModeEnabled: Boolean = false,
    /**
     * Participante corrente da coleta de dataset, como número (0 = nenhum
     * armado). Vive aqui, e não no estado da tela de Treino, para que reabrir a
     * tela no meio de uma coleta não zere a contagem — ver `ParticipantId`.
     */
    val collectParticipant: Int = 0,
) {
    val firstName: String get() = name.trim().substringBefore(' ')

    val initial: String get() = firstName.take(1).uppercase()

    companion object {
        const val DEFAULT_LEVEL_ID = "intermediario"
    }
}

class UserPreferences(context: Context) {

    private val store = context.applicationContext.preferencesDataStore

    val settings: Flow<UserSettings> = store.data.map { prefs ->
        UserSettings(
            name = prefs[KEY_NAME].orEmpty(),
            levelId = prefs[KEY_LEVEL] ?: UserSettings.DEFAULT_LEVEL_ID,
            onboardingDone = prefs[KEY_ONBOARDING_DONE] ?: false,
            vibrationEnabled = prefs[KEY_VIBRATION] ?: false,
            collectModeEnabled = prefs[KEY_COLLECT_MODE] ?: false,
            collectParticipant = prefs[KEY_COLLECT_PARTICIPANT] ?: 0,
        )
    }

    suspend fun completeOnboarding(name: String, levelId: String) {
        store.edit { prefs ->
            prefs[KEY_NAME] = name.trim()
            prefs[KEY_LEVEL] = levelId
            prefs[KEY_ONBOARDING_DONE] = true
        }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        store.edit { it[KEY_VIBRATION] = enabled }
    }

    /** Liga ou desliga o aparato de coleta na tela de Treino. */
    suspend fun setCollectModeEnabled(enabled: Boolean) {
        store.edit { it[KEY_COLLECT_MODE] = enabled }
    }

    /** Troca o participante da coleta; 0 limpa o campo. */
    suspend fun setCollectParticipant(number: Int) {
        store.edit { it[KEY_COLLECT_PARTICIPANT] = number.coerceAtLeast(0) }
    }

    private companion object {
        val KEY_NAME = stringPreferencesKey("name")
        val KEY_LEVEL = stringPreferencesKey("level")
        val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val KEY_VIBRATION = booleanPreferencesKey("vibration")
        val KEY_COLLECT_MODE = booleanPreferencesKey("collect_mode")
        val KEY_COLLECT_PARTICIPANT = intPreferencesKey("collect_participant")
    }
}
