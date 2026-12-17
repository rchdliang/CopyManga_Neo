package com.rchdliang.copymanga_neo.multiplatform.app

import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.model.DownloadTaskStatus.*
import kotlin.test.*

class IosDownloadStateTest {
    private val comic = DownloadProgressInfo(
        "path", "漫画", null, 1, 4, 0.375f, 2, "第二章", 0.5f, DOWNLOADING,
        taskId = "comic-id", speedBytesPerSecond = 2048L
    )
    private val novel = comic.copy(
        taskId = "novel-id", kind = DownloadKind.NOVEL, owner = "member", mode = RequestMode.WEB,
        taskKey = novelDownloadKey("path"), status = WAITING
    )

    @Test fun recoverOnlySavedTasksWithMatchingIdentity() {
        val paused = novel.copy(status = PAUSED)
        val session = LocalReadingSession(RequestMode.WEB, "member", 12)
        val ids = setOf(paused.taskId)
        assertTrue(paused.canRecover(ids, session))
        assertFalse(paused.canRecover(emptySet(), session))
        assertFalse(paused.canRecover(ids, session.copy(owner = "other")))
        assertFalse(paused.canRecover(ids, session.copy(mode = RequestMode.OFFICIAL_APP)))
        assertFalse(paused.canRecover(ids, null))
        assertFalse(paused.copy(status = PAUSED_BY_RISK).canRecover(ids, session))
        assertTrue(comic.copy(status = PAUSED).canRecover(setOf(comic.taskId), null))
    }

    @Test fun progressUsesActiveBookAndIgnoresPausedAndCompletedTasks() {
        val done = comic.copy(status = COMPLETED, taskId = "done")
        val paused = comic.copy(status = PAUSED, taskId = "paused")
        val state = IosDownloadState(listOf(novel, done, paused, comic), comic.taskId, false)
        assertEquals(listOf(novel, comic), state.pending)
        assertEquals(comic, state.current)
        assertEquals(37, state.percent)
        assertEquals("37% · 1/4 章 · 2 KiB/s · 另有 1 部", state.detail)
        assertEquals(setOf("done"), state.results.keys)
        assertTrue("卷" in IosDownloadState(listOf(novel), null, false).detail)
    }

    @Test fun networkWaitRemainsRecoverableButWifiRestrictionDoesNotRun() {
        val waiting = comic.copy(status = WAITING_FOR_WIFI)
        assertEquals(waiting, IosDownloadState(listOf(waiting), null, false).current)
        assertNull(IosDownloadState(listOf(waiting, novel), null, true).current)
    }

    @Test fun transientChapterFailureDoesNotEndBackgroundWork() {
        val error = comic.copy(status = ERROR)
        val risk = novel.copy(status = PAUSED_BY_RISK)
        val processing = IosDownloadState(listOf(error, risk), comic.taskId, false)
        assertEquals(error, processing.current)
        assertEquals(setOf(risk.taskId), processing.results.keys)
        val idle = IosDownloadState(listOf(error, risk), null, false)
        assertNull(idle.current)
        assertEquals(setOf(error.taskId, risk.taskId), idle.results.keys)
    }

    @Test fun finalSuccessfulChapterDoesNotHideAnEarlierFailure() {
        val chapter = ChapterInfo(1, "chapter", 1, 1, null, "第一章", "id", "path",
            null, "default", 0, null, null, null, null)
        val book = ComicDownloadTask("path", "漫画", null, listOf(
            ChapterDownloadItem(chapter, ChapterDownloadStatus.ERROR),
            ChapterDownloadItem(chapter.copy(uuid = "second"), ChapterDownloadStatus.DOWNLOADED)
        ), "作者", "连载", null, null, taskId = comic.taskId)
        val state = IosDownloadState(listOf(comic), null, false, listOf(book))
        assertNull(state.current)
        assertEquals(ERROR, state.results.getValue(comic.taskId).status)
        assertEquals("1 项下载失败", state.results.getValue(comic.taskId).statusText)
    }
}
