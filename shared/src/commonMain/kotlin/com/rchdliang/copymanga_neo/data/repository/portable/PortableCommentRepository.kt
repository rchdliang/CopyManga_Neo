package com.rchdliang.copymanga_neo.data.repository.portable

import com.rchdliang.copymanga_neo.data.remote.portable.api.CommentApiService
import com.rchdliang.copymanga_neo.domain.model.CommentKind
import com.rchdliang.copymanga_neo.domain.model.CommentPage
import com.rchdliang.copymanga_neo.domain.model.CommentPolicy
import com.rchdliang.copymanga_neo.domain.model.CommentReplyPreview
import com.rchdliang.copymanga_neo.domain.model.CommentTarget
import com.rchdliang.copymanga_neo.domain.model.CommentText
import com.rchdliang.copymanga_neo.domain.model.DownloadedChapterComments
import com.rchdliang.copymanga_neo.domain.model.MangaComment
import com.rchdliang.copymanga_neo.domain.model.RequestMode
import com.rchdliang.copymanga_neo.domain.repository.CommentClosedException
import com.rchdliang.copymanga_neo.domain.repository.CommentRepository
import kotlinx.serialization.json.*
import com.rchdliang.copymanga_neo.domain.platform.PlatformIOException as IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

class PortableCommentRepository(
    private val client: com.rchdliang.copymanga_neo.data.remote.portable.CopyMangaClient,
    private val downloads: PortableDownloadedCommentStore? = null,
    private val commentsEnabled: () -> Boolean = { true },
) : CommentRepository {
    private val api = CommentApiService(client)
    private val auth = AuthStateAdapter(client)
    private val networkSettings = NetworkSettingsAdapter(client.state)
    private val downloadMutex = Mutex()
    private fun requireCommentsEnabled() {
        if (!commentsEnabled()) throw IllegalStateException("评论功能已在设置中关闭")
    }
    override fun supportsDeletion(target: CommentTarget): Boolean =
        target.kind in setOf(CommentKind.COMIC, CommentKind.CHAPTER)

    override suspend fun deleteComment(target: CommentTarget, comment: MangaComment): Result<Unit> = result {
        requireCommentsEnabled()
        require(supportsDeletion(target)) { "当前模式不支持删除此类评论" }
        require(target.id.isNotBlank() && comment.id.isNotBlank()) { "评论标识无效" }
        val authorId = comment.userId?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("缺少作者信息，请刷新评论")
        val snapshot = client.state.snapshot
        val mode = snapshot.settings.requestMode
        val token = snapshot.session(mode).token.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("请先登录后删除")
        // 发送前以服务器身份验证所有权；同名账号或切换账号不能沿用旧菜单授权。
        val member = com.rchdliang.copymanga_neo.data.remote.portable.api.MangaApiService(client)
            .getMemberInfoWithCredential("Token $token", requestMode = mode)
        client.state.requireCurrent(snapshot.generation)
        checkResponse(member.code(), member.body()?.code, member.body()?.message)
        check(member.body()?.results?.userId?.takeIf { it.isNotBlank() } == authorId) {
            "只能删除自己的评论"
        }
        val response = api.deleteComment(target, comment.id, "Token $token", mode)
        checkWriteResponse(response)
        client.state.requireCurrent(snapshot.generation)
        // 清理已有离线快照，防止联网删除后离线仍展示该条目。
        if (target.kind == CommentKind.CHAPTER) {
            try {
                val cached = downloads?.read(target.id)
                if (cached != null && cached.comments.any { it.id == comment.id }) {
                    downloads.save(target.id, cached.copy(
                        comments = cached.comments.filterNot { it.id == comment.id },
                        total = (cached.total - 1).coerceAtLeast(0)
                    ))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                throw com.rchdliang.copymanga_neo.domain.repository.CommentDeletedCacheException(error)
            }
        }
    }
    override suspend fun hasDownloadedChapter(uuid: String): Result<Boolean> = result {
        downloads?.hasCompleteChapter(uuid) == true
    }

    override suspend fun getDownloadedChapterComments(uuid:String):Result<DownloadedChapterComments?> = result {
        if (!commentsEnabled() || downloads?.hasCompleteChapter(uuid)!=true) null else downloads.read(uuid)
    }

    override suspend fun downloadChapterComments(uuid: String): Result<DownloadedChapterComments> =
        com.rchdliang.copymanga_neo.data.remote.portable.withNetworkTrace("comments.download", "download_comments") { result {
            requireCommentsEnabled()
            downloadMutex.withLock {
                check(
                    downloads?.hasCompleteChapter(uuid) == true
                ) { "请先下载章节图片" }
                val generation = networkSettings.generation
                val target = CommentTarget(CommentKind.CHAPTER, uuid)
                val items = linkedMapOf<String, MangaComment>()
                var offset = 0
                while (true) {
                    val response = withTimeoutOrNull(15_000L.milliseconds) {
                        readComments(
                            target,
                            offset,
                            null
                        )
                    }
                        ?: Result.failure(IOException("评论下载超时，可稍后重试"))
                    check(generation == networkSettings.generation) { "网络设置已更改，请重新下载评论" }
                    val page = response.fold(
                        onSuccess = { it },
                        onFailure = { error ->
                            if (error is CommentClosedException) {
                                val closed = DownloadedChapterComments(
                                    emptyList(),
                                    0,
                                    true,
                                    true,
                                    currentTimeMillis()
                                )
                                saveComments(uuid, closed)
                                return@withLock closed
                            }
                            throw error
                        }
                    )
                    val next = page.nextOffset
                    check(next == null || next > offset) { "评论分页未推进，请重试" }
                    page.comments.forEach { items[it.id] = it }
                    val snapshot = DownloadedChapterComments(
                        items.values.toList(),
                        page.total,
                        next == null,
                        savedAt = currentTimeMillis()
                    )
                    saveComments(uuid, snapshot)
                    if (next == null) return@withLock snapshot
                    offset = next
                }
                @Suppress("UNREACHABLE_CODE")
                error("评论下载未完成")
            }
        } }

    private suspend fun saveComments(uuid:String,snapshot:DownloadedChapterComments) {
        requireNotNull(downloads) { "此平台尚未配置离线评论存储" }.save(uuid,snapshot)
    }

    override suspend fun getReportConfig(target: CommentTarget): Result<com.rchdliang.copymanga_neo.domain.model.CommentReportConfig> =
        result {
            requireCommentsEnabled()
            val appMode = networkSettings.settings.value.requestMode == RequestMode.OFFICIAL_APP
            val generation = networkSettings.generation
            val headers = CommentApiService.readHeaders(appMode)
            val response = when (target.kind) {
                CommentKind.COMIC -> api.reportConfig(headers = headers)
                CommentKind.CHAPTER -> api.chapterReportConfig(headers = headers)
                CommentKind.NOVEL -> api.novelReportConfig(headers = headers)
            }
            check(networkSettings.generation == generation) { "网络设置已更改，请刷新重试" }
            checkResponse(response.code(), response.body()?.code, response.body()?.message)
            val config = response.body()?.results ?: throw IOException("举报配置缺少数据")
            val types = config.types.orEmpty().mapNotNull { row ->
                val type = row?.type?.takeIf { it > 0 } ?: return@mapNotNull null
                val name = row.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                com.rchdliang.copymanga_neo.domain.model.CommentReportType(type, name)
            }.distinctBy { it.type }
            check(types.isNotEmpty()) { "暂无可用的举报类型" }
            com.rchdliang.copymanga_neo.domain.model.CommentReportConfig(
                types,
                config.tip.orEmpty()
            )
        }

    override suspend fun reportComment(
        target: CommentTarget,
        commentId: String,
        type: Int,
        reason: String
    ): Result<Unit> = result {
        requireCommentsEnabled()
        require(target.id.isNotBlank() && commentId.isNotBlank() && type > 0) { "请选择举报类型" }
        require(CommentText.length(reason) <= CommentText.MAX_LENGTH) { "举报描述最多 200 字" }
        val token = auth.getTokenSync()?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("请先登录后举报")
        val generation = auth.getAuthGeneration()
        val networkGeneration = networkSettings.generation
        val mode = networkSettings.settings.value.requestMode
        val response = when (target.kind) {
            CommentKind.NOVEL -> api.reportNovelComment(
                target.id, commentId, type, reason.trim(), "Token $token",
                headers = CommentApiService.reportHeaders(mode == RequestMode.OFFICIAL_APP),
                requestMode = mode
            )
            CommentKind.COMIC -> api.reportComment(
                target.id,
                commentId,
                type,
                reason.trim(),
                "Token $token",
                headers = CommentApiService.reportHeaders(
                    mode == RequestMode.OFFICIAL_APP
                ),
                requestMode = mode
            )

            CommentKind.CHAPTER -> api.reportChapterComment(
                commentId,
                target.id,
                type,
                reason.trim(),
                "Token $token",
                headers = CommentApiService.reportHeaders(mode == RequestMode.OFFICIAL_APP),
                requestMode = mode
            )
        }
        if (response.code() == 401 || response.body()?.code == 401) {
            networkSettings.ifCurrent(networkGeneration) {
                auth.clearAuthSyncIfTokenMatches(
                    token,
                    mode,
                    generation
                )
            }
        }
        checkWriteResponse(response)
        check(networkSettings.generation == networkGeneration) { "网络设置已变化，请确认举报结果" }
        check(auth.getAuthGeneration() == generation && auth.getTokenSync() == token) { "登录状态已变化，请确认举报结果" }
    }

    override suspend fun getComments(
        target: CommentTarget,
        offset: Int,
        replyId: String?
    ): Result<CommentPage> =
        withTimeoutOrNull(15_000L.milliseconds) { readComments(target, offset, replyId) }
            ?: Result.failure(IOException("评论加载超时，请重试"))

    override suspend fun getReplyPreview(
        target: CommentTarget,
        commentId: String
    ): Result<CommentReplyPreview> =
        readComments(target, 0, commentId, limit = 3).map { page ->
            val replies = page.comments.distinctBy { it.id }
            // 少量回复用实际返回数量修正屏蔽造成的虚高；较多回复沿用 API 总数。
            CommentReplyPreview(
                comments = replies.take(2),
                total = if (replies.size < 3) replies.size else page.total.coerceAtLeast(replies.size)
            )
        }

    private suspend fun readComments(
        target: CommentTarget,
        offset: Int,
        replyId: String?,
        limit: Int = 20
    ): Result<CommentPage> = result {
        requireCommentsEnabled()
        require(target.id.isNotBlank() && offset >= 0) { "评论标识无效" }
        val generation = networkSettings.generation
        val appMode = networkSettings.settings.value.requestMode == RequestMode.OFFICIAL_APP
        val headers = CommentApiService.readHeaders(appMode)
        val response = when (target.kind) {
            CommentKind.NOVEL -> api.novelComments(
                target.id, replyId.orEmpty(), offset,
                if (appMode) limit.coerceAtMost(10) else limit, headers = headers
            )
            CommentKind.COMIC -> api.comicComments(
                target.id,
                replyId?.takeIf { it.isNotBlank() } ?: "".takeIf { appMode },
                offset,
                if (appMode) limit.coerceAtMost(10) else limit,
                headers = headers,
                update = true.takeIf { !appMode && !replyId.isNullOrBlank() }
            )

            CommentKind.CHAPTER -> api.chapterComments(
                target.id, offset, limit = 20, headers = headers, view = "list"
            )
        }
        check(networkSettings.generation == generation) { "网络设置已更改，请刷新重试" }
        checkResponse(response.code(), response.body()?.code, response.body()?.message)
        val page = response.body()?.results ?: throw IOException("评论响应缺少数据")
        val rows = page.list ?: throw IOException("评论响应缺少列表")
        val comments = rows.mapNotNull { dto ->
            val id =
                dto?.id?.text()?.takeIf { it.isNotBlank() && it != "0" } ?: return@mapNotNull null
            MangaComment(
                id,
                dto.username.orEmpty(),
                dto.avatar,
                dto.comment.orEmpty(),
                dto.createdAt.orEmpty(),
                dto.replyCount?.text()?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                dto.parentUsername,
                dto.userId
            )
        }
        val returnedOffset = page.offset ?: offset
        check(returnedOffset == offset) { "评论分页位置无效，请重试" }
        val window = page.limit ?: rows.size
        check(window >= 0 && (rows.isEmpty() || window > 0)) { "评论分页大小无效，请重试" }
        val nextLong = offset.toLong() + window
        check(nextLong <= Int.MAX_VALUE) { "评论分页位置无效，请重试" }
        val next = nextLong.toInt()
        val total = page.total?.text()?.toIntOrNull()?.coerceAtLeast(0) ?: next
        CommentPage(comments, total, next.takeIf { rows.isNotEmpty() && it < total })
    }

    override suspend fun postComment(
        target: CommentTarget,
        content: String,
        replyId: String?
    ): Result<Unit> = result {
        requireCommentsEnabled()
        require(target.id.isNotBlank()) { "评论标识无效" }
        require(CommentText.isValid(content)) { "评论需要 3～200 个字" }
        val token = auth.getTokenSync()?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("请先登录后发表评论")
        val generation = auth.getAuthGeneration()
        val networkGeneration = networkSettings.generation
        // 固定本次操作的账号，排队期间切换登录也不会改用其他人的 Token。
        val mode = networkSettings.settings.value.requestMode
        val appMode = mode == RequestMode.OFFICIAL_APP
        val headers = CommentApiService.postHeaders(appMode)
        require(target.kind != CommentKind.CHAPTER || replyId.isNullOrBlank()) { "章节吐槽不支持回复" }
        val response = when (target.kind) {
            CommentKind.NOVEL -> api.postNovelComment(
                target.id, content.trim(), replyId.orEmpty(), "Token $token",
                headers = headers, requestMode = mode
            )
            CommentKind.COMIC -> api.postComicComment(
                target.id,
                content.trim(),
                replyId.orEmpty(),
                "Token $token",
                headers = headers
            )

            CommentKind.CHAPTER -> api.postChapterComment(
                target.id, content.trim(), "Token $token", headers = headers
            )
        }
        if (response.code() == 401 || response.body()?.code == 401) {
            networkSettings.ifCurrent(networkGeneration) {
                auth.clearAuthSyncIfTokenMatches(
                    token,
                    mode,
                    generation
                )
            }
        }
        checkWriteResponse(response)
        check(networkSettings.generation == networkGeneration) { "网络设置已变化，请刷新评论确认发表结果" }
        check(auth.getAuthGeneration() == generation && auth.getTokenSync() == token) { "登录状态已变化，请刷新评论确认发表结果" }
    }

    /** HTTP 210 的业务校验也从错误正文读取，避免丢失评论长度及新账号等待提示。 */
    private fun checkWriteResponse(
        response: com.rchdliang.copymanga_neo.data.remote.portable.PortableResponse<com.rchdliang.copymanga_neo.data.remote.portable.dto.CommentPostResponseDto>
    ) {
        val body = response.body()
        val error = response.errorBody()?.use { it.string() }
        val json =
            runCatching { error?.let { Json.parseToJsonElement(it).jsonObject } }.getOrNull()
        val code = body?.code ?: runCatching { json?.get("code")?.jsonPrimitive?.intOrNull }.getOrNull()
        val message = body?.message ?: runCatching {
            json?.get("message")?.takeUnless { it == JsonNull }?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        checkResponse(response.code(), code, message)
    }

    private fun checkResponse(http: Int, code: Int?, message: String?) {
        if (CommentPolicy.isClosedResponse(http, code, message)) {
            throw CommentClosedException(message?.take(300) ?: "该漫画不允许评论")
        }
        if (http == 401 || code == 401) throw IllegalStateException("登录已过期，请重新登录")
        if (http !in 200..299) throw IOException(
            message?.takeIf { it.isNotBlank() }?.take(300) ?: "评论请求失败（HTTP $http）"
        )
        if (code != 200) throw IllegalStateException(
            message?.takeIf { it.isNotBlank() }?.take(300) ?: "评论请求未成功（code=$code）"
        )
    }

    private fun JsonElement.text(): String? = (this as? JsonPrimitive)?.contentOrNull
    private suspend fun <T> result(block: suspend () -> T): Result<T> =
        withContext(Dispatchers.Default) {
            try {
                Result.success(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
