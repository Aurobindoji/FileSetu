package app.filesetu

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import java.util.Calendar
import java.util.Locale

/**
 * Festival launcher icons. The icons are already inside the APK as activity-aliases; on the day
 * before a festival and on the festival day the matching alias is switched on (no download, works
 * offline). Holi, Diwali and Eid follow the table below; Christmas and New Year are fixed dates.
 */
object FestivalIcon {
    private val ALIASES = listOf("LauncherDefault", "LauncherHoli", "LauncherDiwali", "LauncherEid", "LauncherChristmas", "LauncherNewYear")
    private val FESTIVALS = listOf("", "holi", "diwali", "eid", "christmas", "newyear")

    // Festival day (yyyy-MM-dd); the icon also shows the day before. Eid can move by a day with the moon.
    private val HOLI = listOf("2027-03-22", "2028-03-11", "2029-03-01", "2030-03-20", "2031-03-09")
    private val DIWALI = listOf("2027-10-29", "2028-10-17", "2029-11-05", "2030-10-26", "2031-11-14")
    private val EID = listOf("2027-03-10", "2028-02-27", "2029-02-15", "2030-02-05", "2031-01-25")

    private const val PREFS = "festival_icon"
    private const val KEY_TEST = "test_festival" // debug builds only
    const val ACTION_TEST = "app.filesetu.FESTIVAL_TEST"

    private fun day(c: Calendar) = String.format(Locale.US, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))

    private fun inTable(table: List<String>, today: Calendar): Boolean {
        val tomorrow = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
        return day(today) in table || day(tomorrow) in table
    }

    /** "" for the normal icon. */
    fun festivalFor(today: Calendar): String {
        val m = today.get(Calendar.MONTH) + 1
        val d = today.get(Calendar.DAY_OF_MONTH)
        return when {
            m == 12 && (d == 24 || d == 25) -> "christmas"
            (m == 12 && d == 31) || (m == 1 && d == 1) -> "newyear"
            inTable(HOLI, today) -> "holi"
            inTable(DIWALI, today) -> "diwali"
            inTable(EID, today) -> "eid"
            else -> ""
        }
    }

    fun isDebug(ctx: Context) = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private fun component(ctx: Context, alias: String) = ComponentName(ctx.packageName, "app.filesetu.$alias")

    /** The launcher entry that is on now (the normal one if none is found). */
    fun currentLauncher(ctx: Context): ComponentName {
        val pm = ctx.packageManager
        for (i in 1 until ALIASES.size) {
            val cn = component(ctx, ALIASES[i])
            if (pm.getComponentEnabledSetting(cn) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return cn
        }
        return component(ctx, ALIASES[0])
    }

    /** Switches the launcher alias to today's festival (or the normal icon). Returns true if it changed. */
    fun apply(ctx: Context): Boolean {
        var want = festivalFor(Calendar.getInstance())
        if (isDebug(ctx)) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TEST, null)?.let { want = if (it == "none") "" else it }
        }
        val idx = FESTIVALS.indexOf(want).coerceAtLeast(0)
        val pm = ctx.packageManager
        var changed = false
        runCatching {
            // Turn the wanted icon on first, so the app is never without a launcher entry.
            changed = setState(pm, component(ctx, ALIASES[idx]), true) or changed
            ALIASES.forEachIndexed { i, a -> if (i != idx) changed = setState(pm, component(ctx, a), false) or changed }
        }
        if (changed) ShareShortcut.publish(ctx)
        return changed
    }

    private fun setState(pm: PackageManager, cn: ComponentName, on: Boolean): Boolean {
        val want = if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        if (pm.getComponentEnabledSetting(cn) == want) return false
        // Default alias is enabled in the manifest; "default state" counts as on for it, off for the others.
        pm.setComponentEnabledSetting(cn, want, PackageManager.DONT_KILL_APP)
        return true
    }

    /** Wakes the receiver shortly after the next local midnight, when the icon may need to change. */
    fun scheduleNext(ctx: Context) {
        runCatching {
            val next = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 1); set(Calendar.SECOND, 0)
            }
            val pi = PendingIntent.getBroadcast(ctx, 7301, Intent(ctx, FestivalReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            (ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager)?.set(AlarmManager.RTC, next.timeInMillis, pi)
        }
    }

    internal fun setTest(ctx: Context, festival: String?) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_TEST, if (festival == "auto") null else festival).apply()
    }
}

/** Re-checks the festival icon after boot, after an app update and once a day after midnight. */
class FestivalReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent?) {
        if (intent?.action == FestivalIcon.ACTION_TEST && FestivalIcon.isDebug(ctx)) {
            FestivalIcon.setTest(ctx, intent.getStringExtra("festival")) // holi / diwali / eid / christmas / newyear / none / auto
        }
        FestivalIcon.apply(ctx)
        FestivalIcon.scheduleNext(ctx)
    }
}
