package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.backup.*
import com.rchdliang.copymanga_neo.data.download.portable.chapterCommentsFilePattern
import com.rchdliang.copymanga_neo.data.repository.portable.*
import com.rchdliang.copymanga_neo.data.storage.CacheStorage
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.domain.repository.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

internal fun BackupScope.memberName(): String = when (this) {
    BackupScope.COMICS -> "comics.json"
    BackupScope.NOVELS -> "novels.json"
    BackupScope.ACCOUNTS -> "accounts.enc"
    else -> "personal/${name.lowercase()}.json"
}

@Serializable
internal data class RestoreTicket(
    val id: String, val choices: Map<BackupScope, RestoreMode>, val legacy: Boolean,
    val secureSessions: Boolean, val phase: String = "prepared"
)

@Serializable
private data class RestoreChange(val target: String, val put: Boolean, val existed: Boolean, val composed: Boolean = false)

/** Immutable incoming and undo files live outside the content tree. Only one small, atomic
 * document publishes a staged restore. No ordinary file contains decrypted credentials. */
internal class ScopedRestore(
    private val docs: DocumentStorage, private val files: CacheStorage,
    internal val personal: BackupPersonalData, internal val downloads: BackupDownloadData,
    private val secure: SecureCredentialStorage,
    private val old: PortableUserDataBackup
) {
    val unlockAfterRestart get() = !secure.persistent || secure.backupRestore == null
    private val pointer = "selective-restore.json"
    private val root = "backup-work"
    private val stagingMarker = "selective-backup-staging.json"

    suspend fun beginStage(id: String) {
        check(pending() == BackupPending.NONE) { "请先完成或取消上次恢复" }
        cleanupAbandoned(null)
        docs.write(stagingMarker, Uuid.parse(id).toString())
    }

    suspend fun endStage(id: String, scheduled: Boolean) {
        if (scheduled || ticket()?.id == id) docs.remove(stagingMarker) else cleanupAbandoned(null)
    }

    private suspend fun cleanupAbandoned(published: String?) {
        val marker = docs.read(stagingMarker) ?: return
        val id = Uuid.parse(marker.removeSuffix(":secure")).toString()
        if (id != published) {
            area(id).remove("")
            if (marker.endsWith(":secure")) secure.backupRestore?.writeEnvelope("{}")
        }
        docs.remove(stagingMarker)
    }
    private suspend fun ticket(): RestoreTicket? = docs.read(pointer)?.let {
        backupJson.decodeFromString<RestoreTicket>(it).also { t ->
            requireNotNull(Uuid.parseOrNull(t.id)) { "无效的恢复任务 ID" }
            require(t.choices.isNotEmpty() && t.phase in setOf("prepared", "applying", "rollback", "committed", "unlock"))
        }
    }
    private suspend fun save(t: RestoreTicket) = docs.write(pointer, backupJson.encodeToString(t))
    fun area(id: String) = BackupCache(files, "$root/${Uuid.parse(id)}")
    fun incoming(id: String) = BackupCache(files, "$root/${Uuid.parse(id)}/incoming")
    suspend fun pending(): BackupPending = when (ticket()?.phase) {
        "unlock" -> BackupPending.UNLOCK_ACCOUNTS
        null -> if (old.isPending()) BackupPending.RESTART else BackupPending.NONE
        else -> BackupPending.RESTART
    }
    suspend fun blocksSync() = pending() == BackupPending.RESTART

    suspend fun schedule(id: String, choices: Map<BackupScope, RestoreMode>, legacy: Boolean, accounts: Map<RequestMode, StoredCredential>?) {
        check(pending() == BackupPending.NONE) { "请先完成或取消待恢复的备份" }
        val durable = accounts != null && !unlockAfterRestart
        if (durable) {
            docs.write(stagingMarker, "$id:secure")
            secure.backupRestore!!.writeEnvelope(backupJson.encodeToString(StagedSessions(id, requireNotNull(accounts))))
        }
        try { save(RestoreTicket(id, choices, legacy, durable)) }
        catch (e: Exception) {
            if (ticket()?.id == id) return
            if (durable) secure.backupRestore!!.writeEnvelope("{}")
            throw e
        }
    }

    suspend fun cancel() {
        val t = ticket() ?: return old.cancel()
        check(t.phase == "prepared" || t.phase == "unlock") { "恢复已开始" }
        discard(t)
    }

    suspend fun unlock(block: suspend (ByteArray, RestoreMode) -> Unit) {
        val t = requireNotNull(ticket()).also { check(it.phase == "unlock") }
        block(requireNotNull(incoming(t.id).read("accounts.enc", 1024 * 1024)), t.choices.getValue(BackupScope.ACCOUNTS))
        discard(t)
    }

    private suspend fun discard(t: RestoreTicket) {
        docs.write(stagingMarker, t.id + if (t.secureSessions) ":secure" else "")
        docs.remove(pointer)
        try { cleanupAbandoned(null) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* The cleanup marker survives. Live data is already committed or untouched. */ }
    }

    private fun checkTarget(target: String, choices: Map<BackupScope, RestoreMode>) {
        if (target.startsWith("files/")) {
            val path = target.removePrefix("files/")
            require(assetScope(path) in choices || (BackupScope.COMICS in choices && chapterCommentsFilePattern.matches(path)))
        }
        else {
            require(target.startsWith("docs/"))
            val name = target.removePrefix("docs/")
            require(choices.keys.any { scope -> name in personalKeys[scope].orEmpty() || scope == BackupScope.COMICS && name == comicIndex })
        }
    }

    private suspend fun readLive(target: String) = if (target.startsWith("docs/"))
        docs.read(target.removePrefix("docs/"))?.encodeToByteArray() else files.read(target.removePrefix("files/"), memberLimit)

    private suspend fun publish(target: String, bytes: ByteArray?) {
        val key = target.substringAfter('/')
        if (target.startsWith("docs/")) {
            if (bytes == null) docs.remove(key) else docs.write(key, bytes.decodeToString(throwOnInvalidSequence = true))
        } else if (bytes == null) files.remove(key) else files.write(key, bytes)
    }

    private suspend fun secureRecord(t: RestoreTicket): StagedSessions {
        val value = requireNotNull(secure.backupRestore?.readEnvelope()) { "无法读取受保护的登录恢复记录" }
        return backupJson.decodeFromString<StagedSessions>(value).also { require(it.id == t.id) }
    }

    private suspend fun plan(t: RestoreTicket): List<RestoreChange> {
        val input = incoming(t.id)
        val stage = area(t.id)
        val parts = t.choices.keys.filter { it in personalKeys }.associateWith { scope ->
            backupJson.decodeFromString<PersonalPart>(input.json(scope.memberName())).also { personal.validate(scope, it, t.legacy) }
        }
        val composed = mutableSetOf<String>()
        val downloads = downloads.changes(input, t.choices) { path, bytes ->
            checkTarget("files/$path", t.choices)
            stage.write("after/files/$path", bytes)
            composed += "files/$path"
        }
        val values = personal.resolve(parts, t.choices) + downloads.documents
        val changes = mutableListOf<RestoreChange>()
        suspend fun prepare(target: String, put: Boolean) {
            checkTarget(target, t.choices)
            val before = readLive(target)
            if (before != null) stage.write("undo/$target", before)
            if (put || before != null) changes += RestoreChange(target, put, before != null, target in composed)
        }
        for ((key, raw) in values) {
            val target = "docs/$key"
            if (raw != null) stage.write("after/$target", raw.encodeToByteArray())
            prepare(target, raw != null)
        }
        for ((key, put) in downloads.files) prepare("files/$key", put)
        if (t.secureSessions) {
            val record = secureRecord(t).copy(before = secure.readAll())
            secure.backupRestore!!.writeEnvelope(backupJson.encodeToString(record))
        }
        stage.write("changes.json", backupJson.encodeToString(changes).encodeToByteArray().also { require(it.size <= memberLimit) })
        return changes
    }

    private suspend fun apply(t: RestoreTicket, changes: List<RestoreChange>, undo: Boolean) {
        val stage = area(t.id)
        // Release space used by newly created files before reinstating displaced originals.
        val ordered = if (undo) changes.filterNot { it.existed } + changes.asReversed().filter { it.existed } else changes
        for (change in ordered) {
            checkTarget(change.target, t.choices)
            val source = when {
                undo && change.existed -> "undo/${change.target}"
                undo || !change.put -> null
                change.target.startsWith("docs/") || change.composed -> "after/${change.target}"
                else -> "incoming/${change.target.removePrefix("files/")}"
            }
            val limit = if (change.target == "docs/$comicIndex") Int.MAX_VALUE else memberLimit
            val value = source?.let { requireNotNull(stage.read(it, limit)) { "恢复暂存文件缺失" } }
            publish(change.target, value)
        }
        if (t.secureSessions) {
            val record = secureRecord(t)
            val before = requireNotNull(record.before)
            secure.writeAll(if (undo) before else restoredSessions(before, record.incoming, t.choices.getValue(BackupScope.ACCOUNTS)))
        }
    }

    /** Runs before any repository, transfer worker, or WebDAV consumer opens its stores. */
    suspend fun recover(): String? {
        var t = ticket()
        try { cleanupAbandoned(t?.id) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { /* An orphan is not live data; retry cleanup on the next operation. */ }
        if (t == null) return null
        if (t.phase == "unlock") return "请在存储与数据中解锁已导入的登录状态"
        if (t.phase != "committed") {
            val changes = if (t.phase == "prepared") {
                val built = try { plan(t) } catch (e: CancellationException) { throw e }
                catch (_: Exception) { discard(t); return "备份暂存校验失败，原数据已保留" }
                t = t.copy(phase = "applying")
                save(t)
                built
            } else backupJson.decodeFromString<List<RestoreChange>>(area(t.id).json("changes.json"))
            if (t.phase == "applying") {
                try {
                    apply(t, changes, undo = false)
                    t = t.copy(phase = "committed")
                    save(t)
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { t = t.copy(phase = "rollback"); save(t) }
            }
            if (t.phase == "rollback") {
                apply(t, changes, undo = true)
                discard(t)
                return "恢复失败，已还原原数据"
            }
        }
        recordReplacedReadingGroups(t)
        if (BackupScope.ACCOUNTS in t.choices && !t.secureSessions) {
            save(t.copy(phase = "unlock"))
            val retained = "incoming/accounts.enc"
            val stage = area(t.id)
            stage.list().filterNot { it == retained }.forEach { stage.remove(it) }
            return "备份已恢复，请在存储与数据中解锁本次登录状态"
        }
        discard(t)
        return "所选备份项目已恢复"
    }

    private suspend fun recordReplacedReadingGroups(ticket: RestoreTicket) {
        val replaced = mutableSetOf<String>()
        for (scope in listOf(BackupScope.HISTORY, BackupScope.BOOKMARKS, BackupScope.PREFERENCES)) {
            if (ticket.choices[scope] != RestoreMode.REPLACE) continue
            val part = backupJson.decodeFromString<PersonalPart>(incoming(ticket.id).json(scope.memberName()))
            for (key in part.documents.keys) {
                if (scope == BackupScope.PREFERENCES && key != WebDavRows.BLACKLIST) continue
                replaced += if (key == WebDavRows.LIBRARY) {
                    if (scope == BackupScope.HISTORY) "history" else "bookmarks"
                } else key
            }
        }
        if (replaced.isEmpty()) return
        val previous = docs.read(WEB_DAV_RESTORED_GROUPS)?.let { webDavJson.decodeFromString<Set<String>>(it) }.orEmpty()
        docs.write(WEB_DAV_RESTORED_GROUPS, webDavJson.encodeToString(previous + replaced))
    }
}
