package com.rchdliang.copymanga_neo.multiplatform.app

import androidx.lifecycle.viewModelScope
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.repository.*
import com.rchdliang.copymanga_neo.multiplatform.ui.favorites.FavoritesKind
import com.rchdliang.copymanga_neo.multiplatform.ui.favorites.FavoritesViewModel
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class ShelfMembershipTest {
    private class ListResponse {
        val calls = AtomicInteger()
        val present = MutableStateFlow(true)
        val nextDelay = AtomicReference<CompletableDeferred<Unit>?>(null)
        val entered = CompletableDeferred<Unit>()
        val released = CompletableDeferred<Unit>()
        suspend fun containsBook(): Boolean {
            calls.incrementAndGet()
            val snapshot = present.value
            nextDelay.getAndSet(null)?.let {
                entered.complete(Unit)
                try { withContext(NonCancellable) { it.await() } } finally { released.complete(Unit) }
            }
            return snapshot
        }
    }

    private fun withShelf(test: suspend TestScope.(FavoritesViewModel, ListResponse, ListResponse) -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val root = Files.createTempDirectory("shelf-membership-")
        val graph = PortableAppGraph.create(services(root), backgroundScope)
        val r = graph.repositories
        val comics = ListResponse()
        val novels = ListResponse()
        val user = object : UserRepository by r.users { override fun isLoggedInSync() = true }
        val manga = object : MangaRepository by r.manga {
            override suspend fun getFavoriteComics(sort: FavoritesSort): Result<List<FavoriteItem>> =
                Result.success(if (comics.containsBook()) listOf(FavoriteItem(1, null, null, null,
                    FavoriteComic("comic", true, "Comic", "same-path", null, null, null, 0, null, null,
                        "new", "New", null))) else emptyList())
        }
        val shelf = object : NovelShelfRepository by r.novelShelf {
            override suspend fun list(offset: Int, sort: FavoritesSort): Result<NovelShelfPage> {
                val entries = if (novels.containsBook()) listOf(NovelShelfEntry(1, NovelBook("same-path", "Novel", "", emptyList()))) else emptyList()
                return Result.success(NovelShelfPage(entries, entries.size, 0, 20))
            }
        }
        val session = requireNotNull(r.sessions.getReadingSessionSync())
        val updated = listOf("comic", "novel").associate { kind ->
            val key = ShelfReadingKey(requireNotNull(session.owner), session.mode, kind, "same-path")
            key.id to ShelfReadingRecord(key, chapter = "old", caughtUpChapter = "old", latestChapterId = "new")
        }
        val reading = object : ShelfReadingRepository by r.shelfReading {
            override val snapshot = MutableStateFlow(ShelfReadingSnapshot(updated))
            override fun refresh(session: LocalReadingSession, kind: String, paths: Set<String>) {}
        }
        val model = FavoritesViewModel(manga, user, r.readingProgress, shelf, r.appSettings,
            r.localReading, r.sessions, reading)
        try {
            model.updatedCount.first { it == 2 }
            backgroundScope.launch { model.uiState.collect {} }
            model.uiState.first { it.updatedCount == 2 }
            runCurrent()
            test(model, comics, novels)
        } finally {
            model.viewModelScope.cancel()
            graph.shutdown()
            Dispatchers.resetMain()
            root.toFile().deleteRecursively()
        }
    }

    @Test fun confirmedChangesUpdateOnlyTheAffectedKindAndBadge() = withShelf { model, comics, novels ->
        novels.present.value = false
        model.onMembershipChanged(FavoritesKind.NOVEL, "same-path", added = false)
        val removed = model.uiState.first { it.novels.isEmpty() }
        assertEquals(1, removed.updatedCount)
        assertEquals(1, removed.favorites.size)
        assertEquals(1, novels.calls.get())
        assertEquals(1, comics.calls.get())
        novels.present.value = true
        model.onMembershipChanged(FavoritesKind.NOVEL, "same-path", added = true)
        model.uiState.first { it.updatedCount == 2 }
        assertEquals(2, novels.calls.get())
        assertEquals(1, comics.calls.get())
        comics.present.value = false
        model.onMembershipChanged(FavoritesKind.COMIC, "same-path", added = false)
        model.uiState.first { it.updatedCount == 1 && it.favorites.isEmpty() }
        comics.present.value = true
        model.onMembershipChanged(FavoritesKind.COMIC, "same-path", added = true)
        model.uiState.first { it.updatedCount == 2 }
        assertEquals(2, comics.calls.get())
        assertEquals(2, novels.calls.get())
    }

    @Test fun lateListsCannotResurrectRemovedMemberships() = withShelf { model, comics, novels ->
        val release = CompletableDeferred<Unit>()
        try {
            comics.nextDelay.set(release)
            novels.nextDelay.set(release)
            model.loadFavorites()
            model.selectKind(FavoritesKind.NOVEL)
            model.refreshSelectedShelf()
            comics.entered.await()
            novels.entered.await()
            comics.present.value = false
            novels.present.value = false
            model.onMembershipChanged(FavoritesKind.COMIC, "same-path", added = false)
            model.onMembershipChanged(FavoritesKind.NOVEL, "same-path", added = false)
            model.uiState.first { !it.isLoading && !it.novelsLoading && it.updatedCount == 0 }
        } finally { release.complete(Unit) }
        comics.released.await()
        novels.released.await()
        runCurrent()
        assertEquals(0, model.uiState.value.updatedCount)
        assertTrue(model.uiState.value.favorites.isEmpty() && model.uiState.value.novels.isEmpty())
    }
}
