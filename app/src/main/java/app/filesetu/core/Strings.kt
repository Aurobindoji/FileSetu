package app.filesetu.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

val LocalLang = staticCompositionLocalOf { AppLang.HI }

@Composable
fun tr(hi: String, en: String): String =
    if (LocalLang.current == AppLang.EN) en else hi

fun trFor(lang: AppLang, hi: String, en: String): String =
    if (lang == AppLang.EN) en else hi
