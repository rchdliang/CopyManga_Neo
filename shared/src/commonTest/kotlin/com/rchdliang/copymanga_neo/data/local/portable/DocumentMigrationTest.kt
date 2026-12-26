package com.rchdliang.copymanga_neo.data.local.portable

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import kotlin.test.*

class DocumentMigrationTest {
    @Serializable
    private data class Value(val name: String = "", val count: Int = 0)
    private class Disk : DocumentStorage {
        val files = mutableMapOf<String, String>()
        var failing: String? = null
        var failBackup = false
        override suspend fun read(key: String) = files[key]
        override suspend fun write(key: String, value: String) {
            check(key != failing && !(failBackup && ".before-clean-" in key)) { "disk full" }
            files[key] = value
        }

        override suspend fun remove(key: String) {
            files.remove(key)
        }
    }

    private fun envelope(version: Int, payload: String) =
        DocumentEnvelope.encode(
            "copymanga.document/sample",
            version,
            Json.parseToJsonElement(payload)
        )

    @Test
    fun futureVersionAndUnknownFieldsAreNeverOverwritten() = runTest {
        for (raw in listOf(
            envelope(3, """{"name":"future"}"""),
            envelope(1, """{"name":"known","futureField":42}""")
        )) {
            val disk = Disk().apply { files["sample"] = raw }
            val store = DocumentStore(disk, "sample", Value.serializer(), Value())
            assertTrue(store.load().isFailure)
            assertTrue(store.update { Value("replacement") }.isFailure)
            assertEquals(raw, disk.files["sample"])
            assertEquals(Value(), store.state.value)
        }
    }

    @Serializable
    private data class Groups(val groups: Map<String, List<Value>>)

    @Test fun clearOnlyUnknownFieldsAndBackUpOriginal() = runTest {
        val raw = envelope(1, """{"groups":{"a":[{"name":"one","old":7},{"count":2,"new":true}]},"extra":"private"}""")
        val disk = Disk().apply { files["sample"] = raw }
        val store = DocumentStore(disk, "sample", Groups.serializer(), Groups(emptyMap()))
        val problem = assertIs<UnknownDocumentFields>(store.load().exceptionOrNull())
        assertEquals(listOf("""$.groups["a"][0].old""", """$.groups["a"][1].new""", "$.extra"), problem.paths)
        assertEquals(mapOf("sample" to raw), disk.files)
        problem.clear()
        assertEquals(raw, disk.files.entries.single { it.key.startsWith("sample.before-clean-") }.value)
        store.load().getOrThrow()
        assertEquals(listOf(Value(name = "one"), Value(count = 2)), store.state.value.groups["a"])
    }

    @Test fun repairPreservesSupportedSingleSwitchAlias() = runTest {
        val disk = Disk()
        disk.files["app-settings.json"] = """{"app":{"hapticsEnabled":false,"retired":true,"themeMode":"DARK"}}"""
        val settings = PortableAppSettings(disk)
        val problem = assertIs<UnknownDocumentFields>(settings.initialize().exceptionOrNull())
        assertEquals(listOf("$.app.retired"), problem.paths)
        problem.clear()
        settings.initialize().getOrThrow()
        assertFalse(settings.settings.first().haptics.enabled)
    }

    @Test fun failedBackupAndChangedFilePreventCleanup() = runTest {
        val raw = envelope(1, """{"unknown":1}""")
        val disk = Disk().apply { files["sample"] = raw }
        val store = DocumentStore(disk, "sample", Value.serializer(), Value())
        val problem = assertIs<UnknownDocumentFields>(store.load().exceptionOrNull())
        disk.failBackup = true
        assertFails { problem.clear() }
        assertEquals(raw, disk.files["sample"])
        disk.failBackup = false
        val newer = envelope(1, """{"name":"updated"}""")
        disk.files["sample"] = newer
        assertFails { problem.clear() }
        assertEquals(mapOf("sample" to newer), disk.files)
    }

    @Test fun noCleanupForFutureSchemaOrInvalidKnownData() = runTest {
        for (raw in listOf(envelope(2, """{"unknown":true}"""),
            envelope(1, """{"unknown":true,"count":"invalid"}"""),
            envelope(1, """{"unknown":true,"count":-1}"""))) {
            val disk = Disk().apply { files["sample"] = raw }
            val store = DocumentStore(disk, "sample", Value.serializer(), Value(), validate = { require(it.count >= 0) })
            val failure = assertNotNull(store.load().exceptionOrNull())
            assertFalse(failure is UnknownDocumentFields)
            assertEquals(mapOf("sample" to raw), disk.files)
        }
    }

    @Test
    fun skippedVersionsMigrateInOrderAndRetainOriginal() = runTest {
        val original = envelope(1, """{"oldName":"reader"}""")
        val disk = Disk().apply { files["sample"] = original }
        val steps = mutableListOf<Int>()
        val store = DocumentStore(
            disk, "sample", Value.serializer(), Value(), schemaVersion = 3,
            migrations = mapOf(
                1 to { value ->
                    steps += 1; buildJsonObject {
                    put(
                        "name",
                        value.jsonObject.getValue("oldName")
                    )
                }
                },
                2 to { value ->
                    steps += 2; JsonObject(
                    value.jsonObject + ("count" to JsonPrimitive(
                        7
                    ))
                )
                }
            ))
        assertTrue(store.load().isSuccess)
        assertEquals(listOf(1, 2), steps)
        assertEquals(Value("reader", 7), store.state.value)
        assertEquals(original, disk.files["sample.before-v3"])
        assertEquals(
            3,
            Json.parseToJsonElement(disk.files.getValue("sample")).jsonObject["schemaVersion"]!!.jsonPrimitive.int
        )
    }

    @Test
    fun interruptedCommitAndMissingStepLeaveOriginalAndCanRetry() = runTest {
        val raw = envelope(1, """{"name":"old"}""")
        val disk = Disk().apply { files["sample"] = raw; failing = "sample" }
        val store = DocumentStore(
            disk, "sample", Value.serializer(), Value(), schemaVersion = 2,
            migrations = mapOf(1 to { value ->
                JsonObject(
                    value.jsonObject + ("count" to JsonPrimitive(
                        9
                    ))
                )
            })
        )
        assertTrue(store.load().isFailure)
        assertEquals(raw, disk.files["sample"])
        assertEquals(Value(), store.state.value)
        disk.failing = null
        assertTrue(store.load().isSuccess)
        assertEquals(Value("old", 9), store.state.value)
        val missing = DocumentStore(disk, "sample", Value.serializer(), Value(), schemaVersion = 4)
        val committed = disk.files["sample"]
        assertTrue(missing.update { Value("bad") }.isFailure)
        assertEquals(committed, disk.files["sample"])
    }

    @Test
    fun legacyPayloadIsWrappedOnlyAfterValidation() = runTest {
        val disk = Disk().apply { files["sample"] = """{"name":"reader","count":-1}""" }
        val original = disk.files["sample"]
        val store = DocumentStore(
            disk,
            "sample",
            Value.serializer(),
            Value(),
            validate = { require(it.count >= 0) })
        assertTrue(store.load().isFailure)
        assertEquals(original, disk.files["sample"])
        assertEquals(1, disk.files.size)
    }
}
