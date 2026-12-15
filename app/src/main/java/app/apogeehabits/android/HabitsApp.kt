package app.apogeehabits.android

import android.app.Application
import app.apogeehabits.android.data.Auth
import app.apogeehabits.android.data.DriveBackup
import app.apogeehabits.android.data.Prefs
import app.apogeehabits.android.data.Reminders
import app.apogeehabits.android.data.Store
import app.apogeehabits.android.health.Health
import app.apogeehabits.android.ui.Appearance

class HabitsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.load(this)
        Appearance.load(this)
        Store.init(this)
        Auth.load(this)
        Reminders.createChannels(this)
        runCatching { DriveBackup.scheduleDaily(this) }
        if (Prefs.healthOn) runCatching { Health.schedule(this) }
    }
}
