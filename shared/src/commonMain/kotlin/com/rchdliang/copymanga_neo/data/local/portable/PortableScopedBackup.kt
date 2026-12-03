package com.rchdliang.copymanga_neo.data.local.portable

import com.rchdliang.copymanga_neo.data.backup.*
import com.rchdliang.copymanga_neo.data.export.portable.StreamingZip
import com.rchdliang.copymanga_neo.data.repository.portable.PortableUserRepository
import com.rchdliang.copymanga_neo.data.repository.portable.StoredCredential
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.domain.repository.*
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

internal class PortableScopedBackup(
    private val transaction: ScopedRestore, private val users: PortableUserRepository,
    private val flushReading: suspend () -> Unit, private val mutex: Mutex
) : ScopedBackupRepository {
    override val unlockAfterRestart get() = transaction.unlockAfterRestart
    override suspend fun export(scopes: Set<BackupScope>, password: String, write: suspend (ByteArray) -> Unit) = mutex.withLock {
        require(scopes.isNotEmpty())
        if (BackupScope.ACCOUNTS in scopes) require(password.isNotBlank()) { "请设置登录状态的备份密码" }
        if (BackupScope.BOOKMARKS in scopes || BackupScope.HISTORY in scopes) flushReading()
        val zip = StreamingZip(write)
        val header = BackupManifest("copymanga-neo-backup", 1, Uuid.random().toString(), scopes)
        zip.put(manifestName, backupJson.encodeToString(header).encodeToByteArray())
        for (scope in scopes.sortedBy { it.ordinal }) when (scope) {
            BackupScope.COMICS -> transaction.downloads.exportComics(zip)
            BackupScope.NOVELS -> transaction.downloads.exportNovels(zip)
            BackupScope.ACCOUNTS -> {
                val plain = backupJson.encodeToString(users.backupLoginSessions()).encodeToByteArray()
                try { zip.put(scope.memberName(), sealSessions(plain, password)) } finally { plain.fill(0) }
            }
            else -> zip.put(scope.memberName(), backupJson.encodeToString(transaction.personal.snapshot(scope)).encodeToByteArray())
        }
        zip.finish()
    }

    override suspend fun inspect(input: BackupInput): BackupPreview =
        BackupArchiveReader(input).open { transaction.personal.legacy(it).first }.first

    override suspend fun restore(input: BackupInput, preview: BackupPreview, choices: Map<BackupScope, RestoreMode>, password: String): BackupPending = mutex.withLock {
        require(choices.isNotEmpty() && preview.scopes.containsAll(choices.keys)) { "请选择备份中存在的项目" }
        val id = Uuid.random().toString()
        transaction.beginStage(id)
        val stage = transaction.incoming(id)
        var scheduled = false
        try {
            val reader = BackupArchiveReader(input)
            val (actual, legacy) = reader.open { raw ->
                val (info, parts) = transaction.personal.legacy(raw)
                require(info == preview) { "备份文件已改变，请重新选择" }
                for ((scope, part) in parts) if (scope in choices)
                    stage.write(scope.memberName(), backupJson.encodeToString(part).encodeToByteArray())
                info
            }
            require(actual == preview) { "备份文件已改变，请重新选择" }
            if (!legacy) {
                val primary = preview.scopes.associateBy { it.memberName() }
                val seen = mutableSetOf<BackupScope>()
                reader.remaining({ name, size ->
                    val scope = primary[name]?.also { seen += it }
                        ?: BackupScope.COMICS.takeIf { chapterMemberPattern.matches(name) }
                        ?: name.takeIf { it.startsWith("files/") }?.removePrefix("files/")?.let(::assetScope)
                    require(scope != null && scope in preview.scopes) { "备份包含未声明的项目" }
                    if (scope == BackupScope.ACCOUNTS) require(size <= 1024 * 1024)
                    if (name.endsWith(".complete")) require(size <= 256)
                    scope in choices
                }) { name, bytes -> stage.write(name.removePrefix("files/"), bytes) }
                require(seen == preview.scopes) { "备份缺少项目清单" }
            }
            for (scope in choices.keys) when (scope) {
                BackupScope.COMICS -> transaction.downloads.validateComics(stage)
                BackupScope.NOVELS -> transaction.downloads.validateNovels(stage)
                BackupScope.ACCOUNTS -> Unit
                else -> transaction.personal.validate(scope, backupJson.decodeFromString(stage.json(scope.memberName())), legacy)
            }
            val accounts = choices[BackupScope.ACCOUNTS]?.let {
                verified(requireNotNull(stage.read(BackupScope.ACCOUNTS.memberName(), 1024 * 1024)), password)
            }
            if (accounts != null && choices.size == 1) {
                users.applyBackupSessions(accounts, choices.getValue(BackupScope.ACCOUNTS))
                BackupPending.NONE
            } else {
                transaction.schedule(id, choices, legacy, accounts)
                scheduled = true
                BackupPending.RESTART
            }
        } finally { withContext(NonCancellable) { transaction.endStage(id, scheduled) } }
    }

    private suspend fun verified(bytes: ByteArray, password: String): Map<RequestMode, StoredCredential> {
        require(password.isNotBlank()) { "请输入登录状态的备份密码" }
        val plain = openSessions(bytes, password)
        return try { users.verifyBackupSessions(backupJson.decodeFromString<List<String>>(plain.decodeToString(throwOnInvalidSequence = true))) }
        finally { plain.fill(0) }
    }

    override suspend fun pending() = mutex.withLock { transaction.pending() }
    override suspend fun cancel() = mutex.withLock { transaction.cancel() }
    override suspend fun unlockAccounts(password: String) = mutex.withLock {
        transaction.unlock { bytes, mode -> users.applyBackupSessions(verified(bytes, password), mode) }
    }
}
