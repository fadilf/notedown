package com.notedown.ui

internal data class DraftChange(val start: Int, val end: Int, val replacement: String)

private val DraftTokens = Regex("""[\p{L}\p{M}\p{N}]+|\s+|[^\p{L}\p{M}\p{N}\s]""")

internal fun draftChanges(original: String, revised: String): List<DraftChange> {
    if (original == revised) return emptyList()
    val before = DraftTokens.findAll(original).map { it.value }.toList()
    val after = DraftTokens.findAll(revised).map { it.value }.toList()
    val leading = before.zip(after).takeWhile { (a, b) -> a == b }.size
    val limit = minOf(before.size, after.size) - leading
    var trailing = 0
    while (trailing < limit && before[before.lastIndex - trailing] == after[after.lastIndex - trailing]) trailing++
    val start = before.take(leading).sumOf { it.length }
    val removed = before.subList(leading, before.size - trailing)
    val added = after.subList(leading, after.size - trailing)
    // Bound the longest-common-subsequence table for large drafts.
    if (removed.isEmpty() || added.isEmpty() || (removed.size + 1L) * (added.size + 1L) > 1_000_000) {
        return listOf(DraftChange(start, start + removed.sumOf { it.length }, added.joinToString("")))
    }
    val matches = Array(removed.size + 1) { IntArray(added.size + 1) }
    for (i in removed.indices.reversed()) {
        for (j in added.indices.reversed()) {
            matches[i][j] = if (removed[i] == added[j]) matches[i + 1][j + 1] + 1
                else maxOf(matches[i + 1][j], matches[i][j + 1])
        }
    }
    var offset = start
    var i = 0
    var j = 0
    return buildList {
        while (i < removed.size || j < added.size) {
            if (i < removed.size && j < added.size && removed[i] == added[j]) {
                offset += removed[i++].length
                j++
                continue
            }
            val from = offset
            val replacement = StringBuilder()
            do {
                if (i < removed.size && (j == added.size || matches[i + 1][j] >= matches[i][j + 1])) {
                    offset += removed[i++].length
                } else {
                    replacement.append(added[j++])
                }
            } while ((i < removed.size || j < added.size) &&
                !(i < removed.size && j < added.size && removed[i] == added[j]))
            add(DraftChange(from, offset, replacement.toString()))
        }
    }
}

internal fun applyDraftChanges(original: String, changes: List<DraftChange>): String = buildString {
    var offset = 0
    for (change in changes) {
        append(original, offset, change.start)
        append(change.replacement)
        offset = change.end
    }
    append(original, offset, original.length)
}
