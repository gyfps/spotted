package app.spotted

import android.app.Application
import app.spotted.data.MarketRepo
import app.spotted.data.Store
import app.spotted.work.WeeklyDigest

class SpottedApp : Application() {
    val repo by lazy { MarketRepo(this) }
    val store by lazy { Store(filesDir) }

    override fun onCreate() {
        super.onCreate()
        WeeklyDigest.schedule(this)
    }
}
