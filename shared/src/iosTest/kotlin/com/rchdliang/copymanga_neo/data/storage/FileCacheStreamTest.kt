@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.rchdliang.copymanga_neo.data.storage

import kotlinx.coroutines.test.runTest
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FileCacheStreamTest {
    @Test fun chunksStayUnpublishedUntilCommitAndFailedWritesLeaveThePreviousFile() = runTest {
        val files = FileCacheStorage(NSTemporaryDirectory() + "/cache-stream-" + NSUUID().UUIDString)
        val path = "pages/001.jpg"
        val original = byteArrayOf(9)
        try {
            files.write(path, original)
            assertFailsWith<IllegalStateException> {
                files.writeStream(path, publish = { error("publication rejected") }) { emit -> emit(byteArrayOf(1, 2)) }
            }
            assertEquals(listOf(path), files.list("pages"))
            assertContentEquals(original, files.read(path, 4))
            files.writeStream(path, publish = { commit ->
                assertContentEquals(original, files.read(path, 4))
                commit()
            }) { emit ->
                emit(byteArrayOf(1, 2))
                emit(byteArrayOf(3, 4))
            }
            assertEquals(listOf(path), files.list("pages"))
            assertContentEquals(byteArrayOf(1, 2, 3, 4), files.read(path, 4))
        } finally {
            files.remove("")
        }
    }
}
