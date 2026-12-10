package com.rchdliang.copymanga_neo.data.local.portable

import kotlinx.coroutines.test.runTest
import com.rchdliang.copymanga_neo.data.repository.portable.PersistentThemeCatalogs
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.test.*
import kotlin.time.Duration.Companion.days

class NetworkLogDirectoryTest {
    private val settings113 = """{"format":"copymanga.document/network-log-settings.json","schemaVersion":1,"payload":{"enabled":false,"activeSlot":1}}"""

    @Test fun interruptedMoveRetriesAndKeepsSettingsAndRingOrder() = runTest {
        val root = Files.createTempDirectory("network-log-upgrade")
        try {
            val old = Files.createDirectories(root.resolve("settings"))
            val network = Files.createDirectories(root.resolve("diagnostics/network"))
            Files.writeString(old.resolve("network-log-settings.json"), settings113)
            Files.writeString(old.resolve("network-log-15.jsonl"), "{\"id\":15}\n")
            Files.writeString(old.resolve("network-log-0.jsonl"), "{\"id\":0}\n")
            Files.writeString(old.resolve("network-log-1.jsonl"), "{\"id\":1}\n")
            Files.writeString(old.resolve("reading-library.json"), "personal data")
            Files.writeString(old.resolve("network-log-16.jsonl"), "other file")
            // Slot 0 moves, then slot 1 hits a filesystem error. No consumer may append before retry.
            Files.createDirectory(network.resolve("network-log-1.jsonl"))
            val logs = PortableNetworkLog(platformDocumentStorage(old.toString()), backgroundScope, root.toString())
            assertTrue(logs.initialize().isFailure)
            assertFalse(Files.exists(old.resolve("network-log-0.jsonl")))
            assertTrue(Files.exists(old.resolve("network-log-1.jsonl")))
            Files.delete(network.resolve("network-log-1.jsonl"))
            logs.initialize().getOrThrow()
            assertFalse(logs.state.value.enabled)
            val restarted = PortableNetworkLog(platformDocumentStorage(old.toString()), backgroundScope, root.toString())
            val output = StringBuilder()
            restarted.exportChunks { output.append(it.decodeToString()) }.getOrThrow()
            assertEquals("{\"id\":15}\n{\"id\":0}\n{\"id\":1}\n", output.toString())
            restarted.clear().getOrThrow()
            assertEquals(0L, restarted.state.value.bytes)
            assertFalse(restarted.state.value.enabled)
            assertEquals("personal data", Files.readString(old.resolve("reading-library.json")))
            assertEquals("other file", Files.readString(old.resolve("network-log-16.jsonl")))
            assertTrue(Files.exists(old.resolve("network-log-settings.json")))
            assertFalse(Files.exists(network.resolve("network-log-settings.json")))
        } finally { root.toFile().deleteRecursively() }
    }

    @Test fun matchingCopiesDeduplicateAndDifferentCopiesRemainExportableAndClearable() = runTest {
        val root = Files.createTempDirectory("network-log-conflict")
        try {
            val old = Files.createDirectories(root.resolve("settings"))
            val network = Files.createDirectories(root.resolve("diagnostics/network"))
            for (dir in listOf(old, network)) Files.writeString(dir.resolve("network-log-0.jsonl"), "{\"same\":1}\n")
            Files.writeString(old.resolve("network-log-1.jsonl"), "{\"old\":2}\n")
            Files.writeString(network.resolve("network-log-1.jsonl"), "{\"new\":3}\n")
            Files.writeString(network.resolve("manual.jsonl"), "keep")
            repeat(2) {
                val logs = PortableNetworkLog(platformDocumentStorage(old.toString()), backgroundScope, root.toString())
                val output = StringBuilder()
                logs.exportChunks { output.append(it.decodeToString()) }.getOrThrow()
                assertEquals(listOf("{\"old\":2}", "{\"new\":3}", "{\"same\":1}"), output.lines().filter(String::isNotBlank))
                assertFalse(Files.exists(old.resolve("network-log-1.jsonl")))
                if (it == 1) logs.clear().getOrThrow()
            }
            assertEquals(listOf("manual.jsonl"), network.toFile().list()!!.toList())
        } finally { root.toFile().deleteRecursively() }
    }

    @Test fun removesOnlyExpiredRegularAtomicWriteTempsInSettings() {
        val root = Files.createTempDirectory("document-temp-cleanup")
        try {
            val settings = Files.createDirectories(root.resolve("settings"))
            val now = System.currentTimeMillis()
            fun write(path: Path, age: Long) {
                Files.writeString(path, "data")
                Files.setLastModifiedTime(path, FileTime.fromMillis(now - age))
            }
            val expired = settings.resolve(".write-12345.tmp")
            val fresh = settings.resolve(".write-12346.tmp")
            val other = settings.resolve("reader-tools.json.tmp")
            val nested = Files.createDirectory(settings.resolve(".write-12347.tmp")).resolve(".write-12348.tmp")
            write(expired, 2.days.inWholeMilliseconds)
            write(fresh, 1000)
            write(other, 3.days.inWholeMilliseconds)
            write(nested, 4.days.inWholeMilliseconds)
            cleanExpiredDocumentTemps(root.toString(), now)
            assertFalse(Files.exists(expired))
            for (path in listOf(fresh, other, nested)) assertEquals("data", Files.readString(path))
        } finally { root.toFile().deleteRecursively() }
    }

    @Test fun legacyCatalogCleanupLeavesAnUnexpectedDirectoryIntact() = runTest {
        val root = Files.createTempDirectory("legacy-catalog-directory")
        try {
            val store = platformDocumentStorage(root.toString())
            store.write("shared-public-theme-catalogs", "{}")
            val unexpected = Files.createDirectory(root.resolve("public-theme-catalogs"))
            Files.writeString(unexpected.resolve("keep"), "data")
            PersistentThemeCatalogs(store).initialize().getOrThrow()
            assertEquals("data", Files.readString(unexpected.resolve("keep")))
            assertEquals("{}", store.read("shared-public-theme-catalogs"))
        } finally { root.toFile().deleteRecursively() }
    }
}
