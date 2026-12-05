package com.second.railtrack.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.second.railtrack.domain.time.BinRetention
import com.second.railtrack.ui.common.pnrControlColor
import com.second.railtrack.ui.state.PnrStorageState
import com.second.railtrack.ui.state.StorageFeedbackKey
import com.second.railtrack.ui.state.StorageSurface
import com.second.railtrack.ui.theme.RailTrackCard
import com.second.railtrack.ui.theme.ThemeText as Text

/**
 * Optional so existing Settings previews and isolated
 * regression tests remain compatible.
 */
data class StorageSettingsActions(
    val onArchive: () -> Unit,
    val onBin: () -> Unit
)

/* =========================================================
   STORAGE NAVIGATION ENTRY
========================================================= */

@Composable
internal fun StorageSettingsLink(
    title: String,
    description: String,
    @DrawableRes icon: Int,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface
        ),
        border = BorderStroke(
            1.dp,
            scheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    role = Role.Button,
                    onClick = onClick
                )
                .heightIn(min = 48.dp)
                .padding(16.dp),

            horizontalArrangement =
                Arrangement.spacedBy(12.dp),

            verticalAlignment =
                Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = pnrControlColor(
                    scheme.onSurface,
                    scheme.surfaceContainerLow
                )
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement =
                    Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface
                )

                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
    }
}

/* =========================================================
   RETENTION LABELS
========================================================= */

private fun BinRetention.label(): String =
    when (this) {
        BinRetention.NEVER ->
            "Never automatically delete"

        BinRetention.DAYS_30 ->
            "30 days (Default)"

        else ->
            "$days days"
    }

/**
 * Capture the policy displayed when a dialog opens.
 *
 * If the policy changes while the dialog remains open,
 * the previous confirmation becomes invalid.
 */
private data class RetentionDialogBaseline(
    val retention: BinRetention,
    val error: String?
)

/* =========================================================
   BIN RETENTION SETTINGS
========================================================= */

@Composable
internal fun BinRetentionSettings(
    state: PnrStorageState,
    onRetentionSelected: (BinRetention, Boolean) -> Unit,
    onFeedbackDismissed: (Long) -> Unit
) {
    val scheme = MaterialTheme.colorScheme

    var baseline by remember {
        mutableStateOf<RetentionDialogBaseline?>(null)
    }

    var selected by remember {
        mutableStateOf(BinRetention.DEFAULT)
    }

    val enabled =
        state.retentionReady &&
                !state.isChangingRetention

    val feedback =
        state.feedback[
            StorageFeedbackKey(
                StorageSurface.BIN_RETENTION
            )
        ]

    RailTrackCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),

            verticalArrangement =
                Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Bin retention",

                style =
                    MaterialTheme.typography.titleMedium,

                fontWeight =
                    FontWeight.SemiBold
            )

            Text(
                text = when {
                    !state.retentionReady ->
                        "Loading retention settings."

                    state.retentionError != null ->
                        "Automatic cleanup is paused."

                    else ->
                        state.retention.label()
                },

                style =
                    MaterialTheme.typography.bodyMedium
            )

            Text(
                text = "Retention is measured from the time an item " +
                        "enters the Bin. Cleanup runs while the app is open.",

                style =
                    MaterialTheme.typography.bodySmall
            )

            state.retentionError?.let { error ->
                Text(
                    text = error,

                    modifier = Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                    },

                    color = scheme.error,

                    style =
                        MaterialTheme.typography.bodySmall
                )
            }

            OutlinedButton(
                onClick = {
                    baseline = RetentionDialogBaseline(
                        state.retention,
                        state.retentionError
                    )

                    selected =
                        if (state.retentionError == null) {
                            state.retention
                        } else {
                            BinRetention.NEVER
                        }
                },

                enabled = enabled,

                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text("Change retention")
            }

            state.cleanupError?.let { error ->
                Text(
                    text = error,
                    color = scheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            if (state.isChangingRetention) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )
            }

            feedback?.let { message ->
                Text(
                    text = message.text,

                    modifier = Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                    },

                    color = if (message.isError) {
                        scheme.error
                    } else {
                        scheme.onSurface
                    }
                )

                TextButton(
                    onClick = {
                        onFeedbackDismissed(
                            message.id
                        )
                    },

                    modifier =
                        Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Dismiss message")
                }
            }
        }
    }

    /* =====================================================
       RETENTION SELECTION AND CONFIRMATION

       Deliberately not rememberSaveable:
       a recreated screen requires fresh confirmation.
    ===================================================== */

    baseline?.let { original ->

        val current =
            enabled &&
                    state.retention == original.retention &&
                    state.retentionError == original.error

        val old =
            if (original.error == null) {
                original.retention
            } else {
                BinRetention.NEVER
            }

        val shorter =
            shortensRetention(
                old,
                selected
            )

        val changed =
            selected != original.retention ||
                    original.error != null

        AlertDialog(
            onDismissRequest = {
                baseline = null
            },

            title = {
                Text("Bin retention")
            },

            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(
                            rememberScrollState()
                        ),

                    verticalArrangement =
                        Arrangement.spacedBy(6.dp)
                ) {
                    Column(
                        modifier =
                            Modifier.selectableGroup()
                    ) {
                        BinRetention.entries.forEach { option ->

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected =
                                            selected == option,

                                        enabled =
                                            current,

                                        role =
                                            Role.RadioButton,

                                        onClick = {
                                            selected = option
                                        }
                                    )
                                    .heightIn(min = 48.dp)
                                    .padding(vertical = 8.dp),

                                verticalAlignment =
                                    Alignment.CenterVertically,

                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(
                                    selected =
                                        selected == option,

                                    onClick = null,

                                    enabled = current
                                )

                                Text(
                                    text = option.label(),

                                    modifier =
                                        Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    if (!current) {
                        Text(
                            "The setting changed. Close this dialog and try again."
                        )
                    } else if (shorter) {
                        Text(
                            text = "Shorter retention may permanently delete " +
                                    "existing Bin items immediately. " +
                                    "This cannot be undone.",

                            color = scheme.error,

                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            }
                        )
                    }
                }
            },

            confirmButton = {
                TextButton(
                    enabled =
                        current && changed,

                    modifier =
                        Modifier.heightIn(min = 48.dp),

                    onClick = {
                        if (current && changed) {
                            baseline = null

                            onRetentionSelected(
                                selected,
                                shorter
                            )
                        }
                    }
                ) {
                    Text(
                        if (shorter) {
                            "Apply and allow deletion"
                        } else {
                            "Apply"
                        }
                    )
                }
            },

            dismissButton = {
                TextButton(
                    onClick = {
                        baseline = null
                    },

                    modifier =
                        Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}
private fun shortensRetention(old: BinRetention, new: BinRetention): Boolean =
    (new.durationMillis ?: Long.MAX_VALUE) < (old.durationMillis ?: Long.MAX_VALUE)
