package im.kaiye.vocalab.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val THEME_MODE_PREFS_NAME = "vocalab_theme_mode_prefs"
const val KEY_APP_THEME_MODE = "app_theme_mode"

enum class AppThemeMode(
    val code: String,
    val labelZh: String
) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色");

    fun resolveDarkTheme(systemInDarkTheme: Boolean): Boolean = when (this) {
        SYSTEM -> systemInDarkTheme
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromCode(code: String?): AppThemeMode =
            entries.firstOrNull { it.code == code } ?: SYSTEM
    }
}

/**
 * Local preference store for VocaLab appearance mode (System / Light / Dark).
 * Persisted locally in SharedPreferences so theme applies immediately on cold start,
 * including on the pre-login screen.
 */
class ThemeModeStore internal constructor(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(THEME_MODE_PREFS_NAME, Context.MODE_PRIVATE)
    )

    private val _themeMode = MutableStateFlow(readModeFromPrefs())
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    @Synchronized
    fun setThemeMode(mode: AppThemeMode): AppThemeMode {
        prefs.edit().putString(KEY_APP_THEME_MODE, mode.code).apply()
        _themeMode.value = mode
        return mode
    }

    @Synchronized
    fun toggleLightDark(currentlyDark: Boolean): AppThemeMode {
        val next = if (currentlyDark) AppThemeMode.LIGHT else AppThemeMode.DARK
        return setThemeMode(next)
    }

    private fun readModeFromPrefs(): AppThemeMode =
        AppThemeMode.fromCode(prefs.getString(KEY_APP_THEME_MODE, null))
}

object ThemeModeRuntime {
    @Volatile
    private var sharedStore: ThemeModeStore? = null

    fun store(context: Context): ThemeModeStore {
        return sharedStore ?: synchronized(this) {
            sharedStore ?: ThemeModeStore(context.applicationContext).also { sharedStore = it }
        }
    }
}
