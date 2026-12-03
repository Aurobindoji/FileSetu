package app.filesetu

import android.app.Application
import app.filesetu.core.AppContainer

class FileSetuApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContainer.init(this)
    }
}
