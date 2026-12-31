package com.rchdliang.copymanga_neo.data.local.portable

private const val WEB_DEVICE_LENGTH = 20
private const val WEB_DEVICE_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

internal expect fun webDeviceRandomBytes(size: Int): ByteArray

internal const val WEB_DEVICE_ERROR = "请输入 20 位数字或大写字母，不含 I、L、O、U"

internal fun isValidWebDeviceId(value: String): Boolean =
    value.length == WEB_DEVICE_LENGTH && value.all { it in WEB_DEVICE_ALPHABET }

internal fun generateWebDeviceId(): String = buildString(WEB_DEVICE_LENGTH) {
    for (byte in webDeviceRandomBytes(WEB_DEVICE_LENGTH)) {
        append(WEB_DEVICE_ALPHABET[(byte.toInt() and 0xff) % WEB_DEVICE_ALPHABET.length])
    }
}
