
package com.second.railtrack.ui.storage

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

import com.second.railtrack.R
import com.second.railtrack.ui.state.StoredPnrSummary
import com.second.railtrack.domain.time.BinRetention
import com.second.railtrack.domain.time.RAILWAY_ZONE
import com.second.railtrack.domain.time.parseRailwayDate

import com.second.railtrack.ui.common.PnrAdaptiveTopBar
import com.second.railtrack.ui.common.PnrBackButton
import com.second.railtrack.ui.common.PnrLoadWarning
import com.second.railtrack.ui.common.availableText
import com.second.railtrack.ui.common.formatClockTime
import com.second.railtrack.ui.common.formatJourneyDate

import com.second.railtrack.ui.theme.LocalRailwayTimeFormat
import com.second.railtrack.ui.theme.RailTrackCard
import com.second.railtrack.ui.theme.ThemeText as Text

import com.second.railtrack.ui.settings.BinRetentionSettings
import com.second.railtrack.ui.state.PnrStorageState
import com.second.railtrack.ui.state.StorageFeedbackKey
import com.second.railtrack.ui.state.StorageSurface

import java.time.Instant

private const val DELETE_ALL_LABEL = "Delete all permanently"

internal enum class StorageScreenMode(
    val title: String,
    val surface: StorageSurface
) {
    ARCHIVE(
        "Archive",
        StorageSurface.ARCHIVE
    ),

    BIN(
        "Bin",
        StorageSurface.BIN
    )
}

internal data class StorageScreenActions(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onRecover: (StoredPnrSummary) -> Unit,
    val onConfirmRemove: (StoredPnrSummary) -> Unit,
    val onConfirmClearBin: () -> Unit,
    val onRetentionSelected: ((BinRetention, Boolean) -> Unit)?,
    val onFeedbackShown: (StorageFeedbackKey, Long) -> Unit
)

private sealed interface StorageConfirmation {

    data class Remove(
        val item: StoredPnrSummary
    ) : StorageConfirmation

    data object ClearBin : StorageConfirmation
}

/* =========================================================
   SHARED ARCHIVE AND BIN SCREEN
========================================================= */

@Composable
internal fun PnrStorageScreen(
    mode: StorageScreenMode,
    state: PnrStorageState,
    actions: StorageScreenActions,
    modifier: Modifier = Modifier,
    externallyBusyPnrs: Set<String> = emptySet()
) {
    val isBin =
        mode == StorageScreenMode.BIN

    val rows =
        if (isBin) state.bin else state.archived

    val scheme =
        MaterialTheme.colorScheme

    val host = remember {
        SnackbarHostState()
    }

    var confirmation by remember(mode) {
        mutableStateOf<StorageConfirmation?>(null)
    }

    // A failed or incomplete read must not
    // authorize destructive actions.
    val ready =
        !state.isLoading &&
                state.loadError == null &&
                !state.isClearingBin &&
                !state.isChangingRetention

    fun canAct(
        item: StoredPnrSummary
    ): Boolean =
        ready &&
                item.pnrNumber !in state.busyPnrs &&
                item.pnrNumber !in externallyBusyPnrs

    val canClear =
        isBin &&
                ready &&
                rows.isNotEmpty() &&
                state.busyPnrs.isEmpty() &&
                rows.none {
                    it.pnrNumber in externallyBusyPnrs
                }

    StorageFeedbackEffect(
        mode = mode,
        state = state,
        host = host,
        onShown = actions.onFeedbackShown
    )

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        contentColor = scheme.onBackground,

        snackbarHost = {
            SnackbarHost(host)
        },

        topBar = {
            if (isBin) {
                BinTopBar(
                    onBack = actions.onBack,
                    clearEnabled = canClear,

                    onClear = {
                        confirmation =
                            StorageConfirmation.ClearBin
                    }
                )
            } else {
                PnrAdaptiveTopBar(
                    mode.title,
                    actions.onBack
                )
            }
        }
    ) { padding ->

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),

            contentPadding =
                PaddingValues(16.dp),

            verticalArrangement =
                Arrangement.spacedBy(12.dp)
        ) {

            if (isBin && actions.onRetentionSelected != null) {
                item(key = "retention") {
                    BinRetentionSettings(
                        state = state,
                        onRetentionSelected = actions.onRetentionSelected,
                        onFeedbackDismissed = { id ->
                            actions.onFeedbackShown(StorageFeedbackKey(StorageSurface.BIN_RETENTION), id)
                        }
                    )
                }
            }

            state.loadError?.let { error ->
                item(key = "load_error") {
                    PnrLoadWarning(
                        message = error,
                        isLoading = state.isLoading,
                        onRetry = actions.onRetry
                    )
                }
            }

            if (
                state.isLoading ||
                state.isClearingBin
            ) {
                item(key = "loading") {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                contentDescription =
                                    if (state.isClearingBin) {
                                        "Clearing Bin"
                                    } else {
                                        "Loading ${mode.title}"
                                    }
                            }
                    )
                }
            }

            if (
                rows.isEmpty() &&
                !state.isLoading &&
                state.loadError == null
            ) {
                item(key = "empty") {

                    RailTrackCard(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),

                            verticalArrangement =
                                Arrangement.spacedBy(8.dp),

                            horizontalAlignment =
                                Alignment.CenterHorizontally
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (isBin) {
                                        R.drawable.ic_pnr_delete
                                    } else {
                                        R.drawable.ic_pnr_archive
                                    }
                                ),

                                contentDescription = null,

                                modifier =
                                    Modifier.size(32.dp)
                            )

                            Text(
                                text = if (isBin) {
                                    "Bin is empty"
                                } else {
                                    "Archive is empty"
                                },

                                style =
                                    MaterialTheme.typography.titleMedium
                            )

                            Text(
                                text = if (isBin) {
                                    "Deleted reservations will appear here."
                                } else {
                                    "Archived reservations will appear here."
                                },

                                style =
                                    MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            items(
                items = rows,
                key = { it.pnrNumber }
            ) { item ->

                val enabled =
                    canAct(item)

                StoredPnrCard(
                    item = item,
                    isBin = isBin,
                    state = state,
                    enabled = enabled,

                    busy =
                        item.pnrNumber in state.busyPnrs ||
                                item.pnrNumber in externallyBusyPnrs,

                    onRecover = {
                        if (enabled) {
                            actions.onRecover(item)
                        }
                    },

                    onRemove = {
                        if (enabled) {
                            confirmation =
                                StorageConfirmation.Remove(item)
                        }
                    }
                )
            }
        }
    }

    /* =====================================================
       CONFIRMATION DIALOGS

       Dialogs deliberately do not survive recreation.
       A permanent operation requires fresh confirmation
       against the current screen state.
    ===================================================== */

    confirmation?.let { request ->
        val target =
            (request as? StorageConfirmation.Remove)?.item

        // Revalidate the exact card at confirmation time.
        // The controller performs an additional
        // storage-side lifecycle check.
        val allowed =
            if (target == null) {
                canClear
            } else {
                canAct(target) &&
                        rows.any { it == target }
            }

        val label = when {
            target == null -> DELETE_ALL_LABEL
            isBin -> "Delete permanently"
            else -> "Move to Bin"
        }

        val warning = when {
            target == null ->
                "Permanently delete every reservation in the Bin " +
                        "at execution time? This cannot be undone. " +
                        "Active and archived reservations are not affected."

            isBin ->
                "Permanently delete the saved reservation ending in " +
                        "${target.pnrNumber.takeLast(4)}? " +
                        "This cannot be undone."

            else ->
                "Move the reservation ending in " +
                        "${target.pnrNumber.takeLast(4)} to the Bin? " +
                        "You can recover it from the Bin before permanent deletion."
        }

        AlertDialog(
            onDismissRequest = {
                confirmation = null
            },

            title = {
                Text("$label?")
            },

            text = {
                Text(
                    if (allowed) {
                        warning
                    } else {
                        "This action is no longer available. " +
                                "Close this dialog and check the current list."
                    }
                )
            },

            confirmButton = {
                TextButton(
                    modifier = Modifier
                        .testTag("storage-confirm")
                        .heightIn(min = 48.dp),

                    enabled = allowed,

                    onClick = {
                        if (allowed) {
                            confirmation = null

                            if (target == null) {
                                actions.onConfirmClearBin()
                            } else {
                                actions.onConfirmRemove(target)
                            }
                        }
                    }
                ) {
                    Text(label)
                }
            },

            dismissButton = {
                TextButton(
                    modifier =
                        Modifier.heightIn(min = 48.dp),

                    onClick = {
                        confirmation = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

/* =========================================================
   BIN TOP BAR
========================================================= */

@Composable
private fun BinTopBar(
    onBack: () -> Unit,
    clearEnabled: Boolean,
    onClear: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(end = 12.dp)
    ) {
        val stacked =
            maxWidth < 360.dp ||
                    LocalDensity.current.fontScale >= 1.3f

        if (stacked) {
            Column {

                Row(
                    verticalAlignment =
                        Alignment.CenterVertically
                ) {
                    PnrBackButton(
                        onClick = onBack
                    )

                    Text(
                        text = "Bin",

                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 12.dp),

                        style =
                            MaterialTheme.typography.titleLarge,

                        fontWeight =
                            FontWeight.Bold
                    )
                }

                ClearBinButton(
                    enabled = clearEnabled,
                    onClick = onClear,

                    modifier =
                        Modifier.align(Alignment.End)
                )
            }
        } else {
            Row(
                modifier =
                    Modifier.heightIn(min = 64.dp),

                verticalAlignment =
                    Alignment.CenterVertically
            ) {
                PnrBackButton(
                    onClick = onBack
                )

                Text(
                    text = "Bin",
                    modifier = Modifier.weight(1f),

                    style =
                        MaterialTheme.typography.titleLarge,

                    fontWeight =
                        FontWeight.Bold
                )

                ClearBinButton(
                    enabled = clearEnabled,
                    onClick = onClear
                )
            }
        }
    }
}

@Composable
private fun ClearBinButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    StorageActionButton(
        icon = R.drawable.ic_pnr_clear_bin,
        label = DELETE_ALL_LABEL,
        description = DELETE_ALL_LABEL,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier
    )
}

/* =========================================================
   MINIMAL STORED RESERVATION CARD

   No passenger information.
   No reservation status.
   No fares.
   No refresh action.
   No network request.
========================================================= */

@Composable
private fun StoredPnrCard(
    item: StoredPnrSummary,
    isBin: Boolean,
    state: PnrStorageState,
    enabled: Boolean,
    busy: Boolean,
    onRecover: () -> Unit,
    onRemove: () -> Unit
) {
    val suffix =
        item.pnrNumber.takeLast(4)

    val scheme =
        MaterialTheme.colorScheme

    val date = remember(item.journeyDate) {
        parseRailwayDate(item.journeyDate)
    }

    val timeFormat =
        LocalRailwayTimeFormat.current

    val expiry =
        if (
            isBin &&
            state.retentionReady &&
            state.retentionError == null
        ) {
            item.trashedAtMillis
                ?.takeIf { it >= 0L }
                ?.let(state.retention::expiresAtMillis)
        } else {
            null
        }

    val expiryText = remember(
        expiry,
        timeFormat
    ) {
        expiry?.let { millis ->
            val at = Instant.ofEpochMilli(millis)
                .atZone(RAILWAY_ZONE)

            val time = formatClockTime(
                at.toLocalTime().toString(),
                timeFormat
            )

            "Eligible for deletion from " +
                    "${formatJourneyDate(at.toLocalDate())}, $time IST"
        }
    }

    RailTrackCard(
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier =
                Modifier.padding(16.dp),

            verticalArrangement =
                Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "PNR ending in $suffix",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge
                )
                StorageActionIcon(
                    icon = R.drawable.ic_pnr_recover,
                    description = "Recover PNR ending in $suffix",
                    enabled = enabled,
                    onClick = onRecover
                )
                if (!isBin) {
                    StorageActionIcon(
                        icon = R.drawable.ic_pnr_delete,
                        description = "Move to Bin PNR ending in $suffix",
                        enabled = enabled,
                        onClick = onRemove
                    )
                }
            }

            Text(
                text = listOfNotNull(
                    availableText(item.trainNumber),
                    availableText(item.trainName)
                )
                    .joinToString(" · ")
                    .ifBlank {
                        "Train unavailable"
                    },

                style =
                    MaterialTheme.typography.titleMedium,

                fontWeight =
                    FontWeight.SemiBold
            )

            Text(
                text = date?.let {
                    formatJourneyDate(it)
                } ?: "Journey date unavailable",

                style =
                    MaterialTheme.typography.bodyMedium
            )

            Text(
                text =
                    "${availableText(item.fromStation) ?: "Unknown origin"} " +
                            "→ " +
                            "${availableText(item.toStation) ?: "Unknown destination"}",

                style =
                    MaterialTheme.typography.bodyMedium
            )

            if (expiryText != null) {
                Text(
                    text = expiryText,

                    style =
                        MaterialTheme.typography.bodySmall
                )
            }

            if (busy) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription =
                                "Updating PNR ending in $suffix"
                        }
                )
            }

            if (isBin) {
                HorizontalDivider(color = scheme.outlineVariant)
                StorageActionButton(
                    icon = R.drawable.ic_pnr_delete,
                    label = "Delete permanently",
                    description = "Delete permanently PNR ending in $suffix",
                    enabled = enabled,
                    onClick = onRemove,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}

/* =========================================================
   ACCESSIBLE STORAGE ACTION
========================================================= */

@Composable
private fun StorageActionIcon(
    @DrawableRes icon: Int,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp)
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun StorageActionButton(
    @DrawableRes icon: Int,
    label: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TextButton(
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics {
                contentDescription = description
            },

        onClick = onClick,
        enabled = enabled
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(24.dp)
        )

        Spacer(
            Modifier.width(8.dp)
        )

        Text(label)
    }
}

/* =========================================================
   LIFECYCLE-AWARE OPERATION FEEDBACK
========================================================= */

@Composable
private fun StorageFeedbackEffect(
    mode: StorageScreenMode,
    state: PnrStorageState,
    host: SnackbarHostState,
    onShown: (StorageFeedbackKey, Long) -> Unit
) {
    val lifecycle =
        LocalLifecycleOwner.current.lifecycle

    val acknowledge by rememberUpdatedState(
        onShown
    )

    val pending = state.feedback.entries
        .filter {
            it.key.surface == mode.surface
        }
        .minByOrNull {
            it.value.id
        }

    LaunchedEffect(
        host,
        lifecycle,
        pending?.key,
        pending?.value
    ) {
        val entry =
            pending ?: return@LaunchedEffect

        var completed = false

        lifecycle.repeatOnLifecycle(
            Lifecycle.State.RESUMED
        ) {
            if (!completed) {

                val message =
                    entry.key.pnr?.let {
                        "PNR ending in ${it.takeLast(4)}: " +
                                entry.value.text
                    } ?: entry.value.text

                host.showSnackbar(
                    message = message,
                    withDismissAction = true,
                    duration = SnackbarDuration.Short
                )

                completed = true

                acknowledge(
                    entry.key,
                    entry.value.id
                )
            }
        }
    }
}
