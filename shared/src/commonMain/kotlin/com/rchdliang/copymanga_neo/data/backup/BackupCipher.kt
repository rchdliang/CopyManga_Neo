package com.rchdliang.copymanga_neo.data.backup

/** PBKDF2-HMAC-SHA256 derives independent AES-256 and MAC keys. Authentication covers the
 * version, salt, IV and ciphertext and is checked before CBC decryption on every host. */
internal const val backupKdfRounds = 600_000
internal expect suspend fun sealSessions(clear: ByteArray, password: String): ByteArray
internal expect suspend fun openSessions(sealed: ByteArray, password: String): ByteArray

internal fun checkSessionCiphertext(value: ByteArray) {
    require(value.size in 81..(1024 * 1024) && value[0] == 1.toByte() && (value.size - 65) % 16 == 0) {
        "登录状态密文无效"
    }
}

internal fun checkSessionMac(left: ByteArray, right: ByteArray) {
    var different = left.size xor right.size
    for (i in 0 until minOf(left.size, right.size)) different = different or (left[i].toInt() xor right[i].toInt())
    require(different == 0) { "备份密码错误或登录状态损坏" }
}
