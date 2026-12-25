package app.filesetu.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

enum class AppLang(val key: String) {
    HI("hi"),
    EN("en");

    companion object {
        fun fromKey(v: String?): AppLang = if (v == "en") EN else HI
    }
}

val LocalLang = staticCompositionLocalOf { AppLang.HI }

/** Every text is written where it is used, in both languages. */
@Composable
fun tr(hi: String, en: String): String = trFor(LocalLang.current, hi, en)

fun trFor(lang: AppLang, hi: String, en: String): String = if (lang == AppLang.EN) en else hi
