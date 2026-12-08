package coffee.tracker.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [UserEntity::class, ProductEntity::class, TransactionEntity::class, SettingsEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class CoffeeDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun productDao(): ProductDao
    abstract fun transactionDao(): TransactionDao
    abstract fun settingsDao(): SettingsDao
}
