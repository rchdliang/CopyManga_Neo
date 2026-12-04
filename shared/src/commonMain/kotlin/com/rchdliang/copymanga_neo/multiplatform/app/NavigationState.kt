package com.rchdliang.copymanga_neo.multiplatform.app

import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.model.NovelTag
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.NovelDefaultOrder
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.NovelEntry
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid
import io.ktor.http.parseQueryString

@Serializable
enum class MainTab(val title: String) { HOME("首页"), DOWNLOADS("下载"), FAVORITES("书架"), PROFILE("我的") }
@Serializable
data class AppRoute(
    val destination: String,
    val id: String = Uuid.random().toString(),
    val path: String = "",
    val chapter: String = "",
    val chapterName: String = "",
    val group: String = "default",
    val page: Int = -1,
    val fraction: Double = 0.0,
    val arguments: Map<String, String> = emptyMap(),
    val resume: LocalReadingRecord? = null
)

/** Screen callbacks independent of the stack implementation. */
interface AppNavigation {
    val tab: MainTab
    fun open(route: AppRoute)
    fun back(): Boolean
    fun select(tab: MainTab)
    fun explore(sectionAndQuery: String) = open(AppRoute("explore", arguments = exploreArguments(sectionAndQuery)))
    fun comic(path: String) = open(AppRoute("detail", path = path))
    fun novel(path: String? = null, resume: LocalReadingRecord? = null) = open(when {
        resume != null -> NovelEntry.Reader(resume.path, resume.chapter, resume).toAppRoute()
        !path.isNullOrBlank() -> NovelEntry.Detail(path).toAppRoute()
        else -> NovelEntry.Discovery().toAppRoute()
    })
    fun reader(path: String, chapter: String, name: String, group: String, page: Int = -1, fraction: Double = 0.0) =
        open(AppRoute("reader", path = path, chapter = chapter, chapterName = name, group = group, page = page, fraction = fraction))
}

internal const val NovelDiscoveryRoute = "novel-discovery"
internal const val NovelDetailRoute = "novel-detail"
internal const val NovelReaderRoute = "novel-reader"

internal fun NovelEntry.toAppRoute(): AppRoute = when (this) {
    is NovelEntry.Discovery -> AppRoute(NovelDiscoveryRoute, arguments = buildMap {
        put("ordering", ordering)
        if (authorName.isNotEmpty()) put("authorName", authorName)
        tag?.let {
            put("themePath", it.path)
            put("themeName", it.name)
            it.count?.let { count -> put("themeCount", count.toString()) }
        }
    })
    is NovelEntry.Detail -> AppRoute(NovelDetailRoute, path = path, arguments = mapOf("ordering" to ordering))
    is NovelEntry.Reader -> AppRoute(NovelReaderRoute, path = path, chapter = volumeId, resume = record)
}

internal fun AppRoute.novelEntry(): NovelEntry = when (destination) {
    NovelDiscoveryRoute -> NovelEntry.Discovery(arguments["ordering"] ?: NovelDefaultOrder, arguments["authorName"].orEmpty(),
        arguments["themePath"]?.let { NovelTag(arguments["themeName"].orEmpty(), it, arguments["themeCount"]?.toIntOrNull()) })
    NovelDetailRoute -> NovelEntry.Detail(path, arguments["ordering"] ?: NovelDefaultOrder)
    NovelReaderRoute -> NovelEntry.Reader(path, chapter, resume)
    else -> error("Unknown novel destination: $destination")
}

internal fun AppRoute.restoreNovelRoute(): AppRoute {
    if (destination != "novel") return this
    return when {
        resume != null -> copy(destination = NovelReaderRoute, path = resume.path, chapter = resume.chapter)
        path.isNotBlank() -> copy(destination = NovelDetailRoute)
        else -> copy(destination = NovelDiscoveryRoute)
    }
}

internal val AppRoute.isReaderDestination: Boolean
    get() = destination == "reader" || destination == NovelReaderRoute

/** Home rank links already carry audience/period; keep them separate from the section identifier. */
internal fun exploreArguments(sectionAndQuery: String): Map<String, String> = buildMap {
    put("section", sectionAndQuery.substringBefore('?'))
    val query = sectionAndQuery.substringAfter('?', "")
    parseQueryString(query).entries().forEach { (name, values) ->
        if (name != "section" && values.isNotEmpty()) put(name, values.last())
    }
}
