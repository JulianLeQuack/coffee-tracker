package coffee.tracker.core.export

/**
 * A folder on the USB stick. On Android implemented with the Storage Access Framework (DocumentFile);
 * in tests with a temp directory or a map.
 */
interface ExportTarget {
    suspend fun exists(fileName: String): Boolean
    /** Creates or overwrites [fileName] with [bytes]. Must not leave a half-written file behind on failure if avoidable. */
    suspend fun write(fileName: String, bytes: ByteArray)
    suspend fun read(fileName: String): ByteArray?
    suspend fun list(): List<String>
}
