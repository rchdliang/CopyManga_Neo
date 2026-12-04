package com.rchdliang.copymanga_neo.data.download.portable

import com.rchdliang.copymanga_neo.data.storage.CacheStorage
import com.rchdliang.copymanga_neo.domain.model.DownloadedChapterComments
import kotlinx.serialization.json.Json

internal val chapterCommentsFilePattern = Regex("downloads/[0-9a-f]{64}/[0-9a-f]{64}/comments[.]json")

internal fun DownloadedChapterRecord.commentsPath(): String =
    downloadChapterPrefix(comicPathWord, uuid) + "comments.json"

internal fun DownloadedChapterComments.fileBytes(): ByteArray =
    Json.encodeToString(DownloadedChapterComments.serializer(), this).encodeToByteArray()

internal suspend fun CacheStorage.readChapterComments(chapter: DownloadedChapterRecord): DownloadedChapterComments? =
    read(chapter.commentsPath(), Int.MAX_VALUE)?.let {
        Json.decodeFromString(DownloadedChapterComments.serializer(), it.decodeToString(throwOnInvalidSequence = true))
    }
