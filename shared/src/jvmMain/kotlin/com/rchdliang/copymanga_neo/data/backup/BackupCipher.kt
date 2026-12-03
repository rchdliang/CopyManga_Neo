@file:JvmName("JvmBackupCipher")
package com.rchdliang.copymanga_neo.data.backup

import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun keys(password: String, salt: ByteArray): ByteArray {
    val spec = PBEKeySpec(password.toCharArray(), salt, backupKdfRounds, 512)
    return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
    finally { spec.clearPassword() }
}
private fun mac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run {
    init(SecretKeySpec(key, 32, 32, "HmacSHA256")); doFinal(data)
}
private fun crypt(mode: Int, key: ByteArray, iv: ByteArray, data: ByteArray) = Cipher.getInstance("AES/CBC/PKCS5Padding").run {
    init(mode, SecretKeySpec(key, 0, 32, "AES"), IvParameterSpec(iv)); doFinal(data)
}
internal actual suspend fun sealSessions(clear: ByteArray, password: String): ByteArray = withContext(Dispatchers.Default) {
    val random = SecureRandom()
    val salt = ByteArray(16).also(random::nextBytes)
    val iv = ByteArray(16).also(random::nextBytes)
    val key = keys(password, salt)
    try {
        val data = byteArrayOf(1) + salt + iv + crypt(Cipher.ENCRYPT_MODE, key, iv, clear)
        data + mac(key, data)
    } finally { key.fill(0) }
}
internal actual suspend fun openSessions(sealed: ByteArray, password: String): ByteArray = withContext(Dispatchers.Default) {
    checkSessionCiphertext(sealed)
    val key = keys(password, sealed.copyOfRange(1, 17))
    try {
        val end = sealed.size - 32
        checkSessionMac(mac(key, sealed.copyOfRange(0, end)), sealed.copyOfRange(end, sealed.size))
        crypt(Cipher.DECRYPT_MODE, key, sealed.copyOfRange(17, 33), sealed.copyOfRange(33, end))
    } finally { key.fill(0) }
}
