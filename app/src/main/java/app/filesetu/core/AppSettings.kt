package app.filesetu.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AppLang(val key: String) {
    HI("hi"),
    EN("en");

    companion object {
        fun fromKey(v: String?): AppLang = if (v == "en") EN else HI
    }
}

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(v: String?): ThemeMode = entries.firstOrNull { it.key == v } ?: SYSTEM
    }
}

enum class BgStyle(val key: String, val labelHi: String, val labelEn: String) {
    CIRCLES("circles", "गोले", "Circles"),
    RINGS("rings", "रिंग्स", "Rings"),
    MESH("mesh", "मेश", "Mesh"),
    SPACE("space", "अंतरिक्ष", "Space"),
    SHAPES("shapes", "आकार", "Shapes"),
    SNOW("snow", "बर्फ़", "Snow"),
    GRID("grid", "ग्रिड", "Grid"),
    PARTICLES("particles", "कण", "Particles"),
    LAVA("lava", "लावा लैंप", "Lava lamp"),
    MATRIX("matrix", "मैट्रिक्स", "Matrix"),
    NONE("none", "कोई नहीं", "None"),
    RANDOM("random", "रैंडम", "Random");

    companion object {
        val animatedStyles: List<BgStyle> = entries.filter { it != NONE && it != RANDOM }
        fun fromKey(v: String?): BgStyle = entries.firstOrNull { it.key == v } ?: CIRCLES
    }
}

data class AppSettings(
    val lang: AppLang = AppLang.HI,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val pureBlack: Boolean = true,
    val bgStyle: BgStyle = BgStyle.CIRCLES,
    val bgParallax: Boolean = true,
    val batteryAlertHiddenForever: Boolean = false,
    val batteryAlertHiddenDay: String = "",
    val showMbOnPc: Boolean = true,
    val askBeforeReceiving: Boolean = true,
    val useHttps: Boolean = false,
) {
    fun shouldShowBatteryAlert(isBatteryOptimized: Boolean): Boolean {
        if (!isBatteryOptimized) return false
        if (batteryAlertHiddenForever) return false
        if (batteryAlertHiddenDay == Formatters.todayKey()) return false
        return true
    }

    fun isBatteryAlertDismissed(): Boolean =
        batteryAlertHiddenForever || batteryAlertHiddenDay == Formatters.todayKey()
}

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    val current: AppSettings get() = _settings.value

    private fun load(): AppSettings = AppSettings(
        lang = AppLang.fromKey(prefs.getString(KEY_LANG, "hi")),
        themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, "system")),
        dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, true),
        pureBlack = prefs.getBoolean(KEY_PURE_BLACK, true),
        bgStyle = BgStyle.fromKey(prefs.getString(KEY_BG_STYLE, "circles")),
        bgParallax = prefs.getBoolean(KEY_BG_PARALLAX, true),
        batteryAlertHiddenForever = prefs.getBoolean(KEY_BATTERY_FOREVER, false),
        batteryAlertHiddenDay = prefs.getString(KEY_BATTERY_DAY, "") ?: "",
        showMbOnPc = prefs.getBoolean(KEY_SHOW_MB_ON_PC, true),
        askBeforeReceiving = prefs.getBoolean(KEY_ASK_BEFORE_RECEIVING, true),
        useHttps = prefs.getBoolean(KEY_USE_HTTPS, false),
    )

    fun setLang(lang: AppLang) {
        prefs.edit().putString(KEY_LANG, lang.key).apply()
        _settings.update { it.copy(lang = lang) }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.key).apply()
        _settings.update { it.copy(themeMode = mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
        _settings.update { it.copy(dynamicColor = enabled) }
    }

    fun setPureBlack(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PURE_BLACK, enabled).apply()
        _settings.update { it.copy(pureBlack = enabled) }
    }

    fun setBgStyle(style: BgStyle) {
        prefs.edit().putString(KEY_BG_STYLE, style.key).apply()
        _settings.update { it.copy(bgStyle = style) }
    }

    fun setBgParallax(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BG_PARALLAX, enabled).apply()
        _settings.update { it.copy(bgParallax = enabled) }
    }

    fun hideBatteryAlertToday() {
        val today = Formatters.todayKey()
        prefs.edit().putString(KEY_BATTERY_DAY, today).apply()
        _settings.update { it.copy(batteryAlertHiddenDay = today) }
    }

    fun hideBatteryAlertForever() {
        prefs.edit().putBoolean(KEY_BATTERY_FOREVER, true).apply()
        _settings.update { it.copy(batteryAlertHiddenForever = true) }
    }

    fun resetBatteryAlert() {
        prefs.edit()
            .putBoolean(KEY_BATTERY_FOREVER, false)
            .putString(KEY_BATTERY_DAY, "")
            .apply()
        _settings.update { it.copy(batteryAlertHiddenForever = false, batteryAlertHiddenDay = "") }
    }

    fun setShowMbOnPc(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_MB_ON_PC, enabled).apply()
        _settings.update { it.copy(showMbOnPc = enabled) }
    }

    fun setAskBeforeReceiving(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ASK_BEFORE_RECEIVING, enabled).apply()
        _settings.update { it.copy(askBeforeReceiving = enabled) }
    }

    fun setUseHttps(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_USE_HTTPS, enabled).apply()
        _settings.update { it.copy(useHttps = enabled) }
    }

    companion object {
        const val PREFS_NAME = "filesetu"
        private const val KEY_LANG = "lang"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_PURE_BLACK = "pure_black"
        private const val KEY_BG_STYLE = "bg_style"
        private const val KEY_BG_PARALLAX = "bg_parallax"
        private const val KEY_BATTERY_FOREVER = "battery_alert_forever"
        private const val KEY_BATTERY_DAY = "battery_alert_day"
        private const val KEY_SHOW_MB_ON_PC = "show_mb_on_pc"
        private const val KEY_ASK_BEFORE_RECEIVING = "ask_before_receiving"
        private const val KEY_USE_HTTPS = "use_https"
    }
}
