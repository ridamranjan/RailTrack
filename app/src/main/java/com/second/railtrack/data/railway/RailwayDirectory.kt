package com.second.railtrack.data.railway

import java.io.BufferedReader

internal data class RailwayEntry(val code: String, val name: String)

internal class RailwayDirectory(entries: List<RailwayEntry>) {
    private val indexed = entries.map(::IndexedEntry)
    private val byCode = indexed.associateBy { it.code }
    private val byName = indexed.groupBy { it.name }

    fun resolve(query: String): RailwayEntry? {
        val key = normalize(query)
        return byCode[key]?.entry ?: byName[key]?.singleOrNull()?.entry
    }

    fun suggestions(query: String): List<RailwayEntry> {
        val key = normalize(query)
        if (key.isEmpty()) return emptyList()

        val words = key.split(' ')
        return indexed
            .asSequence()
            .mapNotNull { match ->
                val rank = when {
                    match.code == key -> 0
                    match.name == key -> 1
                    match.code.startsWith(key) -> 2
                    match.name.startsWith(key) -> 3
                    words.all { word ->
                        match.code.startsWith(word) || match.words.any { it.startsWith(word) }
                    } -> 4
                    key in match.name -> 5
                    else -> return@mapNotNull null
                }
                rank to match.entry
            }
            .sortedBy { it.first }
            .take(6)
            .map { it.second }
            .toList()
    }

    private class IndexedEntry(val entry: RailwayEntry) {
        val code = entry.code.lowercase()
        val name = normalize(entry.name)
        val words = name.split(' ')
    }

    companion object {
        private val wordSeparator = Regex("[^\\p{L}\\p{N}]+")
        private val aliases = mapOf(
            "junction" to "jn",
            "express" to "exp",
            "shramjivi" to "shramjeevi"
        )

        private fun normalize(text: String): String =
            text.lowercase().split(wordSeparator).filter { it.isNotEmpty() }
                .joinToString(" ") { aliases[it] ?: it }

        fun read(reader: BufferedReader): RailwayDirectory = RailwayDirectory(
            reader.lineSequence().mapNotNull { line ->
                val delimiter = line.indexOf('\t')
                if (delimiter <= 0 || delimiter == line.lastIndex) {
                    null
                } else {
                    RailwayEntry(line.substring(0, delimiter), line.substring(delimiter + 1))
                }
            }.toList()
        )
    }
}
