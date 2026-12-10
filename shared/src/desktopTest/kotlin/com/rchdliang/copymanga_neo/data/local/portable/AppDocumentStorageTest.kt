package com.rchdliang.copymanga_neo.data.local.portable

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.test.*

class AppDocumentStorageTest {
    @Test fun legacyKeysKeepTheirBytesAndTheirBackupNames() = runTest {
        val root = Files.createTempDirectory("document-layout")
        try {
            val old = Files.createDirectory(root.resolve("settings"))
            val id = "fbeb7c19-e4b2-40ab-b947-fb461c53ff05"
            val files = mapOf(
                "comic-reader-settings.json" to "settings", "webdav-settings.json" to "settings",
                "reader-tools.json" to "settings", "official-identity.json" to "settings",
                "reading-library.json" to "reading", "novel-annotations.json" to "reading", "reading-progress.json" to "reading",
                "shelf-reading.json.before-v2" to "reading", "webdav-base-0.json" to "sync", "webdav-base-1.json" to "sync",
                "webdav-checkpoint.json" to "sync", "webdav-restored-groups.json" to "sync",
                "download-queue" to "downloads", "download-records" to "downloads", "comic-partial-page-cleanup-v1" to "downloads",
                "comic-export-draft-$id.json" to "exports", "comic-export-draft-index.json" to "exports",
                "novel-illustration-export-$id.json" to "exports", "novel-illustration-export-index.json" to "exports",
                "comic-card-metadata" to "metadata", "shared-public-theme-catalogs" to "metadata",
                "chinese-dictionary.json" to "metadata", "selective-restore.json" to "backup", "user-data-restore.json" to "backup",
                "selective-backup-staging.json" to "backup", "selective-restore.unavailable.json" to "backup",
                "unknown.json" to "settings", "comic-export-draft-not-a-uuid.json" to "settings"
            )
            for (key in files.keys) Files.writeString(old.resolve(key), "  $key\r\n资料\n")
            val store = AppDocumentStorage(root.toString())
            files.map { (key, folder) -> async {
                val data = "  $key\r\n资料\n"
                assertEquals(data, store.read(key))
                assertEquals(data, Files.readString(root.resolve(folder).resolve(key)))
                if (folder != "settings") assertFalse(Files.exists(old.resolve(key)))
            } }.awaitAll()
            val key = "reading-library.json"
            store.write(key, "abc")
            store.append(key, "def")
            assertEquals(6L, store.size(key))
            assertEquals("abc", store.readPrefix(key, 3))
            store.remove(key)
            assertNull(AppDocumentStorage(root.toString()).read(key))
            assertFails { store.write("../outside", "bad") }
        } finally { root.toFile().deleteRecursively() }
    }

    @Test fun interruptionRetriesWithoutClobberingAnExistingDocument() = runTest {
        val root = Files.createTempDirectory("document-layout-retry")
        try {
            val old = Files.createDirectory(root.resolve("settings"))
            val reading = Files.createDirectory(root.resolve("reading"))
            val staged = Files.createDirectory(root.resolve("migration-staging"))
            Files.writeString(old.resolve("download-records"), "offline")
            Files.writeString(staged.resolve("download-records"), "partial")
            Files.writeString(old.resolve("reading-library.json"), "old")
            Files.writeString(reading.resolve("reading-library.json"), "new")
            Files.writeString(old.resolve("shelf-reading.json"), "same")
            Files.writeString(reading.resolve("shelf-reading.json"), "same")
            Files.writeString(old.resolve("webdav-checkpoint.json"), "checkpoint")
            val obstruction = Files.writeString(root.resolve("sync"), "keep")
            val store = AppDocumentStorage(root.toString())
            assertFails { store.write("webdav-checkpoint.json", "default") }
            assertEquals("offline", Files.readString(root.resolve("downloads/download-records")))
            assertEquals("checkpoint", Files.readString(old.resolve("webdav-checkpoint.json")))
            assertEquals("keep", Files.readString(obstruction))
            Files.delete(obstruction)
            assertEquals("checkpoint", store.read("webdav-checkpoint.json"))
            assertEquals("new", store.read("reading-library.json"))
            val conflicts = root.resolve("migration-conflicts").toFile().walk().filter { it.isFile }.toList()
            assertEquals(listOf("reading-library.json"), conflicts.map { it.name })
            assertEquals("old", conflicts.single().readText())
            assertFalse(Files.exists(staged))
            assertTrue(old.toFile().list()!!.isEmpty())
            // Replaying the same cloud-restored old copy must not duplicate the preserved original.
            Files.writeString(old.resolve("reading-library.json"), "old")
            AppDocumentStorage(root.toString()).remove("reading-library.json")
            assertNull(AppDocumentStorage(root.toString()).read("reading-library.json"))
            assertEquals(conflicts, root.resolve("migration-conflicts").toFile().walk().filter { it.isFile }.toList())
            assertEquals("same", store.read("shelf-reading.json"))
        } finally { root.toFile().deleteRecursively() }
    }

    @Test fun cleanupStaysWithinDocumentFolders() {
        val root = Files.createTempDirectory("document-layout-temps")
        try {
            fun temp(folder: String): Path {
                val dir = Files.createDirectories(root.resolve(folder))
                return Files.writeString(dir.resolve(".write-12345.tmp"), "data").also {
                    Files.setLastModifiedTime(it, FileTime.fromMillis(1000))
                }
            }
            val moved = temp("exports")
            val download = temp("content/downloads")
            val conflict = temp("migration-conflicts/reading/old")
            cleanExpiredDocumentTemps(root.toString())
            assertFalse(Files.exists(moved))
            assertTrue(Files.exists(download))
            assertTrue(Files.exists(conflict))
        } finally { root.toFile().deleteRecursively() }
    }
}
