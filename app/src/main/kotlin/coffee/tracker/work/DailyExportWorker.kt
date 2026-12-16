package coffee.tracker.work

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import coffee.tracker.CoffeeApp
import coffee.tracker.core.export.ExportReport
import coffee.tracker.core.export.ExportService
import coffee.tracker.export.SafExportTarget
import kotlin.coroutines.cancellation.CancellationException

/**
 * Runs one export. The planned daily run ([ExportScheduler.KEY_SCHEDULED]) tries up to
 * [MAX_ATTEMPTS] times and then plans the next day's run by the tablet's clock.
 */
class DailyExportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val scheduled get() = inputData.getBoolean(ExportScheduler.KEY_SCHEDULED, false)

    override suspend fun doWork(): Result {
        val outcome = try {
            val container = (applicationContext as CoffeeApp).container
            val settings = container.repository.settings()
            // No folder chosen yet: retrying cannot help, the admin has to pick one first.
            val uri = settings.exportFolderUri
            if (uri == null) {
                Outcome.GIVE_UP
            } else {
                val target = SafExportTarget(applicationContext, Uri.parse(uri))
                when (ExportService(container.repository, target, container.clock, container.zone).export()) {
                    is ExportReport.Success -> Outcome.DONE
                    is ExportReport.Failure -> Outcome.FAILED
                }
            }
        } catch (e: CancellationException) {
            throw e // WorkManager stopped the work; do not turn that into a retry
        } catch (e: Exception) {
            Log.w(TAG, "Daily export failed", e)
            Outcome.FAILED
        }
        if (outcome == Outcome.FAILED && runAttemptCount < MAX_ATTEMPTS - 1) return Result.retry()
        if (scheduled) {
            planNext()
            // The next run is queued behind this one; a failed result would cancel it too.
            return Result.success()
        }
        return if (outcome == Outcome.DONE) Result.success() else Result.failure()
    }

    private suspend fun planNext() {
        try {
            val time = (applicationContext as CoffeeApp).container.repository.settings().exportTime
            ExportScheduler.scheduleNextFromWorker(applicationContext, time)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Planning the next export failed", e) // the next app start plans it again
        }
    }

    private enum class Outcome { DONE, FAILED, GIVE_UP }

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val TAG = "DailyExportWorker"
    }
}
