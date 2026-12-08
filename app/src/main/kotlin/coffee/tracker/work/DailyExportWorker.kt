package coffee.tracker.work

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import coffee.tracker.CoffeeApp
import coffee.tracker.core.export.ExportReport
import coffee.tracker.core.export.ExportService
import coffee.tracker.export.SafExportTarget

class DailyExportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            val container = (applicationContext as CoffeeApp).container
            val settings = container.repository.settings()
            val uri = settings.exportFolderUri
                ?: throw IllegalStateException("No export folder configured")
            val target = SafExportTarget(applicationContext, Uri.parse(uri))
            when (ExportService(container.repository, target, container.clock, container.zone).export()) {
                is ExportReport.Success -> Result.success()
                is ExportReport.Failure -> retryOrFail()
            }
        } catch (e: Exception) {
            retryOrFail()
        }
    }

    private fun retryOrFail(): Result =
        if (runAttemptCount < MAX_ATTEMPTS - 1) Result.retry() else Result.failure()

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}
