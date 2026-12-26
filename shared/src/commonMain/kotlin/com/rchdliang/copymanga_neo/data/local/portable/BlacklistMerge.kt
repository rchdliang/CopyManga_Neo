package com.rchdliang.copymanga_neo.data.local.portable

internal fun BlockedTheme.syncKey() = path?.trim()?.takeIf { it.isNotEmpty() }?.let { "path:$it" }
    ?: "name:${name.trim()}"

private fun BlacklistDocument.entries() = buildMap {
    themes.forEach { put(it.syncKey(), it) }
    comics.forEach { (path, title) -> put("comic:$path", title) }
    novels.forEach { (path, title) -> put("novel:$path", title) }
}

// Older local files have no counters. An existing entry starts at 1. A retained
// counter without a value records removal, including across first contact with a stale device.
internal fun BlacklistDocument.recordChanges(next: BlacklistDocument): BlacklistDocument {
    val before = entries()
    val after = next.entries()
    val counters = versions.toMutableMap()
    for (key in before.keys + after.keys) {
        if (before[key] != after[key]) {
            counters[key] = (versions[key] ?: if (key in before) 1L else 0L) + 1
        }
    }
    return next.copy(versions = counters)
}

internal fun mergeBlacklists(local: BlacklistDocument, remote: BlacklistDocument): BlacklistDocument {
    val counters = mutableMapOf<String, Long>()
    fun <T : Any> merge(a: Map<String, T>, b: Map<String, T>, id: (String) -> String): Map<String, T> = buildMap {
        for (key in a.keys + b.keys) {
            val name = id(key)
            val left = a[key]
            val right = b[key]
            val l = local.versions[name] ?: if (left == null) 0L else 1L
            val r = remote.versions[name] ?: if (right == null) 0L else 1L
            // At equal revisions removal wins. Resolve differing titles consistently.
            val winner = when {
                l > r -> left
                r > l -> right
                left == null || right == null -> null
                left.toString() >= right.toString() -> left
                else -> right
            }
            if (winner != null) put(key, winner)
        }
    }
    for (key in local.versions.keys + remote.versions.keys) {
        counters[key] = maxOf(local.versions[key] ?: 0L, remote.versions[key] ?: 0L)
    }
    return BlacklistDocument(
        versions = counters,
        themes = merge(local.themes.associateBy { it.syncKey() }, remote.themes.associateBy { it.syncKey() }) { it }.values.toList(),
        comics = merge(local.comics, remote.comics) { "comic:$it" },
        novels = merge(local.novels, remote.novels) { "novel:$it" }
    )
}
