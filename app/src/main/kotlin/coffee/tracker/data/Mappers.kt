package coffee.tracker.data

import coffee.tracker.core.model.Actor
import coffee.tracker.core.model.Product
import coffee.tracker.core.model.Settings
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.TransactionType
import coffee.tracker.core.model.User
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val HH_MM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

fun formatExportTime(time: LocalTime): String = time.format(HH_MM)
fun parseExportTime(text: String): LocalTime = LocalTime.parse(text, HH_MM)

fun User.toEntity() = UserEntity(id, name, pinHash, minBalanceCents, active, createdAt.toEpochMilli())
fun UserEntity.toModel() = User(id, name, pinHash, minBalanceCents, active, Instant.ofEpochMilli(createdAt))

fun Product.toEntity() = ProductEntity(id, name, priceCents, active, sortOrder)
fun ProductEntity.toModel() = Product(id, name, priceCents, active, sortOrder)

fun Transaction.toEntity() = TransactionEntity(
    id = id,
    timestamp = timestamp.toEpochMilli(),
    userId = userId,
    type = type.name,
    productId = productId,
    amountCents = amountCents,
    comment = comment,
    createdBy = createdBy.name,
    referenceId = referenceId,
)

fun TransactionEntity.toModel() = Transaction(
    id = id,
    timestamp = Instant.ofEpochMilli(timestamp),
    userId = userId,
    type = TransactionType.valueOf(type),
    productId = productId,
    amountCents = amountCents,
    comment = comment,
    createdBy = Actor.valueOf(createdBy),
    referenceId = referenceId,
)

fun Settings.toEntity() = SettingsEntity(
    id = 0,
    paypalMeUrl = paypalMeUrl,
    currency = currency,
    defaultMinBalanceCents = defaultMinBalanceCents,
    adminPinHash = adminPinHash,
    exportTime = formatExportTime(exportTime),
    exportFolderUri = exportFolderUri,
    lastExportAt = lastExportAt?.toEpochMilli(),
)

fun SettingsEntity.toModel() = Settings(
    paypalMeUrl = paypalMeUrl,
    currency = currency,
    defaultMinBalanceCents = defaultMinBalanceCents,
    adminPinHash = adminPinHash,
    exportTime = parseExportTime(exportTime),
    exportFolderUri = exportFolderUri,
    lastExportAt = lastExportAt?.let(Instant::ofEpochMilli),
)
