package com.rchdliang.copymanga_neo.data.backup

import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.test.*

class BackupCipherTest {
    @Test fun portablePasswordAndAuthenticatedCiphertextMatchTheIndependentReference() = runTest {
        val password = "测试·Päss🔒"
        val plain = "会话备份向量".encodeToByteArray()
        // Independent Node/OpenSSL vector. Salt 00..0f, IV ff..f0.
        val reference = Base64.decode("AQABAgMEBQYHCAkKCwwNDg///v38+/r5+Pf29fTz8vHwW3rg4g3Hwlmrq0t0IjNS1PZeA+LQe3mRGJlu42REhouQ2cXaWFi1epYX5GGsj/ku+pZUy1USAS7Qhop+RbZjgw==")
        assertContentEquals(plain, openSessions(reference, password))
        assertContentEquals(plain, openSessions(sealSessions(plain, password), password))
        assertFails { openSessions(reference.copyOf().also { it[35] = (it[35].toInt() xor 1).toByte() }, password) }
    }
}
