package coffee.tracker

import android.app.Application
import coffee.tracker.work.ExportScheduler
import coffee.tracker.work.ScheduleReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CoffeeApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            val settings = container.repository.settings()
            ExportScheduler.schedule(this@CoffeeApp, settings.exportTime, ScheduleReason.APP_START)
        }
    }
}
