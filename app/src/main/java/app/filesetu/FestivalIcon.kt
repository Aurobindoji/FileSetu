package app.filesetu

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import app.filesetu.core.AppContainer
import java.time.LocalDate
import java.time.ZoneId

/**
 * Festival launcher icons, all inside the app: on the day before a festival and on the day itself
 * the matching launcher entry of the manifest is switched on. Can be turned off in the settings.
 */
object FestivalIcon {
    private const val NORMAL = "LauncherDefault"
    private val ALIASES = listOf(NORMAL, "LauncherHoli", "LauncherDiwali", "LauncherEid", "LauncherChristmas", "LauncherNewYear")

    /** Dates that follow the moon. Eid can differ by a day. After the last year these three stay normal. */
    private val MOON = mapOf(
        "LauncherHoli" to listOf("2027-03-22", "2028-03-11", "2029-03-01", "2030-03-20", "2031-03-09"),
        "LauncherDiwali" to listOf("2027-10-29", "2028-10-17", "2029-11-05", "2030-10-26", "2031-11-14"),
        "LauncherEid" to listOf("2027-03-10", "2028-02-27", "2029-02-15", "2030-02-05", "2031-01-25"),
    )

    internal fun aliasFor(today: LocalDate): String {
        val days = listOf(today, today.plusDays(1))
        for (d in days) {
            if (d.monthValue == 12 && d.dayOfMonth == 25) return "LauncherChristmas"
            if (d.monthValue == 1 && d.dayOfMonth == 1) return "LauncherNewYear"
            MOON.entries.firstOrNull { d.toString() in it.value }?.let { return it.key }
        }
        return NORMAL
    }

    private fun component(ctx: Context, alias: String) = ComponentName(ctx.packageName, "app.filesetu.$alias")

    private fun isOn(pm: PackageManager, ctx: Context, alias: String): Boolean =
        when (pm.getComponentEnabledSetting(component(ctx, alias))) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> alias == NORMAL // as in the manifest
            else -> false
        }

    fun currentLauncher(ctx: Context): ComponentName =
        component(ctx, ALIASES.firstOrNull { isOn(ctx.packageManager, ctx, it) } ?: NORMAL)

    fun apply(ctx: Context) {
        val want = if (AppContainer.settings.current.festivalIcons) aliasFor(LocalDate.now()) else NORMAL
        val pm = ctx.packageManager
        // The wanted entry first, so that the app always has one.
        val changes = (listOf(want) + (ALIASES - want)).filter { isOn(pm, ctx, it) != (it == want) }
        for (alias in changes) {
            val state = if (alias == want) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            runCatching { pm.setComponentEnabledSetting(component(ctx, alias), state, PackageManager.DONT_KILL_APP) }
        }
        if (changes.isNotEmpty()) ShareShortcut.publish(ctx)
    }

    /** Looks again shortly after midnight. */
    fun scheduleNext(ctx: Context) {
        val at = LocalDate.now().plusDays(1).atTime(0, 1).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(ctx, 7301, Intent(ctx, FestivalReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching { ctx.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, at, pi) }
    }
}

/** After a restart of the phone, an update of the app, a change of the clock, and once a day. */
class FestivalReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent?) {
        FestivalIcon.apply(ctx)
        FestivalIcon.scheduleNext(ctx)
    }
}
