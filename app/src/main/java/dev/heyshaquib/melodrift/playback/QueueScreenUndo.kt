package dev.heyshaquib.melodrift.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

const val ACTION_QUEUE_REMOVE_WITH_UNDO = "dev.heyshaquib.melodrift.action.QUEUE_REMOVE_WITH_UNDO"
const val ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO = "dev.heyshaquib.melodrift.action.QUEUE_REMOVE_ENTRIES_WITH_UNDO"
const val ACTION_QUEUE_CLEAR_WITH_UNDO = "dev.heyshaquib.melodrift.action.QUEUE_CLEAR_WITH_UNDO"
const val ACTION_QUEUE_UNDO = "dev.heyshaquib.melodrift.action.QUEUE_UNDO"
const val EXTRA_QUEUE_UNDO_TOKEN = "melodrift.queueUndo.token"
const val EXTRA_QUEUE_BULK_MEDIA_IDS = "melodrift.queueBulk.mediaIds"
const val EXTRA_QUEUE_BULK_ENTRY_IDS = "melodrift.queueBulk.entryIds"
const val EXTRA_QUEUE_BULK_ENTRY_ID_PRESENT = "melodrift.queueBulk.entryIdPresent"
const val EXTRA_QUEUE_BULK_OCCURRENCES = "melodrift.queueBulk.occurrences"

/** Process-local, latest-only UI feedback; never persisted or sent to a party. */
data class QueueUndoNotice(val token: String, val message: String)

object QueueScreenUndo {
    private val mutableNotice = MutableStateFlow<QueueUndoNotice?>(null)
    val notice: StateFlow<QueueUndoNotice?> = mutableNotice.asStateFlow()

    internal fun publish(notice: QueueUndoNotice) {
        mutableNotice.value = notice
    }

    internal fun clear() {
        mutableNotice.value = null
    }
}
