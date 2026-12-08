package coffee.tracker

import android.content.Context
import androidx.room.Room
import coffee.tracker.data.CoffeeDatabase
import coffee.tracker.data.RoomLedgerRepository
import coffee.tracker.core.repo.LedgerRepository
import java.time.Clock
import java.time.ZoneId

/** Simple manual dependency container. */
class AppContainer(context: Context) {
    val database: CoffeeDatabase =
        Room.databaseBuilder(context.applicationContext, CoffeeDatabase::class.java, "coffee.db").build()
    val repository: LedgerRepository = RoomLedgerRepository(database)
    val clock: Clock = Clock.systemDefaultZone()
    val zone: ZoneId = ZoneId.systemDefault()
}
