package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.i18n.AppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ankajDataStore by preferencesDataStore(name = "ankaj_prefs")

class LanguagePreferences(private val context: Context) {
    private val keyLang = stringPreferencesKey("app_language")

    val languageFlow: Flow<AppLanguage> = context.ankajDataStore.data.map { prefs ->
        AppLanguage.fromCode(prefs[keyLang])
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.ankajDataStore.edit { prefs ->
            prefs[keyLang] = language.code
        }
    }
}
