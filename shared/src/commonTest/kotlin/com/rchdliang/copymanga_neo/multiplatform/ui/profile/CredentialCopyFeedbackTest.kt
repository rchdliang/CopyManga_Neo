package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import com.rchdliang.copymanga_neo.domain.model.UserActionCancelled
import com.rchdliang.copymanga_neo.domain.platform.ClipboardAccessException
import com.rchdliang.copymanga_neo.domain.platform.ClipboardFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CredentialCopyFeedbackTest {
    @Test fun showsOnlyTheControlledClipboardReasonAndNumericWindowsCode() {
        val failure = ClipboardAccessException(ClipboardFailure.BUSY, 5, Exception("secret-token"))
        assertEquals("剪贴板正被其他应用占用，请稍后重试（Windows 错误 5）", credentialCopyFeedback(Result.failure(failure)))
        assertEquals(ClipboardFailure.PROTECTION.hint,
            credentialCopyFeedback(Result.failure(ClipboardAccessException(ClipboardFailure.PROTECTION, 0))))
    }

    @Test fun cancelledCopyDoesNotAnnounceCopiedOrError() {
        assertNull(credentialCopyFeedback(Result.failure(UserActionCancelled())))
        assertEquals("登录凭据已复制到剪切板", credentialCopyFeedback(Result.success(Unit)))
        assertEquals("无法写入剪切板", credentialCopyFeedback(Result.failure(Exception("secret"))))
    }
}
