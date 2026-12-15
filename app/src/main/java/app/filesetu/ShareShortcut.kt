package app.filesetu

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/** The "FileSetu — PC को भेजें" direct-share shortcut, tied to the launcher entry that is on now (festival icons). */
object ShareShortcut {
    fun publish(ctx: Context) {
        runCatching {
            val shortcut = ShortcutInfoCompat.Builder(ctx, "share_to_pc")
                .setShortLabel("FileSetu")
                .setLongLabel("FileSetu — PC को भेजें")
                .setIcon(IconCompat.createWithResource(ctx, R.mipmap.ic_launcher))
                .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
                .setActivity(FestivalIcon.currentLauncher(ctx))
                .setCategories(setOf("app.filesetu.category.SHARE_TARGET"))
                .setLongLived(true)
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(ctx, shortcut)
        }
    }
}
