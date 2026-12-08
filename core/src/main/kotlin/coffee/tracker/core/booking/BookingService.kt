package coffee.tracker.core.booking

import coffee.tracker.core.model.Actor
import coffee.tracker.core.model.Cents
import coffee.tracker.core.model.Transaction
import coffee.tracker.core.model.TransactionType
import coffee.tracker.core.repo.LedgerRepository
import java.time.Clock
import java.time.Duration

sealed interface BookingResult {
    data class Booked(val transaction: Transaction, val newBalance: Cents) : BookingResult
    data class BelowLimit(val balance: Cents, val limit: Cents, val price: Cents) : BookingResult
    data object UserInactive : BookingResult
    data object ProductInactive : BookingResult
    data object NotFound : BookingResult
}

sealed interface UndoResult {
    data class Undone(val storno: Transaction, val newBalance: Cents) : UndoResult
    data object NotFound : UndoResult
    data object NotACoffee : UndoResult
    data object WindowExpired : UndoResult
    data object AlreadyUndone : UndoResult
}

sealed interface AdjustmentResult {
    data class Booked(val transaction: Transaction, val newBalance: Cents) : AdjustmentResult
    data object UserNotFound : AdjustmentResult
    data object InvalidAmount : AdjustmentResult
    data object CommentRequired : AdjustmentResult
}

/** Appends ledger entries: coffee bookings, undo (storno), admin credits and corrections. */
class BookingService(
    private val repo: LedgerRepository,
    private val clock: Clock,
    private val idGenerator: () -> String,
) {
    /** Books one [productId] for [userId] unless the balance would fall below the user's limit. */
    suspend fun bookCoffee(userId: String, productId: String): BookingResult = repo.atomically {
        val user = repo.user(userId)
        val product = repo.products().firstOrNull { it.id == productId }
        when {
            user == null || product == null -> BookingResult.NotFound
            !user.active -> BookingResult.UserInactive
            !product.active -> BookingResult.ProductInactive
            else -> {
                val balance = repo.balance(userId)
                if (balance - product.priceCents < user.minBalanceCents) {
                    BookingResult.BelowLimit(balance, user.minBalanceCents, product.priceCents)
                } else {
                    val tx = Transaction(
                        id = idGenerator(), timestamp = clock.instant(), userId = userId,
                        type = TransactionType.COFFEE, productId = productId,
                        amountCents = -product.priceCents, comment = null,
                        createdBy = Actor.USER, referenceId = null,
                    )
                    repo.append(tx)
                    BookingResult.Booked(tx, balance - product.priceCents)
                }
            }
        }
    }

    /** Reverses a coffee within [UNDO_WINDOW] of its timestamp, at most once. */
    suspend fun undo(transactionId: String): UndoResult = repo.atomically {
        val original = repo.transaction(transactionId)
        when {
            original == null -> UndoResult.NotFound
            original.type != TransactionType.COFFEE -> UndoResult.NotACoffee
            Duration.between(original.timestamp, clock.instant()) > UNDO_WINDOW -> UndoResult.WindowExpired
            repo.transactionsForUser(original.userId).any {
                it.type == TransactionType.STORNO && it.referenceId == original.id
            } -> UndoResult.AlreadyUndone
            else -> {
                val storno = Transaction(
                    id = idGenerator(), timestamp = clock.instant(), userId = original.userId,
                    type = TransactionType.STORNO, productId = original.productId,
                    amountCents = -original.amountCents, comment = null,
                    createdBy = Actor.USER, referenceId = original.id,
                )
                repo.append(storno)
                UndoResult.Undone(storno, repo.balance(original.userId))
            }
        }
    }

    /** Admin credit (e.g. PayPal payment): [amountCents] must be positive, [comment] non-blank. */
    suspend fun credit(userId: String, amountCents: Cents, comment: String): AdjustmentResult =
        adjust(userId, amountCents, comment, TransactionType.CREDIT, amountCents > 0)

    /** Admin correction: [amountCents] must not be zero, [comment] non-blank. */
    suspend fun correction(userId: String, amountCents: Cents, comment: String): AdjustmentResult =
        adjust(userId, amountCents, comment, TransactionType.CORRECTION, amountCents != 0L)

    private suspend fun adjust(
        userId: String, amount: Cents, comment: String, type: TransactionType, amountValid: Boolean,
    ): AdjustmentResult {
        if (!amountValid) return AdjustmentResult.InvalidAmount
        if (comment.isBlank()) return AdjustmentResult.CommentRequired
        return repo.atomically {
            if (repo.user(userId) == null) {
                AdjustmentResult.UserNotFound
            } else {
                val tx = Transaction(
                    id = idGenerator(), timestamp = clock.instant(), userId = userId, type = type,
                    productId = null, amountCents = amount, comment = comment.trim(),
                    createdBy = Actor.ADMIN, referenceId = null,
                )
                repo.append(tx)
                AdjustmentResult.Booked(tx, repo.balance(userId))
            }
        }
    }

    companion object {
        val UNDO_WINDOW: Duration = Duration.ofSeconds(5)
    }
}
