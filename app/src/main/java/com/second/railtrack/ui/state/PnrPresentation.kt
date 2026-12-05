package com.second.railtrack.ui.state

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Identifies both the owner and the revision of a pending operation message. */
data class ScopedPnrFeedback(val pnr: String, val message: PnrOperationMessage) {
    fun homeText(): String = "PNR …${pnr.takeLast(4)}: ${message.text}"
}

enum class PnrRecordState { READABLE, LOADING, UNREADABLE, UNAVAILABLE, MISSING }

/** Never acknowledge a presentation that was interrupted or failed. */
internal suspend fun presentPnrFeedback(
    feedback: ScopedPnrFeedback,
    present: suspend () -> Unit,
    acknowledge: (String, Long) -> Unit
) {
    present()
    currentCoroutineContext().ensureActive()
    acknowledge(feedback.pnr, feedback.message.id)
}