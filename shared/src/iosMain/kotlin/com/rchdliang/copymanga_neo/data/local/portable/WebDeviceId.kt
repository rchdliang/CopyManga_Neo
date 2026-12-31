@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.rchdliang.copymanga_neo.data.local.portable

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault

internal actual fun webDeviceRandomBytes(size: Int): ByteArray = ByteArray(size).also { bytes ->
    bytes.usePinned {
        check(SecRandomCopyBytes(kSecRandomDefault, size.toULong(), it.addressOf(0)) == 0)
    }
}
