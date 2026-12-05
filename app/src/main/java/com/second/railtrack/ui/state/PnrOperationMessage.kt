package com.second.railtrack.ui.state

enum class PnrMessageKind {
    REFRESH,
    DELETE
}

data class PnrOperationMessage(
    val id: Long,
    val kind: PnrMessageKind,
    val text: String
)
