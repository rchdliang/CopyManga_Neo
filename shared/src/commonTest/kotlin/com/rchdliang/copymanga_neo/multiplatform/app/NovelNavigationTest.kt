package com.rchdliang.copymanga_neo.multiplatform.app

import com.rchdliang.copymanga_neo.domain.model.LocalReadingRecord
import com.rchdliang.copymanga_neo.domain.model.NovelTag
import com.rchdliang.copymanga_neo.multiplatform.ui.novel.NovelEntry
import kotlin.test.*

class NovelNavigationTest {
    private val record = LocalReadingRecord("guest", "novel", "book", "volume", "第一卷", line = 7, character = 2)

    @Test fun historyShelfAndDiscoveryOpenDistinctDestinationsInOneStep() {
        val visits = mutableListOf<AppRoute>()
        val nav = object : AppNavigation {
            override val tab = MainTab.PROFILE
            override fun open(route: AppRoute) { visits += route }
            override fun back() = false
            override fun select(tab: MainTab) = Unit
        }
        nav.novel(resume = record)
        assertEquals(NovelEntry.Reader("book", "volume", record), visits.single().novelEntry())
        nav.novel("book")
        nav.novel()
        assertEquals(listOf(NovelReaderRoute, NovelDetailRoute, NovelDiscoveryRoute), visits.map { it.destination })
        assertEquals(NovelEntry.Detail("book"), visits[1].novelEntry())
        assertEquals(NovelEntry.Discovery(), visits[2].novelEntry())
    }

    @Test fun filterParametersAndLegacyVisitIdsSurviveRestoration() {
        val discoveries = listOf(NovelEntry.Discovery("datetime_updated", authorName = "作者"),
            NovelEntry.Discovery(tag = NovelTag("校园", "school")))
        discoveries.forEach { assertEquals(it, it.toAppRoute().novelEntry()) }
        val old = listOf(AppRoute("novel", path = "book"), AppRoute("novel", resume = record))
        val restored = NavHostNavigation(SavedNavigation(MainTab.PROFILE, old)).snapshot().stack
        assertEquals(old.map { it.id }, restored.map { it.id })
        assertEquals(listOf(NovelEntry.Detail("book"), NovelEntry.Reader("book", "volume", record)),
            restored.map { it.novelEntry() })
    }
}
