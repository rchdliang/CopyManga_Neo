package com.rchdliang.copymanga_neo.domain.reading

/** 保持持久化键的 UTF-16 长度前缀，以及清除时间戳的严格边界。 */
object ReadingMergePolicy {
    fun key(vararg parts: String): String = buildString {
        parts.forEach { append(it.length).append(':').append(it) }
    }

    fun canUseCoarse(
        owner: String, kind: String, path: String,
        sortedDeletedChapters: List<String>, deletedBooks: Map<String, Long>
    ): Boolean {
        val bookKey = key(owner, kind, path)
        if (bookKey in deletedBooks) return false
        // Earlier clears persisted chapter keys only. Chapters of one book form a contiguous prefix.
        val match = sortedDeletedChapters.binarySearch(bookKey)
        val first = if (match >= 0) match else -(match + 1)
        return sortedDeletedChapters.getOrNull(first)?.startsWith(bookKey) != true
    }

    fun accepts(incoming: Long, current: Long, deletion: Long): Boolean =
        incoming > deletion && incoming >= current

    fun survives(timestamp: Long, deletion: Long): Boolean = timestamp > deletion
}
