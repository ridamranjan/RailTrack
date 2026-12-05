package com.second.railtrack.ui.home

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.second.railtrack.data.railway.RailwayDirectory
import com.second.railtrack.data.railway.RailwayEntry
import com.second.railtrack.ui.theme.ThemeText as Text
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException

private const val HISTORY_LIMIT = 5
private const val HISTORY_KEY = "recent_searches"
private enum class HomeSearchField { ORIGIN, DESTINATION, TRAIN }

@Composable
internal fun HomeSearch(
    onTrainSearch: (String) -> Unit,
    onStationSearch: (String, String) -> Unit,
    onInvalidSearch: (String) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val preferences = remember(context) {
        context.getSharedPreferences("home_search_stub", Context.MODE_PRIVATE)
    }
    val directories by produceState<Result<RailwayDirectories>?>(null, context) {
        value = withContext(Dispatchers.IO) {
            try {
                Result.success(
                    RailwayDirectories(
                        stations = context.assets.open("railway/stations.tsv").bufferedReader()
                            .use(RailwayDirectory::read),
                        trains = context.assets.open("railway/trains.tsv").bufferedReader()
                            .use(RailwayDirectory::read)
                    )
                )
            } catch (error: IOException) {
                Result.failure(error)
            }
        }
    }
    var origin by rememberSaveable(stateSaver = SearchValue.Saver) {
        mutableStateOf(SearchValue("New Delhi", "NDLS"))
    }
    var destination by rememberSaveable(stateSaver = SearchValue.Saver) {
        mutableStateOf(SearchValue("Patna Jn", "PNBE"))
    }
    var train by rememberSaveable(stateSaver = SearchValue.Saver) {
        mutableStateOf(SearchValue("Shramjeevi Express", "12392"))
    }
    var focusedField by remember { mutableStateOf<HomeSearchField?>(null) }
    var swapRotationTarget by remember { mutableFloatStateOf(0f) }
    val swapRotation by animateFloatAsState(
        targetValue = swapRotationTarget,
        animationSpec = tween(durationMillis = 240),
        label = "Station swap"
    )
    var history by remember(preferences) {
        mutableStateOf(readSearchHistory(preferences.getString(HISTORY_KEY, null)))
    }

    fun updateFocus(field: HomeSearchField, focused: Boolean) {
        if (focused) {
            focusedField = field
        } else if (focusedField == field) {
            focusedField = null
        }
    }

    fun select(field: HomeSearchField, entry: RailwayEntry) {
        val selection = SearchValue(entry.name, entry.code)
        when (field) {
            HomeSearchField.ORIGIN -> origin = selection
            HomeSearchField.DESTINATION -> destination = selection
            HomeSearchField.TRAIN -> train = selection
        }
        focusManager.clearFocus()
    }

    fun submit(search: RecentSearch) {
        val destination = search.destination
        val from = if (destination != null) search.query.stationCode() else null
        val to = destination?.stationCode()
        val trainNumber = if (destination == null) {
            (search.query.code ?: search.query.text).takeIf { it.matches(Regex("[0-9]{5}")) }
        } else {
            null
        }
        when {
            destination == null && trainNumber == null -> {
                onInvalidSearch("Choose a train from the suggestions or enter its five-digit number.")
                return
            }
            destination != null && (from == null || to == null) -> {
                onInvalidSearch("Choose both stations from the suggestions or enter their station codes.")
                return
            }
            destination != null && from == to -> {
                onInvalidSearch("Choose two different stations.")
                return
            }
        }
        history = (listOf(search) + history.filterNot { it.matches(search) }).take(HISTORY_LIMIT)
        val entries = JSONArray()
        history.forEach { entry ->
            entries.put(
                JSONArray()
                    .put(entry.query.text)
                    .put(entry.destination?.text)
                    .put(entry.query.code)
                    .put(entry.destination?.code)
            )
        }
        preferences.edit().putString(HISTORY_KEY, entries.toString()).apply()
        focusManager.clearFocus()
        if (trainNumber != null) onTrainSearch(trainNumber)
        else if (from != null && to != null) onStationSearch(from, to)
    }

    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            Column {
                Box {
                    Column {
                        StationRow(
                            value = origin,
                            onValueChange = { origin = SearchValue(it) },
                            label = "From station",
                            onFocusChange = { updateFocus(HomeSearchField.ORIGIN, it) }
                        )
                        HorizontalDivider(color = colors.outlineVariant)
                        StationRow(
                            value = destination,
                            onValueChange = { destination = SearchValue(it) },
                            label = "To station",
                            onFocusChange = { updateFocus(HomeSearchField.DESTINATION, it) }
                        )
                    }

                    OutlinedIconButton(
                        onClick = {
                            val previousOrigin = origin
                            origin = destination
                            destination = previousOrigin
                            swapRotationTarget += 180f
                        },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 48.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = IconButtonDefaults.outlinedIconButtonColors(
                            containerColor = colors.surface,
                            contentColor = colors.onSurface
                        ),
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Text(
                            text = "⇅",
                            modifier = Modifier
                                .graphicsLayer { rotationZ = swapRotation }
                                .semantics { contentDescription = "Swap stations" },
                            fontSize = 25.sp
                        )
                    }
                }

                SearchAction(
                    label = "Show Trains",
                    enabled = origin.text.isNotBlank() && destination.text.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    showArrow = true,
                    onClick = {
                        val stations = directories?.getOrNull()?.stations
                        submit(RecentSearch(origin.resolve(stations), destination.resolve(stations)))
                    }
                )
            }
        }

        val stationField = focusedField
        if (stationField == HomeSearchField.ORIGIN || stationField == HomeSearchField.DESTINATION) {
            val input = if (stationField == HomeSearchField.ORIGIN) origin else destination
            SearchSuggestions(
                query = input.text,
                directory = directories?.getOrNull()?.stations,
                loadFailed = directories?.isFailure == true,
                emptyMessage = "No matching stations",
                onSelect = { select(stationField, it) }
            )
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(50),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SearchField(
                    value = train,
                    onValueChange = { train = SearchValue(it) },
                    label = "Train name or number",
                    onFocusChange = { updateFocus(HomeSearchField.TRAIN, it) },
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 14.dp, end = 8.dp)
                )
                SearchAction(
                    label = "Search",
                    enabled = train.text.isNotBlank(),
                    modifier = Modifier.fillMaxHeight(),
                    onClick = {
                        submit(RecentSearch(train.resolve(directories?.getOrNull()?.trains)))
                    }
                )
            }
        }

        if (focusedField == HomeSearchField.TRAIN) {
            SearchSuggestions(
                query = train.text,
                directory = directories?.getOrNull()?.trains,
                loadFailed = directories?.isFailure == true,
                emptyMessage = "No matching trains",
                onSelect = { select(HomeSearchField.TRAIN, it) }
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Recent searches",
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface
            )
            if (history.isEmpty()) {
                Text(
                    text = "No recent searches",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            }
            history.forEach { search ->
                Surface(
                    onClick = {
                        if (search.destination == null) {
                            train = search.query
                        } else {
                            origin = search.query
                            destination = search.destination
                        }
                        focusManager.clearFocus()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = colors.surfaceContainerLow,
                    border = BorderStroke(1.dp, colors.outlineVariant)
                ) {
                    Text(
                        text = search.label,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchSuggestions(
    query: String,
    directory: RailwayDirectory?,
    loadFailed: Boolean,
    emptyMessage: String,
    onSelect: (RailwayEntry) -> Unit
) {
    if (query.isBlank() || (directory == null && !loadFailed)) return

    val matches = remember(directory, query) { directory?.suggestions(query).orEmpty() }
    val colors = MaterialTheme.colorScheme
    val firstRow = remember { BringIntoViewRequester() }
    LaunchedEffect(matches.isNotEmpty()) {
        if (matches.isNotEmpty()) firstRow.bringIntoView()
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column {
            if (matches.isEmpty()) {
                Text(
                    text = if (loadFailed) "Railway directory unavailable" else emptyMessage,
                    modifier = Modifier.padding(14.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            }
            matches.forEachIndexed { index, entry ->
                if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                Surface(
                    onClick = { onSelect(entry) },
                    modifier = if (index == 0) Modifier.bringIntoViewRequester(firstRow) else Modifier,
                    color = colors.surface,
                    contentColor = colors.onSurface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = entry.name,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = entry.code,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StationRow(
    value: SearchValue,
    onValueChange: (String) -> Unit,
    label: String,
    onFocusChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 74.dp)
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SearchField(
            value = value,
            onValueChange = onValueChange,
            label = label,
            onFocusChange = onFocusChange,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = { onValueChange("") },
            enabled = value.text.isNotEmpty(),
            modifier = Modifier.semantics { contentDescription = "Clear ${label.lowercase()}" }
        ) {
            Text("×", fontSize = 25.sp)
        }
    }
}

@Composable
private fun SearchField(
    value: SearchValue,
    onValueChange: (String) -> Unit,
    label: String,
    onFocusChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val textStyle = MaterialTheme.typography.titleMedium
    BasicTextField(
        value = value.text,
        onValueChange = onValueChange,
        modifier = modifier
            .onFocusChanged { onFocusChange(it.isFocused) }
            .semantics { contentDescription = label },
        singleLine = true,
        textStyle = textStyle.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier.heightIn(min = 54.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (value.code != null) {
                    Surface(shape = RoundedCornerShape(50), color = colors.primaryContainer) {
                        Text(
                            text = value.code,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onPrimaryContainer,
                            maxLines = 1
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    if (value.text.isEmpty()) {
                        Text(
                            text = label,
                            style = textStyle,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
            }
        }
    )
}

@Composable
private fun SearchAction(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    showArrow: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 54.dp),
        color = if (enabled) colors.primary else colors.surfaceContainerHighest,
        contentColor = if (enabled) colors.onPrimary else colors.onSurfaceVariant
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (showArrow) "$label  →" else label,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

private data class RailwayDirectories(val stations: RailwayDirectory, val trains: RailwayDirectory)

private data class SearchValue(val text: String, val code: String? = null) {
    val label: String
        get() = code?.let { "$text ($it)" } ?: text

    fun resolve(directory: RailwayDirectory?): SearchValue {
        val entry = directory?.resolve(code ?: text) ?: directory?.suggestions(text)?.singleOrNull()
        return if (entry == null) copy(text = text.trim()) else SearchValue(entry.name, entry.code)
    }

    fun stationCode(): String? = (code ?: text).takeIf { it.matches(Regex("[A-Z0-9]{1,8}")) }

    fun matches(other: SearchValue): Boolean =
        if (code != null && other.code != null) code.equals(other.code, ignoreCase = true)
        else text.equals(other.text, ignoreCase = true)

    companion object {
        val Saver = listSaver<SearchValue, String>(
            save = { listOf(it.text, it.code.orEmpty()) },
            restore = { SearchValue(it[0], it[1].ifEmpty { null }) }
        )
    }
}

private data class RecentSearch(val query: SearchValue, val destination: SearchValue? = null) {
    val label: String
        get() = destination?.let { "${query.label} → ${it.label}" } ?: query.label

    fun matches(other: RecentSearch): Boolean =
        query.matches(other.query) && when {
            destination == null -> other.destination == null
            other.destination == null -> false
            else -> destination.matches(other.destination)
        }
}

private fun readSearchHistory(stored: String?): List<RecentSearch> {
    if (stored == null) return emptyList()
    return try {
        val entries = JSONArray(stored)
        (0 until minOf(entries.length(), HISTORY_LIMIT)).mapNotNull { index ->
            val entry = entries.optJSONArray(index) ?: return@mapNotNull null
            val query = entry.optString(0).takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val destination = entry.stringOrNull(1)?.let { SearchValue(it, entry.stringOrNull(3)) }
            RecentSearch(SearchValue(query, entry.stringOrNull(2)), destination)
        }
    } catch (_: JSONException) {
        emptyList()
    }
}

private fun JSONArray.stringOrNull(index: Int): String? =
    if (isNull(index)) null else optString(index).ifBlank { null }
