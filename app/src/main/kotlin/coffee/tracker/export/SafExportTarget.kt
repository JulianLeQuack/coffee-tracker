package coffee.tracker.export

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import coffee.tracker.core.export.ExportTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class ExportFolderUnavailableException(message: String) : IOException(message)

/**
 * [ExportTarget] backed by a Storage Access Framework tree (the USB stick folder), or by the
 * subfolder [subfolder] of it (an export folder), which is created on the first write.
 */
class SafExportTarget private constructor(
    context: Context,
    private val treeUri: Uri,
    private val subfolder: String?,
) : ExportTarget {
    constructor(context: Context, treeUri: Uri) : this(context, treeUri, null)

    private val appContext = context.applicationContext

    /** The chosen USB folder itself. */
    private fun treeRoot(): DocumentFile {
        val dir = DocumentFile.fromTreeUri(appContext, treeUri)
        if (dir == null || !dir.exists() || !dir.isDirectory || !dir.canWrite()) {
            throw ExportFolderUnavailableException("Export folder not accessible (USB stick removed?): $treeUri")
        }
        return dir
    }

    /** This target's folder, or null if it is a subfolder that does not exist yet. */
    private fun dirOrNull(): DocumentFile? {
        val tree = treeRoot()
        val name = subfolder ?: return tree
        return tree.findFile(name)?.takeIf { it.isDirectory }
    }

    /** This target's folder, created if needed. */
    private fun root(): DocumentFile {
        val tree = treeRoot()
        val name = subfolder ?: return tree
        tree.findFile(name)?.let { if (it.isDirectory) return it }
        return tree.createDirectory(name) ?: throw IOException("Cannot create folder $name in $treeUri")
    }

    private fun mimeFor(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
        "csv" -> "text/csv"
        "json" -> "application/json"
        else -> "application/octet-stream" // .jsonl and others
    }

    override suspend fun exists(fileName: String): Boolean = withContext(Dispatchers.IO) {
        dirOrNull()?.findFile(fileName) != null
    }

    /**
     * Writes [fileName] safely: first into `<fileName>.tmp`, then the old file is deleted and the
     * temporary one renamed. A failure while writing therefore never destroys the previous file.
     * If the provider cannot rename, the data is written directly into [fileName] instead.
     */
    override suspend fun write(fileName: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val dir = root()
        val tmpName = fileName + TMP_SUFFIX
        dir.findFile(tmpName)?.delete() // leftover of an interrupted write

        val tmp = dir.createFile(TMP_MIME, tmpName) ?: throw IOException("Cannot create $tmpName in $treeUri")
        try {
            writeBytes(tmp, bytes)
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }

        dir.findFile(fileName)?.delete()
        // tmp.name may differ from tmpName (providers can append " (1)"); we rename the document itself.
        val renamed = try {
            tmp.renameTo(fileName) && dir.findFile(fileName) != null
        } catch (e: Exception) {
            false
        }
        if (!renamed) {
            tmp.delete()
            writeDirect(dir, fileName, bytes)
        }
    }

    private fun writeDirect(dir: DocumentFile, fileName: String, bytes: ByteArray) {
        val file = dir.findFile(fileName)
            ?: dir.createFile(mimeFor(fileName), fileName)
            ?: throw IOException("Cannot create $fileName in $treeUri")
        writeBytes(file, bytes)
    }

    private fun writeBytes(file: DocumentFile, bytes: ByteArray) {
        // "wt" = write + truncate
        val out = appContext.contentResolver.openOutputStream(file.uri, "wt")
            ?: throw IOException("Cannot open ${file.name} for writing")
        out.use { it.write(bytes) }
    }

    override suspend fun read(fileName: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = dirOrNull()?.findFile(fileName) ?: return@withContext null
        appContext.contentResolver.openInputStream(file.uri)?.use { it.readBytes() }
            ?: throw IOException("Cannot open $fileName for reading")
    }

    override suspend fun list(): List<String> = withContext(Dispatchers.IO) {
        val dir = dirOrNull() ?: return@withContext emptyList()
        dir.listFiles().filter { it.isFile }.mapNotNull { it.name }.filterNot { it.endsWith(TMP_SUFFIX) }
    }

    override suspend fun folders(): List<String> = withContext(Dispatchers.IO) {
        val dir = dirOrNull() ?: return@withContext emptyList()
        dir.listFiles().filter { it.isDirectory }.mapNotNull { it.name }
    }

    /** Export folders are one level deep: only the USB folder itself has subfolders. */
    override fun folder(name: String): ExportTarget {
        check(subfolder == null) { "Nested export folders are not supported" }
        return SafExportTarget(appContext, treeUri, name)
    }

    private companion object {
        const val TMP_SUFFIX = ".tmp"
        const val TMP_MIME = "application/octet-stream"
    }
}
