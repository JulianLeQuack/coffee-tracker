package coffee.tracker

import android.content.Context
import android.net.Uri
import androidx.room.Room
import coffee.tracker.core.admin.AdminService
import coffee.tracker.core.auth.PinAuthenticator
import coffee.tracker.core.booking.BookingService
import coffee.tracker.core.export.ExportService
import coffee.tracker.core.repo.LedgerRepository
import coffee.tracker.core.restore.RestoreService
import coffee.tracker.core.security.PinHasher
import coffee.tracker.data.CoffeeDatabase
import coffee.tracker.data.RoomLedgerRepository
import coffee.tracker.export.SafExportTarget
import java.time.Clock
import java.time.ZoneId
import java.util.UUID

/** Simple manual dependency container. One instance per process, owned by [CoffeeApp]. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: CoffeeDatabase =
        Room.databaseBuilder(appContext, CoffeeDatabase::class.java, "coffee.db").build()
    val repository: LedgerRepository = RoomLedgerRepository(database)
    val clock: Clock = Clock.systemDefaultZone()
    /** The tablet's current time zone (read on every use, so a time zone change applies at once). */
    val zone: ZoneId get() = ZoneId.systemDefault()
    val idGenerator: () -> String = { UUID.randomUUID().toString() }

    val pinHasher = PinHasher()
    /** Shared so the PIN lockout survives screen changes. */
    val authenticator = PinAuthenticator(repository, pinHasher, clock)
    val bookingService = BookingService(repository, clock, idGenerator)
    val adminService = AdminService(repository, pinHasher, authenticator, clock, idGenerator)

    fun exportService(folderUri: String): ExportService =
        ExportService(repository, SafExportTarget(appContext, Uri.parse(folderUri)), clock, zone)

    fun restoreService(folderUri: String): RestoreService =
        RestoreService(repository, SafExportTarget(appContext, Uri.parse(folderUri)), clock, idGenerator, zone)
}
