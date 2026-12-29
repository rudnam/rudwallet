package com.rudnam.wallet.core.data.repository

import com.rudnam.wallet.core.model.RecordInput
import com.rudnam.wallet.core.model.Transaction
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** What happened to a record, said once the sheet that did it has closed (the app's snackbar, with Undo). */
sealed interface RecordEvent {
    /** A new record; undoing deletes it. */
    data class Added(val record: Transaction) : RecordEvent

    /** Kept on the phone until there's a connection. */
    data object Queued : RecordEvent

    /** A record to review was confirmed. */
    data object Confirmed : RecordEvent

    /** A record to review went under a category (null: a transfer, or none); [before] is how it stood. [learned]: its shop goes there from now on. */
    data class Filed(val before: Transaction, val categoryId: Long?, val learned: Boolean) : RecordEvent

    /** A record to review wasn't recorded, or a payment that was there twice went. */
    data class Dropped(val record: Transaction) : RecordEvent

    /** Several records to review went under their categories. */
    data class FiledAll(val count: Int) : RecordEvent

    /** Every record at a shop went under a category. */
    data class ShopFiled(val count: Int, val categoryId: Long) : RecordEvent

    /** A record was changed; [before] puts it back. */
    data class Changed(val id: Long, val before: RecordInput) : RecordEvent

    /** A record was deleted; [restorable]: the server keeps it a day (one not sent yet is simply gone). */
    data class Deleted(val id: Long, val restorable: Boolean) : RecordEvent

    /** Something that was tried didn't happen: the server's reason, or null when it couldn't be reached. */
    data class Failed(val message: String?) : RecordEvent
}

@Singleton
class RecordEvents @Inject constructor() {
    private val events = MutableSharedFlow<RecordEvent>(extraBufferCapacity = 8)

    val all: SharedFlow<RecordEvent> = events.asSharedFlow()

    fun send(event: RecordEvent) {
        events.tryEmit(event)
    }
}
