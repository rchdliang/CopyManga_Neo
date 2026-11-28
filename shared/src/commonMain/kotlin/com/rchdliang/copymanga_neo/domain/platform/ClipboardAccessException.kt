package com.rchdliang.copymanga_neo.domain.platform

internal enum class ClipboardFailure(val hint: String) {
    WINDOW_UNAVAILABLE("应用窗口尚未就绪，请重新打开窗口后再试"),
    BUSY("剪贴板正被其他应用占用，请稍后重试"),
    OPEN("无法打开 Windows 剪贴板"),
    PROTECTION("无法设置 Windows 剪贴板保护标记，未复制登录凭据"),
    MEMORY("无法准备 Windows 剪贴板内存"),
    EMPTY("无法取得 Windows 剪贴板所有权"),
    WRITE("Windows 剪贴板写入失败"),
    CLOSE("无法确认剪贴板已关闭，内容可能已复制"),
    COMPONENT_UNAVAILABLE("Windows 剪贴板组件不可用"),
}

internal class ClipboardAccessException(
    val failure: ClipboardFailure,
    val windowsError: Int? = null,
    cause: Throwable? = null,
) : IllegalStateException(failure.hint, cause) {
    val userMessage: String get() = windowsError?.takeIf { it != 0 }?.let {
        "${failure.hint}（Windows 错误 ${it.toUInt()}）"
    } ?: failure.hint
}
