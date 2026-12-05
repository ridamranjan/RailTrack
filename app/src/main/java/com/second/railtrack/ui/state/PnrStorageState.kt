package com.second.railtrack.ui.state

import com.second.railtrack.domain.time.BinRetention

enum class StorageSurface {
    ACTIVE,
    ARCHIVE,
    BIN,
    BIN_RETENTION
}

data class StorageFeedbackKey(
    val surface: StorageSurface,
    val pnr: String? = null
)

data class StorageFeedback(
    val id: Long,
    val text: String,
    val isError: Boolean
)

data class PnrStorageState(
    val archived: List<StoredPnrSummary> = emptyList(),
    val bin: List<StoredPnrSummary> = emptyList(),
    val isLoading: Boolean = true,
    val loadError: String? = null,
    val retention: BinRetention = BinRetention.DEFAULT,
    val retentionReady: Boolean = false,
    val retentionError: String? = null,
    val cleanupError: String? = null,
    val busyPnrs: Set<String> = emptySet(),
    val isClearingBin: Boolean = false,
    val isChangingRetention: Boolean = false,
    val feedback: Map<StorageFeedbackKey, StorageFeedback> =
        emptyMap()
)

data class StoredPnrSummary(
    val pnrNumber: String,
    val trainNumber: String,
    val trainName: String,
    val journeyDate: String,
    val fromStation: String,
    val toStation: String,
    val archivedAtMillis: Long?,
    val trashedAtMillis: Long?
)