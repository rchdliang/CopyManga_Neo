@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.rchdliang.copymanga_neo.data.backup

import kotlinx.cinterop.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.CoreCrypto.*
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault
import platform.posix.size_tVar

private fun randomBytes() = ByteArray(16).also { bytes -> bytes.usePinned {
    check(SecRandomCopyBytes(kSecRandomDefault, bytes.size.toULong(), it.addressOf(0)) == 0)
} }
private fun keys(password: String, salt: ByteArray): ByteArray = memScoped {
    val secret = password.encodeToByteArray()
    require(secret.isNotEmpty())
    try {
        ByteArray(64).also { key -> key.usePinned { out -> secret.usePinned { pass -> salt.usePinned { s ->
            check(CCKeyDerivationPBKDF(kCCPBKDF2, pass.addressOf(0), secret.size.toULong(), s.addressOf(0).reinterpret(),
                salt.size.toULong(), kCCPRFHmacAlgSHA256, backupKdfRounds.toUInt(), out.addressOf(0).reinterpret(), 64u) == 0)
        } } } }
    } finally { secret.fill(0) }
}
private fun mac(key: ByteArray, data: ByteArray) = ByteArray(32).also { bytes ->
    key.usePinned { k -> data.usePinned { input -> bytes.usePinned { out ->
        CCHmac(kCCHmacAlgSHA256, k.addressOf(32), 32u, input.addressOf(0), data.size.toULong(), out.addressOf(0))
    } } }
}
private fun crypt(encrypt: Boolean, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray = memScoped {
    val output = ByteArray(data.size + 16)
    val count = alloc<size_tVar>()
    key.usePinned { k -> iv.usePinned { v -> data.usePinned { input -> output.usePinned { out ->
        check(CCCrypt(if (encrypt) kCCEncrypt else kCCDecrypt, kCCAlgorithmAES, kCCOptionPKCS7Padding,
            k.addressOf(0), 32u, v.addressOf(0), input.addressOf(0), data.size.toULong(),
            out.addressOf(0), output.size.toULong(), count.ptr) == kCCSuccess)
    } } } }
    output.copyOf(count.value.toInt())
}
internal actual suspend fun sealSessions(clear: ByteArray, password: String): ByteArray = withContext(Dispatchers.Default) {
    val salt = randomBytes(); val iv = randomBytes(); val key = keys(password, salt)
    try {
        val data = byteArrayOf(1) + salt + iv + crypt(true, key, iv, clear)
        data + mac(key, data)
    } finally { key.fill(0) }
}
internal actual suspend fun openSessions(sealed: ByteArray, password: String): ByteArray = withContext(Dispatchers.Default) {
    checkSessionCiphertext(sealed)
    val key = keys(password, sealed.copyOfRange(1, 17))
    try {
        val end = sealed.size - 32
        checkSessionMac(mac(key, sealed.copyOfRange(0, end)), sealed.copyOfRange(end, sealed.size))
        crypt(false, key, sealed.copyOfRange(17, 33), sealed.copyOfRange(33, end))
    } finally { key.fill(0) }
}
