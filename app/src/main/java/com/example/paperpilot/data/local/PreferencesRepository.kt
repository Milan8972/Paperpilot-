package com.example.paperpilot.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.paperpilot.domain.model.ReaderViewMode
import com.example.paperpilot.domain.model.SubscriptionTier
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.paperPilotDataStore: DataStore<Preferences> by preferencesDataStore(name = "paperpilot_prefs")

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val defaultReaderMode: ReaderViewMode = ReaderViewMode.CONTINUOUS,
    val darkReadingMode: Boolean = false,
    val activePlanTier: SubscriptionTier = SubscriptionTier.FREE,
    val hasCompletedOnboarding: Boolean = false,
    val rewardTemplatesUnlocked: Boolean = false
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val READER_MODE = stringPreferencesKey("reader_mode")
        val DARK_READING = booleanPreferencesKey("dark_reading")
        val PLAN_TIER = stringPreferencesKey("plan_tier")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val REWARD_TEMPLATES = booleanPreferencesKey("reward_templates_unlocked")
    }

    val preferencesFlow: Flow<UserPreferences> = context.paperPilotDataStore.data.map { prefs ->
        val theme = ThemeMode.entries.firstOrNull { it.name == prefs[Keys.THEME_MODE] } ?: ThemeMode.SYSTEM
        val reader = ReaderViewMode.entries.firstOrNull { it.name == prefs[Keys.READER_MODE] } ?: ReaderViewMode.CONTINUOUS
        val plan = SubscriptionTier.entries.firstOrNull { it.name == prefs[Keys.PLAN_TIER] } ?: SubscriptionTier.FREE
        UserPreferences(
            themeMode = theme,
            defaultReaderMode = reader,
            darkReadingMode = prefs[Keys.DARK_READING] ?: false,
            activePlanTier = plan,
            hasCompletedOnboarding = prefs[Keys.ONBOARDING_DONE] ?: false,
            rewardTemplatesUnlocked = prefs[Keys.REWARD_TEMPLATES] ?: false
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.paperPilotDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultReaderMode(mode: ReaderViewMode) {
        context.paperPilotDataStore.edit { it[Keys.READER_MODE] = mode.name }
    }

    suspend fun setDarkReadingMode(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.DARK_READING] = enabled }
    }

    suspend fun setPlanTier(tier: SubscriptionTier) {
        context.paperPilotDataStore.edit { it[Keys.PLAN_TIER] = tier.name }
    }

    suspend fun setOnboardingCompleted() {
        context.paperPilotDataStore.edit { it[Keys.ONBOARDING_DONE] = true }
    }

    suspend fun setRewardTemplatesUnlocked(unlocked: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.REWARD_TEMPLATES] = unlocked }
    }
}
