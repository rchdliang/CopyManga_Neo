package com.rchdliang.copymanga_neo.domain.model

/** 漫画专题摘要。 */
@kotlinx.serialization.Serializable
data class ComicTopic(
    val pathWord: String,
    val title: String,
    val cover: String?,
    val brief: String?
) {
    val fullResolutionCover: String?
        get() = cover?.let(::fullResolutionCoverUrl)
}

private val coverThumbnailSuffix = Regex(
    "(\\.(?:jpg|jpeg|png|webp))\\.\\d+x\\d+\\.(?:jpg|jpeg|png|webp)$", RegexOption.IGNORE_CASE
)

/** 仅移除文件名末尾的缩略图尺寸，原图扩展名、查询参数和片段保持原样。 */
internal fun fullResolutionCoverUrl(url: String): String {
    val path = url.substringBefore('?').substringBefore('#')
    return path.replace(coverThumbnailSuffix, "$1") + url.substring(path.length)
}

/** 专题分页。 */
@kotlinx.serialization.Serializable
data class ComicTopicPage(
    val topics: List<ComicTopic>,
    val nextOffset: Int?
)

/** 服务端筛选项。 */
@kotlinx.serialization.Serializable
data class ComicFilterOption(val name: String, val pathWord: String, val count: Int? = null) {
    val enabled: Boolean get() = count != 0
    val label: String get() = count?.let { "$name ($it)" } ?: name
}

@kotlinx.serialization.Serializable
data class ComicFilterOptions(
    val themes: List<ComicFilterOption>,
    val tops: List<ComicFilterOption>,
    val orderings: List<ComicFilterOption>
)
