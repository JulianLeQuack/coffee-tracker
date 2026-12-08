package coffee.tracker.work

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Delay from [now] until the next wall-clock occurrence of [time] (strictly in the future;
 * if [now] is exactly [time], the next day's). DST-safe: computed on local date/time, then resolved to an instant.
 */
fun delayUntilNext(now: ZonedDateTime, time: LocalTime): Duration {
    var target = now.with(time) // resolves gaps/overlaps via the zone rules
    if (!target.isAfter(now)) {
        target = now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
    }
    return Duration.between(now, target)
}

object ExportScheduler {
    const val PERIODIC_NAME = "daily-export"
    const val ONE_TIME_NAME = "export-now"

    fun schedule(context: Context, exportTime: LocalTime) {
        val delay = delayUntilNext(ZonedDateTime.now(ZoneId.systemDefault()), exportTime)
        val request = PeriodicWorkRequestBuilder<DailyExportWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun exportNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<DailyExportWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            ONE_TIME_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}
