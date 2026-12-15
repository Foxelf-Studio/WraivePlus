package moye.wear.wraive.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.gson.Gson
import moye.wear.wraive.model.AppPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class TranslationLanguagePreferencesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val gson = Gson()
    private val builtIns = listOf("中文", "English", "日语", "俄语", "韩语", "法语")

    @Test
    fun missingNullOrMalformedPresetsAddDefaultsWithoutChangingExistingPreferences() {
        listOf(
            """{"dynamicColor":false,"localeTag":"en"}""",
            """{"dynamicColor":false,"localeTag":"en","translationTargetLanguages":null}""",
            """{"dynamicColor":false,"localeTag":"en","translationTargetLanguages":{}}"""
        )
            .forEach { json ->
                seedPreferences(json)
                val stored = PreferencesStore(context, gson).preferences.value
                assertEquals(builtIns, stored.translationTargetLanguages)
                assertEquals("en", stored.localeTag)
                assertFalse(stored.dynamicColor)
            }
    }

    @Test
    fun trimsAndDeduplicatesLegacyEntriesAndKeepsCustomPresetsAcrossReopen() {
        seedPreferences("""{"themeMode":"light","translationTargetLanguages":[" Español ",null,""," English ","Español"]}""")
        val store = PreferencesStore(context, gson)
        assertEquals(builtIns + "Español", store.preferences.value.translationTargetLanguages)
        store.update { it.copy(translationTargetLanguages = it.translationTargetLanguages + " Italiano ") }

        val reopened = PreferencesStore(context, gson).preferences.value
        assertEquals(builtIns + listOf("Español", "Italiano"), reopened.translationTargetLanguages)
        assertEquals("light", reopened.themeMode)
        assertEquals(builtIns, AppPreferences().translationTargetLanguages)
    }

    @Test
    fun deletingACustomPresetStaysDeletedWhenPreferencesAreReopened() {
        seedPreferences("""{"translationTargetLanguages":["Esperanto","Italiano"]}""")
        val store = PreferencesStore(context, gson)
        store.update { preferences ->
            preferences.copy(translationTargetLanguages = preferences.translationTargetLanguages - "Esperanto")
        }
        assertEquals(builtIns + "Italiano", PreferencesStore(context, gson).preferences.value.translationTargetLanguages)
    }

    private fun seedPreferences(json: String) {
        context.getSharedPreferences("wraive_preferences", Context.MODE_PRIVATE)
            .edit().putString("preferences", json).apply()
    }
}
