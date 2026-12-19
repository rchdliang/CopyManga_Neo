package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.reading.ReadingMergePolicy

private fun <K, V : Any> mergeEntries(
    base: Map<K, V>, local: Map<K, V>, remote: Map<K, V>,
    conflict: (V, V) -> V
): Map<K, V> = buildMap {
    for (key in local.keys + remote.keys) {
        val left = local[key]
        val right = remote[key]
        val value = when {
            left == right || right == base[key] -> left
            left == base[key] -> right
            left == null || right == null -> null
            else -> conflict(left, right)
        }
        if (value != null) put(key, value)
    }
}

private fun latestTimes(a: Map<String, Long>, b: Map<String, Long>) =
    (a.keys + b.keys).associateWith { maxOf(a[it] ?: -1L, b[it] ?: -1L) }

/** WebDAV 载荷不携带可联网重建的展示元数据，仅同步 pathword/章节等核心标识与进度。 */
internal fun portableReadingRecord(record: LocalReadingRecord): LocalReadingRecord =
    if (record.title.isEmpty() && record.cover.isEmpty() && record.authors.isEmpty()) record
    else record.copy(title = "", cover = "", authors = "")

internal fun portableReadingSnapshot(snapshot: LocalReadingSnapshot): LocalReadingSnapshot = snapshot.copy(
    records = snapshot.records.map(::portableReadingRecord),
    bookmarks = snapshot.bookmarks.map(::portableReadingRecord)
)

internal fun restoreLocalReadingMetadata(current: LocalReadingSnapshot, merged: LocalReadingSnapshot): LocalReadingSnapshot {
    val titles = mutableMapOf<String, String>()
    val covers = mutableMapOf<String, String>()
    val authors = mutableMapOf<String, String>()
    fun collect(record: LocalReadingRecord) {
        val book = record.bookKey
        if (record.title.isNotBlank() && book !in titles) titles[book] = record.title
        if (record.cover.isNotBlank() && book !in covers) covers[book] = record.cover
        if (record.authors.isNotBlank() && book !in authors) authors[book] = record.authors
    }
    current.records.forEach(::collect)
    current.bookmarks.forEach(::collect)
    if (titles.isEmpty() && covers.isEmpty() && authors.isEmpty()) return merged
    fun enrich(record: LocalReadingRecord): LocalReadingRecord {
        val book = record.bookKey
        val title = record.title.ifBlank { titles[book].orEmpty() }
        val cover = record.cover.ifBlank { covers[book].orEmpty() }
        val author = record.authors.ifBlank { authors[book].orEmpty() }
        return if (title == record.title && cover == record.cover && author == record.authors) record
        else record.copy(title = title, cover = cover, authors = author)
    }
    return merged.copy(records = merged.records.map(::enrich), bookmarks = merged.bookmarks.map(::enrich))
}

/** 剥离可由在线目录重建的全量章节 UUID 列表；保留追平边界并标记待目录补齐。 */
internal fun portableShelfReadingSnapshot(snapshot: ShelfReadingSnapshot): ShelfReadingSnapshot = snapshot.copy(
    records = snapshot.records.mapValues { (_, record) ->
        record.copy(
            catalog = emptyList(),
            knownWhenCaughtUp = emptySet(),
            knownWhenAcknowledged = emptySet(),
            cloudCatchUpNeedsCatalog = record.caughtUpChapter != null
        )
    }
)

internal fun restoreLocalShelfCatalog(current: ShelfReadingSnapshot, merged: ShelfReadingSnapshot): ShelfReadingSnapshot =
    merged.copy(records = merged.records.mapValues { (id, record) ->
        val local = current.records[id]
        if (local != null && local.catalog.isNotEmpty() && local.caughtUpChapter == record.caughtUpChapter) {
            record.copy(
                catalog = local.catalog,
                knownWhenCaughtUp = local.knownWhenCaughtUp,
                knownWhenAcknowledged = local.knownWhenAcknowledged,
                cloudCatchUpNeedsCatalog = local.cloudCatchUpNeedsCatalog,
                latestChapterId = record.latestChapterId.ifBlank { local.latestChapterId },
                latestName = record.latestName.ifBlank { local.latestName }
            )
        } else record
    })

internal fun mergeWebDavReading(base: LocalReadingSnapshot, local: LocalReadingSnapshot, remote: LocalReadingSnapshot): LocalReadingSnapshot {
    val deleted = latestTimes(local.deleted, remote.deleted)
    val books = latestTimes(local.deletedBooks, remote.deletedBooks)
    val owners = latestTimes(local.clearedOwners, remote.clearedOwners)
    fun bookmarkKey(r: LocalReadingRecord) = listOf(r.key, r.page, r.section, r.line, r.character)
    val bookmarks = mergeEntries(base.bookmarks.associateBy(::bookmarkKey), local.bookmarks.associateBy(::bookmarkKey),
        remote.bookmarks.associateBy(::bookmarkKey)) { a, b -> if (a.updatedAt >= b.updatedAt) a else b }
    fun surviving(snapshot: LocalReadingSnapshot) = snapshot.records.filter {
        ReadingMergePolicy.survives(it.updatedAt, maxOf(deleted[it.key] ?: -1, books[it.bookKey] ?: -1, owners[it.owner] ?: -1))
    }.associateBy { it.key }
    val records = mergeEntries(surviving(base), surviving(local), surviving(remote)) { a, b ->
        val newest = when {
            a.cloudImported != b.cloudImported -> if (a.cloudImported) b else a
            a.updatedAt >= b.updatedAt -> a
            else -> b
        }
        newest.copy(completed = a.completed || b.completed)
    }
    return LocalReadingSnapshot(records.values.toList(), bookmarks.values.toList(), deleted, owners, books)
}

private data class AnnotationSelection(val owner: String, val path: String, val volume: String, val range: NovelTextRange)
private val annotationOrder = compareBy<NovelAnnotation>({ it.updatedAt }, { it.id }, { it.mode }, { it.note }, { it.style })
private fun List<NovelAnnotation>.bySelection() = groupingBy { AnnotationSelection(it.owner, it.path, it.volume, it.range) }
    .reduce { _, a, b -> maxOf(a, b, annotationOrder) }

internal fun List<NovelAnnotation>.uniqueSelections() = bySelection().values.toList()

internal fun mergeWebDavAnnotations(base: List<NovelAnnotation>, local: List<NovelAnnotation>, remote: List<NovelAnnotation>) =
    mergeEntries(base.bySelection(), local.bySelection(), remote.bySelection()) { a, b -> maxOf(a, b, annotationOrder) }.values.toList()

internal fun mergeWebDavProgress(base: ProgressDocument, local: ProgressDocument, remote: ProgressDocument): ProgressDocument {
    val cleared = latestTimes(local.cleared, remote.cleared)
    val owners = (local.owners.keys + remote.owners.keys).associateWith { owner ->
        fun surviving(data: ProgressDocument) = data.owners[owner].orEmpty().filterValues { it.version > (cleared[owner] ?: -1) }
        mergeEntries(surviving(base), surviving(local), surviving(remote)) {
            a, b -> if (a.version >= b.version) a else b
        }
    }
    return ProgressDocument(owners, cleared)
}

internal fun mergeWebDavShelf(base: ShelfReadingSnapshot, local: ShelfReadingSnapshot, remote: ShelfReadingSnapshot): ShelfReadingSnapshot {
    fun byBook(data: ShelfReadingSnapshot) = data.records.values.groupBy { it.key.bookKey }.mapValues { (_, group) -> group.maxBy { it.readAt } }
    val records = mergeEntries(byBook(base), byBook(local), byBook(remote)) { a, b -> if (a.readAt >= b.readAt) a else b }
    return ShelfReadingSnapshot(records.values.associateBy { it.key.id })
}

/** An offline reader may have finished a volume after a peer cleared history, before learning
 * that cutoff. Only its surviving, precise chapter position can renew that shelf evidence. */
internal inline fun ShelfReadingRecord.afterHistoryCutoff(cutoff: Long, preciseTime: () -> Long?): ShelfReadingRecord? = when {
    historyCutoff >= cutoff -> this
    readAt > cutoff && (preciseTime() ?: -1L) > cutoff -> copy(historyCutoff = cutoff)
    else -> null
}
