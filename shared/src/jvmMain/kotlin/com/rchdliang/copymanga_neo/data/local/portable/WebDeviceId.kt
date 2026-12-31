@file:JvmName("JvmWebDeviceId")
package com.rchdliang.copymanga_neo.data.local.portable

import java.security.SecureRandom

internal actual fun webDeviceRandomBytes(size: Int): ByteArray =
    ByteArray(size).also { SecureRandom().nextBytes(it) }
