package app.wanki

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import app.wanki.data.Settings

/** The tests write on pages with a finger: the setting is on before the app reads it. */
class WankiTestRunner : AndroidJUnitRunner() {
    override fun callApplicationOnCreate(app: Application) {
        app.getSharedPreferences(Settings.NAME, Context.MODE_PRIVATE).edit().putBoolean("fingerWrites", true).commit()
        super.callApplicationOnCreate(app)
    }
}
