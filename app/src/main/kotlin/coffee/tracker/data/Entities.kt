package coffee.tracker.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class UserEntity(
    @PrimaryKey val id: String,
    val name: String,
    val pinHash: String,
    val minBalanceCents: Long,
    val active: Boolean,
    val createdAt: Long, // epoch millis
)

@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey val id: String,
    val name: String,
    val priceCents: Long,
    val active: Boolean,
    val sortOrder: Int,
)

@Entity(
    tableName = "transactions",
    indices = [Index("userId"), Index("timestamp")],
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val timestamp: Long, // epoch millis
    val userId: String,
    val type: String,
    val productId: String?,
    val amountCents: Long,
    val comment: String?,
    val createdBy: String,
    val referenceId: String?,
)

@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 0,
    val paypalMeUrl: String,
    val currency: String,
    val defaultMinBalanceCents: Long,
    val adminPinHash: String,
    @ColumnInfo(defaultValue = "23:30") val exportTime: String, // "HH:mm"
    val exportFolderUri: String?,
    val lastExportAt: Long?, // epoch millis
)
