package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import androidx.lifecycle.SavedStateHandle
import com.rchdliang.copymanga_neo.domain.repository.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class ErrorLogViewModelTest {
    @BeforeTest fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun cleanup() { Dispatchers.resetMain() }

    private class Repository : ErrorLogRepository {
        override val state = MutableStateFlow(ErrorLogState(bytes = 12))
        var exports = 0
        var clears = 0
        override suspend fun refresh() {}
        override suspend fun clear(): Result<Unit> { clears++; return Result.success(Unit) }
        override suspend fun export(): Result<ByteArray> { exports++; return Result.success("saved crash".encodeToByteArray()) }
    }
    private class Platform : ProfilePlatform {
        var sharedName: String? = null
        var sharedContent: String? = null
        var shareFails = false
        var userCancelled = false
        var cancel = false
        override suspend fun shareLogFile(name: String, mimeType: String, bytes: ByteArray): Result<Unit> {
            assertTrue(name.startsWith("CopyManga-errors-"))
            if (cancel) throw CancellationException()
            if (userCancelled) return Result.failure(com.rchdliang.copymanga_neo.domain.model.UserActionCancelled())
            return if (shareFails) Result.failure(IllegalStateException("share-failed")) else {
                sharedName = name
                sharedContent = bytes.decodeToString()
                Result.success(Unit)
            }
        }
        override suspend fun createDocument(name: String, mimeType: String): Result<String?> = error("unused")
        override suspend fun writeDocument(reference: String, bytes: ByteArray): Result<Unit> = error("unused")
        override suspend fun readClipboardText(): Result<String?> = error("unused")
        override suspend fun copySensitiveText(label: String, text: String): Result<Unit> = error("unused")
        override suspend fun openDocument(mimeTypes: List<String>): Result<String?> = error("unused")
        override suspend fun readDocument(reference: String, maxBytes: Int): Result<ByteArray> = error("unused")
        override suspend fun <T> readBackup(reference: String, consume: suspend (BackupInput) -> T): T = error("unused")
        override suspend fun writeBackup(reference: String, produce: suspend (suspend (ByteArray) -> Unit) -> Unit): Unit = error("unused")
        override suspend fun exportNetworkLog(reference: String, repository: NetworkLogRepository): Result<Unit> = error("unused")
        override suspend fun pickAvatarJpeg(): Result<ByteArray?> = error("unused")
        override suspend fun openNotificationSettings(): Result<Unit> = error("unused")
    }

    @Test fun exportSharesExistingLogsDirectly() {
        val repository = Repository()
        val platform = Platform()
        val model = ErrorLogViewModel(repository, platform)
        model.chooseExport()
        assertEquals("saved crash", platform.sharedContent)
        assertEquals(1, repository.exports)
        assertNull(model.message.value)
        assertFalse(model.busy.value)
    }
    @Test fun dismissingShareSheetDoesNotReportError() {
        val repository = Repository()
        val platform = Platform().apply { userCancelled = true }
        val saved = SavedStateHandle()
        val model = ErrorLogViewModel(repository, platform, saved)
        model.chooseExport()
        assertEquals(1, repository.exports)
        assertNull(model.message.value)
        assertNull(saved.get<String>("pending_error_export"))
        assertFalse(model.busy.value)
    }
    @Test fun failedShareDoesNotClearLogsAndShowsMessage() {
        val repository = Repository()
        val model = ErrorLogViewModel(repository, Platform().apply { shareFails = true })
        model.chooseExport()
        assertEquals("分享日志失败，请重试", model.message.value)
        assertEquals(0, repository.clears)
        assertFalse(model.busy.value)
    }
    @Test fun cancellationClearsBusyAndPendingExport() {
        val saved = SavedStateHandle()
        val model = ErrorLogViewModel(Repository(), Platform().apply { cancel = true }, saved)
        model.chooseExport()
        assertFalse(model.busy.value)
        assertNull(saved.get<String>("pending_error_export"))
        assertNull(model.message.value)
    }
}
