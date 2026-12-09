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

class DailyExportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            val container = (applicationContext as CoffeeApp).container
            val settings = container.repository.settings()
            // No folder chosen yet: retrying cannot help, the admin has to pick one first.
            val uri = settings.exportFolderUri ?: return Result.failure()
            val target = SafExportTarget(applicationContext, Uri.parse(uri))
            when (ExportService(container.repository, target, container.clock, container.zone).export()) {
                is ExportReport.Success -> Result.success()
                is ExportReport.Failure -> retryOrFail()
            }
        } catch (e: CancellationException) {
            throw e // WorkManager stopped the work; do not turn that into a retry
        } catch (e: Exception) {
            Log.w(TAG, "Daily export failed", e)
            retryOrFail()
        }
    }

    private fun retryOrFail(): Result =
        if (runAttemptCount < MAX_ATTEMPTS - 1) Result.retry() else Result.failure()

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val TAG = "DailyExportWorker"
    }
}
