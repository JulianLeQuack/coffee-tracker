package coffee.tracker.export

import android.content.Context
import android.content.Intent
import android.net.Uri

object ExportFolderPermission {
    /** Call with the URI returned by ACTION_OPEN_DOCUMENT_TREE. */
    fun persist(context: Context, treeUri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
    }

    /** True if a persisted read+write grant for [treeUri] still exists. */
    fun hasPermission(context: Context, treeUri: Uri): Boolean =
        context.contentResolver.persistedUriPermissions.any {
            it.uri == treeUri && it.isReadPermission && it.isWritePermission
        }
}
