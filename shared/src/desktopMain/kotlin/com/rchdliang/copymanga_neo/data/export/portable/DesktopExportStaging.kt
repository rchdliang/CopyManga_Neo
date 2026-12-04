package com.rchdliang.copymanga_neo.data.export.portable

import com.rchdliang.copymanga_neo.data.local.portable.DocumentStorage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

/** A path from a previous export cannot prove that the current occupant belongs to it. */
internal class DesktopExportStaging(private val storage: DocumentStorage) {
    @Serializable
    private data class Stamp(val key: String, val created: String, val modified: String, val size: Long)
    @Serializable
    private data class Entry(val uri: String, val name: String, val directory: Boolean, val stamp: Stamp?)

    private val journal = "comic-export-stage.jsonl"
    private fun stamp(path: Path, directory: Boolean): Stamp? = try {
        DesktopExportDestinations.snapshot(path, directory)?.let {
            Stamp(it.key.toString(), it.created.toString(), it.modified.toString(), it.size)
        }
    } catch (_: IOException) { null } // Some file providers have no stable identity.

    suspend fun begin(target: Path, directory: Boolean) {
        storage.write(journal, Json.encodeToString(Entry(target.toUri().toString(), "", directory, stamp(target, directory))) + "\n")
    }

    suspend fun <T> write(target: Path, name: String = "", block: suspend () -> T): T {
        val member = if (name.isEmpty()) target else Files.createFile(target.resolve(name))
        val before = stamp(member, false)
        suspend fun record(current: Stamp?) {
            val entry = Entry(target.toUri().toString(), name, false, current)
            storage.append(journal, Json.encodeToString(entry) + "\n")
        }
        if (name.isNotEmpty()) record(before)
        try {
            return block()
        } finally {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                val after = stamp(member, false)
                if (before != null && after != null && before.key == after.key && before.created == after.created) record(after)
            }
        }
    }

    suspend fun cleanup(target: Path): Boolean {
        if (Files.notExists(target, NOFOLLOW_LINKS)) return true
        val history = storage.read(journal)?.lineSequence()?.filter(String::isNotBlank)
            ?.map { Json.decodeFromString<Entry>(it) }?.toList().orEmpty()
        val initial = history.firstOrNull() ?: return false
        val uri = target.toUri().toString()
        if (initial.uri != uri || initial.name.isNotEmpty() || history.any { it.uri != uri }) return false
        val original = initial.stamp ?: return false
        val current = stamp(target, initial.directory) ?: return false
        if (current.key != original.key || current.created != original.created) return false
        val recorded = history.associateBy { it.name }
        if (initial.directory) {
            Files.newDirectoryStream(target).use { children ->
                for (child in children) {
                    val expected = recorded[child.fileName.toString()]?.stamp ?: continue
                    if (stamp(child, false) == expected) Files.delete(child)
                }
            }
            val remaining = stamp(target, true) ?: return false
            if (remaining.key != original.key || remaining.created != original.created) return false
        } else if (recorded[""]?.stamp != current) return false
        // Files.delete refuses a nonempty directory, preserving untracked or changed files.
        Files.delete(target)
        return true
    }
}
