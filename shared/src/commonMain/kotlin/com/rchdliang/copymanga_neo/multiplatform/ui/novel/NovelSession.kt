package com.rchdliang.copymanga_neo.multiplatform.ui.novel

import com.rchdliang.copymanga_neo.domain.model.LocalReadingSession
import com.rchdliang.copymanga_neo.domain.repository.ReadingSessionRepository
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

internal suspend fun ReadingSessionRepository.observeNovelSession(onSession: suspend (LocalReadingSession?) -> Unit) {
    awaitReady()
    combine(cacheReadyFlow, sessionChanges) { ready, _ -> if (ready) getReadingSessionSync() else null }
        .distinctUntilChanged()
        .collectLatest(onSession)
}
