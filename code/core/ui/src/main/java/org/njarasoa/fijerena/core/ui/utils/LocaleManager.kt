package org.njarasoa.fijerena.core.ui.utils

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.njarasoa.fijerena.core.network.AppSettings
import java.util.Locale

object LocaleManager {
    /**
     * Wrap an activity's base context with the app language in use: the active profile's own, else
     * this device's.
     * Must be called from Activity.attachBaseContext so the activity's Resources
     * are created with the locale already applied. Patching Resources after
     * super.onCreate() does not survive: the framework re-applies the system
     * configuration and the UI falls back to the phone language.
     */
    fun wrap(base: Context): Context {
        val language = AppSettings(base).effectiveLanguage
        currentLanguage = language
        return localized(base, language)
    }

    /**
     * The app language in use: set at launch ([wrap]) and on every change ([updateLocale]). The
     * application's Resources follow it (`FijerenaApplication.getResources`), so text, dates and
     * numbers built from the application context (ViewModels) change with the app language at once.
     */
    @Volatile
    var currentLanguage: String? = null
        private set

    /** [base] with the locale of [language] applied, see [wrap]. */
    fun localized(
        base: Context,
        language: String,
    ): Context {
        val locale = localeFor(language)
        Locale.setDefault(locale)

        // A locale-only delta, not a copy of the current configuration: createConfigurationContext
        // treats every non-default field as a permanent override, so a copy freezes orientation,
        // screenWidthDp, uiMode and density at launch values. MainActivity handles orientation|screenSize
        // itself, so attachBaseContext never runs again and the frozen values stay wrong (LocalConfiguration
        // reported portrait in landscape). updateFrom() ignores unset fields, so only the locale changes.
        val config = Configuration()
        // setToDefaults() (run by the constructor) sets fontScale = 1, which would override the
        // user's system font scale; 0 means "not set".
        config.fontScale = 0f
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    /**
     * The app's locale for [language]: English is UK English (en-GB), so dates, numbers and the
     * region used for release dates are British whatever the device's region.
     */
    fun localeFor(language: String): Locale = if (language == ENGLISH) Locale.UK else Locale.forLanguageTag(language)

    private const val ENGLISH = "en"

    private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Emits when the app language in use changed under the screens ([refresh]: a profile switch, or
     * a profile's own language): the activity recreates to apply it.
     */
    val changes: SharedFlow<Unit> = _changes.asSharedFlow()

    /**
     * True when [screen] (an activity's Resources locale) is not in the app language in use. [changes]
     * reaches only a started activity: a switch while the screen was stopped (a synced profile switch,
     * the app in the background) left it in the old language while the application's text changed,
     * so one screen showed two languages. The activity checks this each time it starts.
     */
    fun isStale(
        screen: Locale,
        inUse: String? = currentLanguage,
    ): Boolean = inUse != null && localeFor(inUse).language != screen.language

    /**
     * Reads the app language in use again, after the active profile or its language changed. When it
     * is another language, the application's Resources follow at once and [changes] emits.
     */
    fun refresh(context: Context) {
        val language = AppSettings(context).effectiveLanguage
        if (language == currentLanguage) return
        currentLanguage = language
        Locale.setDefault(localeFor(language))
        _changes.tryEmit(Unit)
    }

    /**
     * Persist this device's language, the one a profile with no language of its own uses. Caller
     * recreates the activity to apply it.
     */
    fun updateLocale(
        context: Context,
        language: String,
    ) {
        AppSettings(context).language = language
        // The device's choice shows only for a profile with no language of its own.
        val inUse = AppSettings(context).effectiveLanguage
        // The application's Resources follow [currentLanguage] at once, so text looked up through the
        // application context (ViewModels) switches with the recreated activity. Patching the
        // application's Resources in place does not hold: the next configuration change puts the launch
        // language back.
        currentLanguage = inUse
        Locale.setDefault(localeFor(inUse))
    }
}

/**
 * The app language of these Resources. Use it for every date, time and number on screen, never
 * `Locale.getDefault()`: the system sets the default back to the phone language on a configuration
 * change, while the Resources keep the app language ([LocaleManager.wrap]).
 */
fun Resources.appLocale(): Locale = configuration.locales[0]
