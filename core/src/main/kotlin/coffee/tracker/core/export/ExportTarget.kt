package coffee.tracker.core.export

/**
 * A folder on the USB stick. On Android implemented with the Storage Access Framework (DocumentFile);
 * in tests with a temp directory or a map.
 */
interface ExportTarget {
    suspend fun exists(fileName: String): Boolean
    /**
     * Creates or overwrites [fileName] with [bytes]. Implementations should write to a temporary
     * file (`<fileName>.tmp`) and rename it, so no half-written file is left behind on failure.
     * A subfolder target creates its folder on the first write.
     */
    suspend fun write(fileName: String, bytes: ByteArray)
    suspend fun read(fileName: String): ByteArray?
    /** Names of the files in the folder. Temporary `.tmp` files of unfinished writes are not listed. */
    suspend fun list(): List<String>
    /** Names of the subfolders of this folder. */
    suspend fun folders(): List<String>
    /** The subfolder [name] of this folder. It need not exist yet: reading finds nothing, writing creates it. */
    fun folder(name: String): ExportTarget
}
