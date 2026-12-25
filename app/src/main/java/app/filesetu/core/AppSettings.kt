package app.filesetu.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val key: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark")
}

enum class BgStyle(val key: String, val hi: String, val en: String) {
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
        val animated: List<BgStyle> = entries - NONE - RANDOM
    }
}

data class AppSettings(
    val lang: AppLang = AppLang.HI,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val pureBlack: Boolean = true,
    val bgStyle: BgStyle = BgStyle.CIRCLES,
    val bgParallax: Boolean = true,
    val batteryHiddenForever: Boolean = false,
    val batteryHiddenDay: String = "",
    val showMbOnPc: Boolean = true,
    val askBeforeReceiving: Boolean = true,
    val useHttps: Boolean = false,
    /** Look for a new version on GitHub once a day: the app's only use of the internet. */
    val autoUpdateCheck: Boolean = true,
    /** Holi, Diwali ... launcher icons. Some home screens drop the app's icon when it changes. */
    val festivalIcons: Boolean = true,
) {
    val batteryHintHidden: Boolean get() = batteryHiddenForever || batteryHiddenDay == Formatters.todayKey()
}

/** The settings, in the preferences file and with the keys of every earlier version. */
class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()
    val current: AppSettings get() = _settings.value

    private fun load(): AppSettings {
        val d = AppSettings()
        fun text(k: String) = prefs.getString(k, null)
        return AppSettings(
            lang = AppLang.fromKey(text("lang")),
            themeMode = ThemeMode.entries.firstOrNull { it.key == text("theme_mode") } ?: d.themeMode,
            dynamicColor = prefs.getBoolean("dynamic_color", d.dynamicColor),
            pureBlack = prefs.getBoolean("pure_black", d.pureBlack),
            bgStyle = BgStyle.entries.firstOrNull { it.key == text("bg_style") } ?: d.bgStyle,
            bgParallax = prefs.getBoolean("bg_parallax", d.bgParallax),
            batteryHiddenForever = prefs.getBoolean("battery_alert_forever", false),
            batteryHiddenDay = text("battery_alert_day").orEmpty(),
            showMbOnPc = prefs.getBoolean("show_mb_on_pc", d.showMbOnPc),
            askBeforeReceiving = prefs.getBoolean("ask_before_receiving", d.askBeforeReceiving),
            useHttps = prefs.getBoolean("use_https", d.useHttps),
            autoUpdateCheck = prefs.getBoolean("auto_update_check", d.autoUpdateCheck),
            festivalIcons = prefs.getBoolean("festival_icons", d.festivalIcons),
        )
    }

    @Synchronized
    fun update(change: AppSettings.() -> AppSettings) {
        val s = current.change()
        prefs.edit()
            .putString("lang", s.lang.key)
            .putString("theme_mode", s.themeMode.key)
            .putBoolean("dynamic_color", s.dynamicColor)
            .putBoolean("pure_black", s.pureBlack)
            .putString("bg_style", s.bgStyle.key)
            .putBoolean("bg_parallax", s.bgParallax)
            .putBoolean("battery_alert_forever", s.batteryHiddenForever)
            .putString("battery_alert_day", s.batteryHiddenDay)
            .putBoolean("show_mb_on_pc", s.showMbOnPc)
            .putBoolean("ask_before_receiving", s.askBeforeReceiving)
            .putBoolean("use_https", s.useHttps)
            .putBoolean("auto_update_check", s.autoUpdateCheck)
            .putBoolean("festival_icons", s.festivalIcons)
            .apply()
        _settings.value = s
    }

    companion object {
        const val PREFS = "filesetu"
    }
}
