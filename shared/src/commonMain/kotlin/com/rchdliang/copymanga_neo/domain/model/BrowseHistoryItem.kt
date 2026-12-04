package com.rchdliang.copymanga_neo.domain.model

enum class BrowseHistoryKind(val resource: String, val label: String) {
    COMIC("comics", "漫画"), NOVEL("books", "小说")
}

/** 外层记录用户读到的位置，作品信息记录最新章节或分卷。 */
@kotlinx.serialization.Serializable
data class BrowseHistoryItem(
    val id: Long?,
    val name: String,
    val pathWord: String,
    val cover: String?,
    val authors: List<Author>,
    val lastReadChapterId: String?,
    val lastReadChapterName: String?,
    val latestChapterId: String?,
    val latestChapterName: String?
) {
    val key: String get() = if (id == null) "novel:$pathWord" else "comic:$id"
}

@kotlinx.serialization.Serializable
data class BrowseHistoryPage(
    val items: List<BrowseHistoryItem>,
    val nextOffset: Int?,
    val total: Int? = null
)
