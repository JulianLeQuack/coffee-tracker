package coffee.tracker.export

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import coffee.tracker.core.export.ExportTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class ExportFolderUnavailableException(message: String) : IOException(message)

/** [ExportTarget] backed by a Storage Access Framework tree (the USB stick folder). */
class SafExportTarget(context: Context, private val treeUri: Uri) : ExportTarget {
    private val appContext = context.applicationContext

    private fun root(): DocumentFile {
        val dir = DocumentFile.fromTreeUri(appContext, treeUri)
        if (dir == null || !dir.exists() || !dir.isDirectory || !dir.canWrite()) {
            throw ExportFolderUnavailableException("Export folder not accessible (USB stick removed?): $treeUri")
        }
        return dir
    }

    private fun mimeFor(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
        "csv" -> "text/csv"
        "json" -> "application/json"
        else -> "application/octet-stream" // .jsonl and others
    }

    override suspend fun exists(fileName: String): Boolean = withContext(Dispatchers.IO) {
        root().findFile(fileName) != null
    }

    override suspend fun write(fileName: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val dir = root()
        val file = dir.findFile(fileName)
            ?: dir.createFile(mimeFor(fileName), fileName)
            ?: throw IOException("Cannot create $fileName in $treeUri")
        // "wt" = write + truncate
        val out = appContext.contentResolver.openOutputStream(file.uri, "wt")
            ?: throw IOException("Cannot open $fileName for writing")
        out.use { it.write(bytes) }
    }

    override suspend fun read(fileName: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = root().findFile(fileName) ?: return@withContext null
        appContext.contentResolver.openInputStream(file.uri)?.use { it.readBytes() }
            ?: throw IOException("Cannot open $fileName for reading")
    }

    override suspend fun list(): List<String> = withContext(Dispatchers.IO) {
        root().listFiles().mapNotNull { it.name }
    }
}
