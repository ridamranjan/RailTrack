package com.second.railtrack.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.second.railtrack.data.railway.RawRailwayResult
import com.second.railtrack.ui.theme.ThemeText as Text

internal data class RawSearchState(
    val title: String,
    val result: RawRailwayResult? = null,
    val error: String? = null
)

@Composable
internal fun RawSearchDialog(state: RawSearchState, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val result = state.result
    val blocks = remember(result) {
        listOfNotNull(
            result?.info?.let { "Train info" to it.chunked(3_000) },
            result?.live?.let { "Live tracking · ${result.originDate} IST" to it.chunked(3_000) },
            result?.between?.let { "Trains between stations" to it.chunked(3_000) }
        )
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth().heightIn(max = 640.dp),
            shape = MaterialTheme.shapes.extraLarge
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(state.title, style = MaterialTheme.typography.titleLarge)
                when {
                    state.error != null -> Text(
                        state.error,
                        modifier = Modifier.padding(vertical = 16.dp),
                        color = colors.error
                    )
                    result == null -> Box(
                        modifier = Modifier.fillMaxWidth().height(96.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                    else -> LazyColumn(
                        modifier = Modifier.weight(1f, fill = false).padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (result.live == null) {
                            result.originDate?.let { date ->
                                item { Text("Latest scheduled run · $date IST") }
                            }
                        }
                        result.note?.let { note ->
                            item { Text(note, color = colors.onSurfaceVariant) }
                        }
                        blocks.forEach { (label, chunks) ->
                            item { Text(label, style = MaterialTheme.typography.titleSmall) }
                            items(chunks) { chunk ->
                                SelectionContainer {
                                    Text(
                                        text = chunk,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text("Close")
                }
            }
        }
    }
}
