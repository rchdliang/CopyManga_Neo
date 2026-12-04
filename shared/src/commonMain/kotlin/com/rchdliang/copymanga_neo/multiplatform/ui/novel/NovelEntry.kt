package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.model.NovelTag

internal const val NovelDefaultOrder = "-datetime_updated"

internal sealed interface NovelEntry {
    data class Discovery(val ordering: String = NovelDefaultOrder, val authorName: String = "", val tag: NovelTag? = null) : NovelEntry
    data class Detail(val path: String, val ordering: String = NovelDefaultOrder) : NovelEntry
    data class Reader(val path: String, val volumeId: String, val record: LocalReadingRecord? = null) : NovelEntry
}
