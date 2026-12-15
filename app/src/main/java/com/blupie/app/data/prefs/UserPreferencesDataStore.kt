package com.blupie.app.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.blupie.app.core.model.HandoffMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class UserPreferences(
    val hasCompletedOnboarding: Boolean = false,
    val activeHandoffId: String? = null,
    val defaultUpiPkg: String? = null,
    val preferredHandoffMode: HandoffMode = HandoffMode.UPI_CHOOSER_URI,
    val defaultReflectionDays: Int = 7,
    val biometricLockEnabled: Boolean = false,
    val notificationAutoCaptureEnabled: Boolean = true,
    val notificationPromptDismissed: Boolean = false,
    val spentOnPresets: List<String> = DEFAULT_SPENT_ON_PRESETS,
    val aiModelPath: String? = null,
    val activeAiSessionId: String? = null,
)

val DEFAULT_SPENT_ON_PRESETS = listOf("Myself", "Mom", "Papa", "Babe", "Ankit", "Friends")

@Singleton
class UserPreferencesDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        val rawMode = prefs[KEY_PREFERRED_HANDOFF_MODE]
        val mode = rawMode?.let { runCatching { HandoffMode.valueOf(it) }.getOrNull() }
            ?: HandoffMode.UPI_CHOOSER_URI

        val rawPresets = prefs[KEY_SPENT_ON_PRESETS]
        val presets = if (rawPresets.isNullOrBlank()) {
            DEFAULT_SPENT_ON_PRESETS
        } else {
            rawPresets.split(PRESET_DELIMITER).map { it.trim() }.filter { it.isNotEmpty() }
                .ifEmpty { DEFAULT_SPENT_ON_PRESETS }
        }

        UserPreferences(
            hasCompletedOnboarding = prefs[KEY_ONBOARDING_DONE] ?: false,
            activeHandoffId = prefs[KEY_ACTIVE_HANDOFF_ID],
            defaultUpiPkg = prefs[KEY_DEFAULT_UPI_PKG],
            preferredHandoffMode = mode,
            defaultReflectionDays = prefs[KEY_DEFAULT_REFLECTION_DAYS] ?: 7,
            biometricLockEnabled = prefs[KEY_BIOMETRIC_LOCK] ?: false,
            notificationAutoCaptureEnabled = prefs[KEY_NOTIFICATION_AUTO_CAPTURE] ?: true,
            notificationPromptDismissed = prefs[KEY_NOTIFICATION_PROMPT_DISMISSED] ?: false,
            spentOnPresets = presets,
            aiModelPath = prefs[KEY_AI_MODEL_PATH],
            activeAiSessionId = prefs[KEY_ACTIVE_AI_SESSION_ID],
        )
    }

    suspend fun getActiveHandoffId(): String? = dataStore.data.first()[KEY_ACTIVE_HANDOFF_ID]

    suspend fun setActiveHandoffId(expenseId: String?) {
        dataStore.edit { prefs ->
            if (expenseId == null) {
                prefs.remove(KEY_ACTIVE_HANDOFF_ID)
            } else {
                prefs[KEY_ACTIVE_HANDOFF_ID] = expenseId
            }
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[KEY_ONBOARDING_DONE] = completed }
    }

    suspend fun setDefaultUpiPackage(pkg: String?) {
        dataStore.edit { prefs ->
            if (pkg == null) prefs.remove(KEY_DEFAULT_UPI_PKG) else prefs[KEY_DEFAULT_UPI_PKG] = pkg
        }
    }

    suspend fun setPreferredHandoffMode(mode: HandoffMode) {
        dataStore.edit { it[KEY_PREFERRED_HANDOFF_MODE] = mode.name }
    }

    suspend fun setDefaultReflectionDays(days: Int) {
        require(days == 7 || days == 30)
        dataStore.edit { it[KEY_DEFAULT_REFLECTION_DAYS] = days }
    }

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_BIOMETRIC_LOCK] = enabled }
    }

    suspend fun setNotificationAutoCaptureEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_NOTIFICATION_AUTO_CAPTURE] = enabled }
    }

    suspend fun setNotificationPromptDismissed(dismissed: Boolean) {
        dataStore.edit { it[KEY_NOTIFICATION_PROMPT_DISMISSED] = dismissed }
    }

    suspend fun addSpentOnPreset(name: String) {
        val clean = name.trim().replace(PRESET_DELIMITER, "")
        if (clean.isEmpty()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_SPENT_ON_PRESETS]
                ?.split(PRESET_DELIMITER)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: DEFAULT_SPENT_ON_PRESETS
            if (current.none { it.equals(clean, ignoreCase = true) }) {
                prefs[KEY_SPENT_ON_PRESETS] = (current + clean).joinToString(PRESET_DELIMITER)
            }
        }
    }

    suspend fun removeSpentOnPreset(name: String) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_SPENT_ON_PRESETS]
                ?.split(PRESET_DELIMITER)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: DEFAULT_SPENT_ON_PRESETS
            val updated = current.filterNot { it.equals(name.trim(), ignoreCase = true) }
            if (updated.isNotEmpty()) {
                prefs[KEY_SPENT_ON_PRESETS] = updated.joinToString(PRESET_DELIMITER)
            }
        }
    }

    suspend fun setAiModelPath(path: String?) {
        dataStore.edit { prefs ->
            if (path.isNullOrBlank()) prefs.remove(KEY_AI_MODEL_PATH) else prefs[KEY_AI_MODEL_PATH] = path
        }
    }

    suspend fun setActiveAiSessionId(sessionId: String?) {
        dataStore.edit { prefs ->
            if (sessionId.isNullOrBlank()) prefs.remove(KEY_ACTIVE_AI_SESSION_ID)
            else prefs[KEY_ACTIVE_AI_SESSION_ID] = sessionId
        }
    }

    private companion object {
        const val PRESET_DELIMITER = "\u001F"
        val KEY_ONBOARDING_DONE = booleanPreferencesKey("has_completed_onboarding")
        val KEY_ACTIVE_HANDOFF_ID = stringPreferencesKey("active_handoff_id")
        val KEY_DEFAULT_UPI_PKG = stringPreferencesKey("default_upi_pkg")
        val KEY_PREFERRED_HANDOFF_MODE = stringPreferencesKey("preferred_handoff_mode")
        val KEY_DEFAULT_REFLECTION_DAYS = intPreferencesKey("default_reflection_days")
        val KEY_BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_enabled")
        val KEY_NOTIFICATION_AUTO_CAPTURE = booleanPreferencesKey("notification_auto_capture_enabled")
        val KEY_NOTIFICATION_PROMPT_DISMISSED = booleanPreferencesKey("notification_prompt_dismissed")
        val KEY_SPENT_ON_PRESETS = stringPreferencesKey("spent_on_presets")
        val KEY_AI_MODEL_PATH = stringPreferencesKey("ai_model_path")
        val KEY_ACTIVE_AI_SESSION_ID = stringPreferencesKey("active_ai_session_id")
    }
}

