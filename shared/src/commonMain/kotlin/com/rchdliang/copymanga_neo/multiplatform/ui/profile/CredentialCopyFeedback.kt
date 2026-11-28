package com.rchdliang.copymanga_neo.multiplatform.ui.profile

import com.rchdliang.copymanga_neo.domain.model.UserActionCancelled
import com.rchdliang.copymanga_neo.domain.platform.ClipboardAccessException

internal fun credentialCopyFeedback(result: Result<Unit>): String? = result.fold(
    onSuccess = { "登录凭据已复制到剪切板" },
    onFailure = {
        when (it) {
            is UserActionCancelled -> null
            is ClipboardAccessException -> it.userMessage
            else -> "无法写入剪切板"
        }
    }
)
