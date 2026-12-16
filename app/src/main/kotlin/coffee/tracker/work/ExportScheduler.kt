package coffee.tracker.work

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Delay from [now] until the next wall-clock occurrence of [time] (strictly in the future;
 * if [now] is exactly [time], the next day's). DST-safe: computed on local date/time, then resolved to an instant.
 */
fun delayUntilNext(now: ZonedDateTime, time: LocalTime): Duration = Duration.between(now, nextRun(now, time))

/** The next wall-clock occurrence of [time] after [now] (see [delayUntilNext]). */
fun nextRun(now: ZonedDateTime, time: LocalTime): ZonedDateTime {
    val target = now.with(time) // resolves gaps/overlaps via the zone rules
    return if (target.isAfter(now)) target else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
}

/** Why the schedule is being (re)computed. */
enum class ScheduleReason {
    /** App start: keep a pending run for the same moment (the process may have been started to run it). */
    APP_START,

    /** The export time was changed, or the tablet's clock or time zone changed, or it rebooted. */
    CHANGED,
}

/**
 * Plans the daily export by the tablet's clock: one one-time work per day, started at the next
 * occurrence of the export time. WorkManager waits by elapsed time, so the plan is recomputed
 * whenever the clock may have moved: on app start, after every scheduled export, after a change
 * of the export time and on clock, time zone and boot broadcasts ([ClockChangeReceiver]). A clock
 * that jumps over the export time therefore triggers no export at once; the next regular one
 * catches the day up.
 */
object ExportScheduler {
    /** Unique name of the planned daily run. */
    const val SCHEDULED_NAME = "daily-export-at-time"

    /** Periodic work of versions up to 1.0.6, replaced by [SCHEDULED_NAME]. */
    private const val LEGACY_PERIODIC_NAME = "daily-export"
    const val ONE_TIME_NAME = "export-now"

    /** Input flag of the planned run: it plans the next one when it is done. */
    const val KEY_SCHEDULED = "scheduled"
    private const val TAG_PREFIX = "export-at:"

    /**
     * (Re)plans the next export for [exportTime]. A run that is executing or waiting to retry is
     * never cancelled (it plans the next one itself when done); on [ScheduleReason.APP_START] a run
     * already planned for the same moment is kept as well.
     */
    suspend fun schedule(context: Context, exportTime: LocalTime, reason: ScheduleReason) = withContext(Dispatchers.IO) {
        val wm = WorkManager.getInstance(context)
        wm.cancelUniqueWork(LEGACY_PERIODIC_NAME)
        val next = nextRun(ZonedDateTime.now(ZoneId.systemDefault()), exportTime)
        val tag = tagFor(next)
        val pending = wm.getWorkInfosForUniqueWork(SCHEDULED_NAME).get().filterNot { it.state.isFinished }
        val busy = pending.any { it.state == WorkInfo.State.RUNNING || it.runAttemptCount > 0 }
        val samePlan = pending.any { tag in it.tags }
        if (busy || (reason == ScheduleReason.APP_START && samePlan)) return@withContext
        wm.enqueueUniqueWork(SCHEDULED_NAME, ExistingWorkPolicy.REPLACE, request(next))
    }

    /**
     * Called by the planned run when it is done: queues the next day's run behind it. (REPLACE
     * from inside the running work would cancel that very work.)
     */
    fun scheduleNextFromWorker(context: Context, exportTime: LocalTime) {
        // A minute ahead, so a run started a moment early is not planned a second time today.
        val next = nextRun(ZonedDateTime.now(ZoneId.systemDefault()).plusMinutes(1), exportTime)
        WorkManager.getInstance(context)
            .enqueueUniqueWork(SCHEDULED_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request(next))
    }

    private fun request(next: ZonedDateTime) = OneTimeWorkRequestBuilder<DailyExportWorker>()
        .setInitialDelay(Duration.between(ZonedDateTime.now(next.zone), next).toMillis().coerceAtLeast(0), TimeUnit.MILLISECONDS)
        .setInputData(workDataOf(KEY_SCHEDULED to true))
        .addTag(tagFor(next))
        .build()

    private fun tagFor(next: ZonedDateTime) = TAG_PREFIX + next.toInstant().toEpochMilli()

    fun exportNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<DailyExportWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            ONE_TIME_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}
