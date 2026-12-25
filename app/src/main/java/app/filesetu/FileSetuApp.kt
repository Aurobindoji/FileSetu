package app.filesetu

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.filesetu.core.AppContainer

class FileSetuApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContainer.init(this)
    }
}

/** "FileSetu — PC को भेजें" in the first row of Android's share sheet. */
object ShareShortcut {
    fun publish(ctx: Context) {
        runCatching {
            ShortcutManagerCompat.pushDynamicShortcut(
                ctx,
                ShortcutInfoCompat.Builder(ctx, "share_to_pc")
                    .setShortLabel("FileSetu")
                    .setLongLabel("FileSetu — PC को भेजें")
                    .setIcon(IconCompat.createWithResource(ctx, R.mipmap.ic_launcher))
                    .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
                    .setActivity(FestivalIcon.currentLauncher(ctx))
                    .setCategories(setOf("app.filesetu.category.SHARE_TARGET"))
                    .setLongLived(true)
                    .build(),
            )
        }
    }
}
