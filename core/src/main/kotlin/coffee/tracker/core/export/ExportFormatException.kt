package coffee.tracker.core.export

/** Thrown when an exported file cannot be parsed or has an unsupported schema. */
class ExportFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)
