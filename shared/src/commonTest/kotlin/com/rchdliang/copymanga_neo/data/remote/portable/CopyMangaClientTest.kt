package com.rchdliang.copymanga_neo.data.remote.portable

import com.rchdliang.copymanga_neo.data.remote.portable.api.*
import com.rchdliang.copymanga_neo.data.remote.portable.util.ProtocolCrypto
import com.rchdliang.copymanga_neo.domain.model.*
import com.rchdliang.copymanga_neo.domain.repository.*
import com.rchdliang.copymanga_neo.data.repository.portable.*
import io.ktor.client.*
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import io.ktor.http.content.*
import io.ktor.utils.io.*
import kotlinx.coroutines.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import kotlin.test.*

class CopyMangaClientTest {
    @Test fun novelHistoryUsesBookEndpointAndKeepsReadAndLatestVolumesSeparate() = runTest {
        for (app in listOf(false, true)) {
            val limit = if (app) 18 else 20
            val requests = mutableListOf<HttpMethod>()
            val engine = MockEngine { request ->
                requests += request.method
                assertEquals("/api/v3/member/browse/books", request.url.encodedPath)
                assertEquals("Token synthetic-token", request.headers[HttpHeaders.Authorization])
                val query = request.url.parameters
                assertEquals(if (app) "3" else null, query["platform"])
                val response = if (request.method == HttpMethod.Get) {
                    val offset = requireNotNull(query["offset"]).toInt()
                    assertEquals(limit.toString(), query["limit"])
                    assertEquals(if (app) null else "1", query["free_type"])
                    assertEquals(if (app) null else "true", query["_update"])
                    val row = """{"last_chapter_id":"read","last_chapter_name":"第一卷","book":{"name":"示例","path_word":"book-$offset","last_chapter_id":"latest","last_chapter_name":"第三卷"}}"""
                    """{"code":200,"results":{"list":[$row],"total":${limit + 1},"limit":$limit,"offset":$offset}}"""
                } else {
                    assertEquals(HttpMethod.Delete, request.method)
                    val form = parseQueryString((request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
                    assertEquals(if (app) "Token synthetic-token" else null, form["authorization"])
                    assertEquals(if (app) null else "1", form["free_type"])
                    assertEquals(if (app) null else "true", form["_update"])
                    """{"code":200,"results":null}"""
                }
                respond(response, headers = headersOf(HttpHeaders.ContentType, "application/json"))
            }
            val client = CopyMangaClient(HttpClient(engine), state(app, "synthetic-token"), identity = identity)
            try {
                val repo = PortableMangaRepository(client)
                val first = repo.getBrowseHistory(0, BrowseHistoryKind.NOVEL).getOrThrow()
                val item = first.items.single()
                assertEquals("novel:book-0", item.key)
                assertEquals("read" to "第一卷", item.lastReadChapterId to item.lastReadChapterName)
                assertEquals("latest" to "第三卷", item.latestChapterId to item.latestChapterName)
                assertEquals(limit, first.nextOffset)
                assertEquals(limit + 1, first.total)
                val second = repo.getBrowseHistory(requireNotNull(first.nextOffset), BrowseHistoryKind.NOVEL).getOrThrow()
                assertEquals("novel:book-$limit", second.items.single().key)
                assertNull(second.nextOffset)
                repo.clearBrowseHistory(BrowseHistoryKind.NOVEL).getOrThrow()
                assertEquals(listOf(HttpMethod.Get, HttpMethod.Get, HttpMethod.Delete), requests)
            } finally { client.close() }
        }
    }

    @Test fun diagnosticRequestsKeepResourceIdsAndCorrelateConcurrentSourcesWithoutCredentials() = runTest {
        val events = mutableListOf<NetworkDiagnostic>()
        val engine = MockEngine { request ->
            if (request.url.encodedPath.endsWith("/one")) delay(20) else delay(5)
            respond("""{"code":200,"results":{}}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val client = CopyMangaClient(HttpClient(engine), state(true, "private-token"), identity = identity, diagnostics = events::add)
        val trace = NetworkTrace("reader.chapter", "reader_open")
        try {
            withContext(trace) {
                coroutineScope {
                    launch {
                        client.execute(ApiRequest("/api/v3/comic/my-book/chapter2/one",
                            query = listOf("offset" to "20", "limit" to "30", "chapter_id" to "chapter-one",
                                "q" to "private-search", "token" to "private-query", "sign" to "private-sign"),
                            headers = mapOf("X-No-Auth" to "1", "Authorization" to "Token")))
                    }
                    launch(trace.child("reading.progress")) {
                        client.execute(ApiRequest("/api/v3/comic/my-book/chapter2/two"))
                    }
                }
            }
            val groups = events.groupBy { it.requestId }
            assertEquals(2, groups.size)
            assertTrue(groups.keys.all { !it.isNullOrBlank() })
            groups.values.forEach { pair ->
                assertEquals(listOf("request", "response"), pair.map { it.phase })
                assertEquals(1, pair.map { it.endpoint }.distinct().size)
                assertEquals(setOf(trace.operationId), pair.map { it.operationId }.toSet())
                assertEquals(setOf("reader_open"), pair.map { it.trigger }.toSet())
            }
            val guest = events.first { it.phase == "request" && it.source == "reader.chapter" }
            assertEquals("/api/v3/comic/my-book/chapter2/one", guest.endpoint)
            assertEquals("guest", guest.auth)
            assertEquals(mapOf("offset" to "20", "limit" to "30", "chapter_id" to "chapter-one",
                "platform" to "3", "in_mainland" to "false"), guest.query)
            assertEquals("authenticated", events.first { it.source == "reading.progress" }.auth)
            assertFalse(events.toString().contains("private-"))
        } finally { client.close() }
    }

    @Test fun cancelledApiRequestHasOneMatchingTerminalEvent() = runTest {
        val events = mutableListOf<NetworkDiagnostic>()
        val entered = CompletableDeferred<Unit>()
        val client = CopyMangaClient(HttpClient(MockEngine {
            entered.complete(Unit)
            awaitCancellation()
        }), state(), diagnostics = events::add)
        try {
            val request = launch { client.execute(ApiRequest("/api/v3/comic2/book")) }
            entered.await()
            request.cancelAndJoin()
            assertEquals(listOf("request", "failure"), events.map { it.phase })
            assertEquals("cancelled", events.last().failureKind)
            assertEquals(events.first().requestId, events.last().requestId)
        } finally { client.close() }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun shortThrottleWaitsForServerWithoutClosingGate() = runTest {
        var calls = 0
        val client = CopyMangaClient(HttpClient(MockEngine {
            calls++
            if (calls == 1) respond("""{"code":210,"message":"Request was throttled. Expected available in 2 seconds."}""")
            else respond("""{"code":200}""")
        }), state())
        try {
            client.execute(ApiRequest("/api/v3/comic2/book"))
            assertEquals(2000L, testScheduler.currentTime)
            assertEquals(2, calls)
            assertNull(client.risk.notice.value)
        } finally { client.close() }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun capturedHttp210ThrottleSamplesWaitExactPluralAndSingularSeconds() = runTest {
        var calls = 0
        val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
        val client = CopyMangaClient(HttpClient(MockEngine {
            calls++
            when (calls) {
                1 -> respond(
                    """{"code":210,"message":"Request was throttled. Expected available in 22 seconds.","results":null}""",
                    HttpStatusCode(210, ""),
                    jsonHeaders
                )
                2 -> respond(
                    """{"code":210,"message":"Request was throttled. Expected available in 1 second.","results":null}""",
                    HttpStatusCode(210, ""),
                    jsonHeaders
                )
                else -> respond("""{"code":200,"results":{}}""", HttpStatusCode.OK, jsonHeaders)
            }
        }), state(app = true, token = "synthetic-token"), identity = identity)
        try {
            val ticks = mutableListOf<Long>()
            withContext(ShortThrottleObserver { ticks += it }) {
                client.execute(ApiRequest("/api/v3/comic/yaowushaonvdeninan/chapter2/de3e82e6-b0ac-11f1-a2d1-fa163e02432f"))
            }
            assertEquals(23000L, testScheduler.currentTime)
            assertEquals(3, calls)
            assertEquals((22L downTo 0L).toList() + listOf(1L, 0L), ticks)
            assertNull(client.risk.notice.value)
        } finally { client.close() }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun repeatedThrottleStopsAfterTwoRetries() = runTest {
        var calls = 0
        val client = CopyMangaClient(HttpClient(MockEngine {
            calls++
            respond("busy", HttpStatusCode.TooManyRequests, headersOf("Retry-After", "3"))
        }), state())
        try {
            assertFailsWith<RiskControlException> { client.execute(ApiRequest("/api/v3/comic2/book")) }
            assertEquals(6000L, testScheduler.currentTime)
            assertEquals(3, calls)
        } finally { client.close() }
    }

    @Test fun throttledApiResponseIsNotRecordedAgainAsTransportFailure() = runTest {
        val events = mutableListOf<NetworkDiagnostic>()
        val client = CopyMangaClient(HttpClient(MockEngine {
            respond("""{"code":210,"message":"request was throttled"}""", HttpStatusCode(210, "Throttled"),
                headersOf(HttpHeaders.ContentType, "application/json"))
        }), state(), diagnostics = events::add)
        try {
            assertFailsWith<RiskControlException> { client.execute(ApiRequest("/api/v3/comic2/book")) }
            assertEquals(listOf("request", "response"), events.map { it.phase })
            assertEquals(210, events.last().businessCode)
            assertEquals(events.first().requestId, events.last().requestId)
        } finally { client.close() }
    }

    @Test fun publicResourcesNeverExposeSignedUrlsOrCredentialsInDiagnostics() = runTest {
        val events = mutableListOf<NetworkDiagnostic>()
        val client = CopyMangaClient(HttpClient(MockEngine { respond("image") }), state(), diagnostics = events::add)
        try {
            client.resource("https://cdn.example/book/private-path/image.jpg?signature=private-sign&token=private-token", 100)
            assertEquals(listOf("request", "response"), events.map { it.phase })
            assertEquals(events.first().requestId, events.last().requestId)
            assertEquals("resource", events.first().source)
            assertEquals("guest", events.first().auth)
            assertTrue(events.all { it.query.isEmpty() })
            assertFalse(events.toString().contains("private-"))
            assertEquals("/api/v3/comic/my-book/group/default/chapters",
                diagnosticEndpoint("/api/v3/comic/my-book/group/default/chapters"))
            assertEquals("/api/v3/book/novel/volume/volume-one",
                diagnosticEndpoint("/api/v3/book/novel/volume/volume-one?token=private-token"))
        } finally { client.close() }
    }
    @Test fun shelfSortReachesBothEndpointsAndEveryPageInBothRequestModes() = runTest {
        for (app in listOf(false, true)) for (sort in FavoritesSort.entries) {
            val requests = mutableListOf<Pair<String, Int>>()
            val engine = MockEngine { request ->
                val path = request.url.encodedPath
                val offset = request.url.parameters["offset"]!!.toInt()
                requests += path to offset
                assertEquals(sort.ordering, request.url.parameters["ordering"])
                assertEquals(if (app) "3" else null, request.url.parameters["platform"])
                assertEquals(if (app) null else "true", request.url.parameters["_update"])
                val novel = path.endsWith("/books")
                val limit = if (app) { if (novel) 20 else 18 } else 21
                assertEquals(limit.toString(), request.url.parameters["limit"])
                val row = if (novel) """{"uuid":1,"book":{"path_word":"novel","name":"Novel"}}"""
                    else """{"uuid":1,"comic":{"uuid":"comic","name":"Comic","path_word":"comic","status":0,"last_chapter_id":"chapter","last_chapter_name":"Chapter"}}"""
                respond("""{"code":200,"results":{"offset":$offset,"limit":$limit,"total":${limit + 1},"list":[${row.replace("\"uuid\":1", "\"uuid\":${offset + 1}").replace("\"path_word\":\"comic\"", "\"path_word\":\"comic-$offset\"")}]}}""",
                    headers = headersOf(HttpHeaders.ContentType, "application/json"))
            }
            val client = CopyMangaClient(HttpClient(engine), state(app, "synthetic-token"), identity = identity)
            try {
                assertEquals(2, PortableMangaRepository(client).getFavoriteComics(sort).getOrThrow().size)
                val novels = PortableNovelShelfRepository(client)
                val first = novels.list(0, sort).getOrThrow()
                assertNull(novels.list(first.nextOffset, sort).exceptionOrNull())
                assertEquals(listOf("/api/v3/member/collect/comics" to 0,
                    "/api/v3/member/collect/comics" to if (app) 18 else 21,
                    "/api/v3/member/collect/books" to 0,
                    "/api/v3/member/collect/books" to 1), requests)
            } finally { client.close() }
        }
    }

    private val identity=object:PortableOfficialIdentity {
        override val tapString="test-only-not-a-production-secret"
        override val loginDate="2026-10-14 12:00:00.000Z"
        override fun dateHeader()="2026.10.14"
        override fun resolve(settings:OfficialAppSettings)=settings.copy(pseudoId="stablePseudoId00",umString="0123456789abcdef0123456789abcdef",device="test-device",deviceInfo="test-model",buildTime="2025.05.22")
    }
    private fun state(app:Boolean=false,token:String="")=PortableNetworkState(NetworkSnapshot(settings=NetworkSettings(webDeviceId="0123456789ABCDEFGHJK",requestMode=if(app)RequestMode.OFFICIAL_APP else RequestMode.WEB),webSession=PortableSession(token),appSession=PortableSession(token)))
    @Test fun officialDownloadAllowsOmittedBanFlagWithoutReplayingAuthorization() = runTest {
        var calls = 0
        val engine = MockEngine { request ->
            calls++
            assertEquals("/api/v3/comic/book/chapter2download/chapter", request.url.encodedPath)
            respond("""{"code":200,"results":{"is_lock":false,"is_login":true,"day_downloads":9,"chapter":{"uuid":"chapter","size":1,"contents":[{"url":"https://test.invalid/page.jpg"}],"words":[0]}}}""",
                headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val client = CopyMangaClient(HttpClient(engine), state(true, "synthetic-token"), identity = identity)
        try {
            val result = assertNotNull(OfficialDownloadApiService(client).chapter("book", "chapter", "Token synthetic-token").body()?.results)
            assertFalse(result.isBanned)
            assertTrue(result.isLogin == true)
            assertEquals("chapter", result.chapter?.uuid)
            assertEquals(1, calls)
        } finally { client.close() }
    }

    @Test fun officialChapterStillRejectsExplicitBanAndLockFlags() = runTest {
        for (flags in listOf("\"is_lock\":false,\"is_banned\":true", "\"is_lock\":true,\"is_banned\":false")) {
            val engine = MockEngine {
                respond("""{"code":200,"results":{$flags,"chapter":{"uuid":"chapter","size":1,"contents":[{"url":"https://test.invalid/page.jpg"}],"words":[0]}}}""",
                    headers = headersOf(HttpHeaders.ContentType, "application/json"))
            }
            val client = CopyMangaClient(HttpClient(engine), state(true, "synthetic-token"), identity = identity)
            try {
                val result = PortableOfficialAppContentSource(client).chapter("book", "chapter")
                assertTrue(result.isFailure)
                assertEquals("章节暂不可阅读", result.exceptionOrNull()?.message)
            } finally { client.close() }
        }
    }

    @Test fun novelCommentWritesMatchCapturedModesAndKeepClickedReplyId() = runTest {
        for (app in listOf(false, true)) {
            val replies = listOf("", "synthetic-child-reply-id")
            var calls = 0
            val engine = MockEngine { request ->
                assertEquals("/api/v3/member/bookcomment", request.url.encodedPath)
                assertEquals(HttpMethod.Post, request.method)
                assertEquals(if (app) "3" else null, request.url.parameters["platform"])
                assertNull(request.url.parameters["_update"])
                val body = (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
                val form = parseQueryString(body)
                assertEquals("synthetic-book", form["book_id"])
                assertEquals("synthetic comment + & reply_id=", form["comment"])
                val reply = replies[calls++]
                if (reply.isEmpty()) assertTrue(if (app) "reply_id" in body.split('&') else "reply_id=" in body.split('&'))
                else assertEquals(reply, form["reply_id"])
                assertNull(form["_update"])
                assertEquals("Token synthetic-token", request.headers["Authorization"])
                if (app) {
                    assertEquals(identity.tapString, form["tapString"])
                    assertEquals("Token synthetic-token", form["authorization"])
                    assertNotNull(request.headers["X-auth-signature"])
                } else {
                    assertNull(form["tapString"])
                    assertNull(form["platform"])
                }
                respond("""{"code":200,"results":null}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
            }
            val client = CopyMangaClient(HttpClient(engine), state(app, "synthetic-token"), identity = identity)
            try {
                val repository = PortableCommentRepository(client)
                for (reply in replies) repository.postComment(
                    CommentTarget(CommentKind.NOVEL, "synthetic-book"),
                    "synthetic comment + & reply_id=", reply
                ).getOrThrow()
                assertEquals(2, calls)
            } finally { client.close() }
        }
    }

    @Test fun novelBareReplyEncodingIsLimitedToCapturedWrite() {
        val body = "comment=reply_id%3D&reply_id=&book_id=synthetic"
        assertEquals("comment=reply_id%3D&reply_id&book_id=synthetic",
            NovelCommentFormPolicy.encodeAppTopLevelReply("POST", "/api/v3/member/bookcomment", body))
        assertEquals("comment=reply_id%3D&reply_id&book_id=synthetic",
            NovelCommentFormPolicy.encodeAppTopLevelReply("POST", "/api/v3/member/comment", body))
        assertEquals(body, NovelCommentFormPolicy.encodeAppTopLevelReply("GET", "/api/v3/member/bookcomment", body))
    }

    @Test fun webHeadersAndSearchPageWindowMatchUpstream()=runTest {
        val engine=MockEngine { request ->
            assertEquals("api.copy5000.com",request.url.host);assertEquals("1",request.headers["platform"])
            assertEquals("0123456789ABCDEFGHJK", request.headers["device"])
            assertEquals(CopyMangaNetworkConfig.WEB_API_USER_AGENT,request.headers["User-Agent"])
            assertEquals("2026.12.25",request.headers["version"]);assertEquals("author",request.url.parameters["q_type"])
            assertEquals("hello world",request.url.parameters["q"]);assertNull(request.headers["Authorization"])
            respond("""{"code":200,"results":{"list":[],"total":0,"limit":20,"offset":0}}""",headers=headersOf(HttpHeaders.ContentType,"application/json"))
        }
        val client=CopyMangaClient(HttpClient(engine),state())
        // QueryType wire values are delegated to the original enum's toString contract.
        val response=MangaApiService(client).search(query="hello world",queryType=QueryType.AUTHOR)
        assertEquals(200,response.body()?.code);client.close()
    }
    @Test fun webApiIdentityAppliesToCustomHostsLoginAndMemberWithoutBrowserHeaders()=runTest {
        val observed=mutableListOf<String>()
        val device = "0123456789ABCDEFGHJK"
        val engine=MockEngine { request ->
            observed+=request.url.host
            assertEquals(listOf(device), request.headers.getAll("device"))
            assertEquals(listOf(CopyMangaNetworkConfig.WEB_API_USER_AGENT),request.headers.getAll("User-Agent"))
            assertNull(request.headers["Sec-Fetch-Mode"])
            assertNull(request.headers["Cookie"])
            if(request.url.encodedPath=="/api/v3/login")assertNull(request.headers["Authorization"])
            else assertEquals("Token synthetic-token",request.headers["Authorization"])
            respond("""{"code":200,"results":{}}""")
        }
        val settings=NetworkSettings(requestMode=RequestMode.WEB,apiHost="custom-api.example",wwwHost="custom-www.example",loginHost="custom-login.example")
        val state=PortableNetworkState(NetworkSnapshot(settings=settings.copy(webDeviceId = device),webSession=PortableSession("synthetic-token")))
        val client=CopyMangaClient(HttpClient(engine),state)
        try {
            client.raw(ApiRequest("/api/v3/member/info",headers=CopyMangaNetworkConfig.apiHeaders()+mapOf("user-agent" to "obsolete")))
            client.raw(ApiRequest("/api/v3/login",method="POST",form=listOf("username" to "synthetic"),headers=CopyMangaNetworkConfig.noAuthApiHeaders()))
            assertEquals(listOf("custom-api.example","custom-login.example"),observed)
        }finally{client.close()}
    }

    @Test fun wwwDetailAndReaderHtmlReceiveSourceBrowserNavigationHeaders()=runTest {
        var calls=0
        val engine=MockEngine { request ->
            calls++
            assertEquals("custom-www.example",request.url.host)
            assertNull(request.headers["device"])
            assertEquals(RESOURCE_USER_AGENT,request.headers["User-Agent"])
            assertEquals(RESOURCE_LANGUAGE,request.headers["Accept-Language"])
            assertNull(request.headers["Authorization"])
            assertEquals("webp=1",request.headers["Cookie"])
            assertNull(request.headers["X-auth-signature"])
            if(request.url.encodedPath.startsWith("/comic/")) {
                assertTrue(request.headers["Accept"].orEmpty().startsWith("text/html,"))
                assertEquals("navigate",request.headers["Sec-Fetch-Mode"])
                assertEquals("document",request.headers["Sec-Fetch-Dest"])
                assertEquals("?1",request.headers["Sec-Fetch-User"])
                assertEquals("1",request.headers["Upgrade-Insecure-Requests"])
                assertTrue(request.headers["sec-ch-ua"].orEmpty().contains("Chromium"))
            }else {
                assertNull(request.headers["Sec-Fetch-Mode"])
                assertEquals("*/*",request.headers["Accept"])
            }
            respond("<html>content</html>")
        }
        val state=PortableNetworkState(NetworkSnapshot(settings=NetworkSettings(requestMode=RequestMode.WEB,wwwHost="custom-www.example"),webSession=PortableSession("synthetic-token")))
        val client=CopyMangaClient(HttpClient(engine),state)
        try {
            val api=MangaApiService(client,www=true)
            api.getComicHtml("book");api.getChapterHtml("book","chapter")
            client.raw(ApiRequest("/comicdetail/book/chapters",www=true,headers=CopyMangaNetworkConfig.chapterCatalogHeaders("book","synthetic")))
            assertEquals(3,calls)
        }finally{client.close()}
    }

    @Test fun officialHeadersRewriteAndRepeatedIdsArePreserved()=runTest {
        val events=mutableListOf<NetworkDiagnostic>()
        val engine=MockEngine { request ->
            assertEquals("api.copy202601.com",request.url.host);assertEquals("3",request.url.parameters["platform"])
            assertEquals("COPY/3.1.2",request.headers["User-Agent"])
            assertEquals(listOf("test-device"), request.headers.getAll("device"))
            assertEquals("3.1.2",request.headers["version"])
            assertEquals("86",request.headers["versioncode"])
            assertEquals("com.copymanga.app-3.1.2",request.headers["referer"])
            assertNull(request.url.parameters["_update"]);assertNull(request.headers["Origin"])
            assertEquals("Token token-for-test",request.headers["Authorization"])
            val timestamp=requireNotNull(request.headers["X-auth-timestamp"])
            assertEquals(ProtocolCrypto.hex(ProtocolCrypto.hmacSha256(identity.tapString.encodeToByteArray(),timestamp.encodeToByteArray())),request.headers["X-auth-signature"])
            val body=(request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            val form=parseQueryString(body)
            assertEquals(listOf("10","20"),form.getAll("ids"));assertEquals(identity.tapString,form["tapString"])
            assertEquals("Token token-for-test",form["authorization"])
            assertEquals("3.1.2",form["version"])
            assertEquals("86",form["versionCode"])
            assertEquals("COPY/3.1.2",form["userAgent"])
            assertEquals("com.copymanga.app-3.1.2",form["referer"])
            respond("""{"code":200,"results":[10,20]}""",headers=headersOf(HttpHeaders.ContentType,"application/json"))
        }
        val client=CopyMangaClient(HttpClient(engine),state(true,"token-for-test"),identity=identity,nowMillis={1234000},diagnostics=events::add)
        assertEquals(200,MemberWriteApiService(client).removeFavorites(listOf(10,20),"Token token-for-test").body()?.code)
        assertEquals(listOf("request","response"),events.map{it.phase})
        assertFalse(events.toString().contains("token-for-test"));assertFalse(events.toString().contains(identity.tapString));client.close()
    }
    @Test fun importedLegacyIdentityCannotRestoreOldRequestVersion() = runTest {
        var calls = 0
        val imported = AppCredentialIdentity("3.1.1", "85", "synthetic-pseudo", "synthetic-um",
            "synthetic-device", "synthetic-info", "2025.05.22")
        val engine = MockEngine { request ->
            calls++
            assertEquals("3.1.2", request.headers["version"])
            assertEquals("86", request.headers["versioncode"])
            assertEquals("COPY/3.1.2", request.headers["User-Agent"])
            assertEquals("com.copymanga.app-3.1.2", request.headers["referer"])
            val form = parseQueryString((request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
            assertEquals("3.1.2", form["version"])
            assertEquals("86", form["versionCode"])
            assertEquals("COPY/3.1.2", form["userAgent"])
            assertEquals("com.copymanga.app-3.1.2", form["referer"])
            respond("""{"code":200,"results":null}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val client = CopyMangaClient(HttpClient(engine), state(true, "synthetic-token"), identity = identity)
        try {
            client.raw(ApiRequest("/api/v3/member/roast", method = "POST",
                form = listOf("chapter_id" to "synthetic", "roast" to "synthetic"), appIdentity = imported))
            assertEquals(1, calls)
        } finally { client.close() }
    }

    @Test fun officialEmptyReadNeverFallsBackToWeb()=runTest {
        var calls=0;val engine=MockEngine{calls++;respond("""{"code":200,"results":null}""")}
        val client=CopyMangaClient(HttpClient(engine),state(true),identity=identity)
        assertFailsWith<IllegalStateException>{client.raw(ApiRequest("/api/v3/h5/homeIndex"))};assertEquals(1,calls);client.close()
    }
    @Test fun riskStopsLaterRequestsAndUserCanResume()=runTest {
        var calls=0;val engine=MockEngine{calls++;respond("""{"code":210,"message":"slow down"}""")}
        val client=CopyMangaClient(HttpClient(engine),state())
        repeat(2){assertFailsWith<RiskControlException>{client.raw(ApiRequest("/api/v3/comics"))}}
        assertEquals(1,calls);assertEquals("slow down",client.risk.notice.value?.reason)
        client.risk.resumeByUser();assertFailsWith<RiskControlException>{client.raw(ApiRequest("/api/v3/comics"))};assertEquals(2,calls);client.close()
    }
    @Test fun throttledChapterAndCommentsStayStoppedUntilCooldownExpires()=runTest {
        var now=0L;var calls=0
        val gate=PortableRiskControlGate(nowMillis={now})
        val client=CopyMangaClient(HttpClient(MockEngine { calls++;respond("""{"code":210,"message":"Request was throttled"}""") }),state(token="fixture-token"),gate)
        try {
            repeat(20) { index ->
                assertFailsWith<RiskControlException> { client.raw(ApiRequest(if(index%2==0) "/api/v3/comic/book/chapter2/chapter" else "/api/v3/roasts")) }
            }
            assertEquals(1,calls)
            now=3_599_999;assertFalse(gate.resumeIfExpired())
            assertFailsWith<RiskControlException> { client.raw(ApiRequest("/api/v3/roasts")) };assertEquals(1,calls)
            now=3_600_000;assertTrue(gate.resumeIfExpired())
            assertFailsWith<RiskControlException> { client.raw(ApiRequest("/api/v3/roasts")) };assertEquals(2,calls)
        } finally { client.close() }
    }
    @Test fun validation210DoesNotCloseRiskGate()=runTest {
        val engine=MockEngine{respond("""{"code":210,"message":"评论长度为3-200"}""")}
        val client=CopyMangaClient(HttpClient(engine),state(token="test"))
        assertFailsWith<ApiException>{client.raw(ApiRequest("/api/v3/member/comment",method="POST",form=listOf("comment" to "hi")))}
        assertNull(client.risk.notice.value);client.close()
    }
    @Test fun unavailableComicKeepsTheOriginalReasonAndAllowsTheNextRequest() = runTest {
        val traditional = "該作品已下架或已合并入其他同系列作品。【您可以用作品名稱搜索，找到合并后的作品集】"
        val simplified = "该作品已合并入其他同系列作品"
        for ((app, status, reason) in listOf(
            Triple(true, HttpStatusCode(210, "Unavailable"), traditional),
            Triple(false, HttpStatusCode.OK, simplified)
        )) {
            val requests = mutableListOf<String>()
            val engine = MockEngine { request ->
                val path = request.url.encodedPath
                requests += path
                if (path.endsWith("/missing")) respond("""{"code":210,"message":"$reason"}""", status)
                else respond("""{"code":200,"results":{}}""")
            }
            val client = CopyMangaClient(HttpClient(engine), state(app), identity = identity)
            try {
                val error = assertFailsWith<ComicUnavailableException> {
                    if (app) {
                        // 已下载章节会尝试补齐上下章信息。作品已下架时无需再请求分组分页。
                        val metadata = PortableComicMetadataRepository(client, scope = backgroundScope)
                        PortableMangaRepository(client, metadata = metadata)
                            .getChapterInfo("missing", "chapter", "default").getOrThrow()
                    } else {
                        client.execute(ApiRequest("/api/v3/comic2/missing"))
                    }
                }
                assertEquals(reason, error.message)
                assertNull(client.risk.notice.value)
                client.results(ApiRequest("/api/v3/comic2/available"))
                assertEquals(listOf("/api/v3/comic2/missing", "/api/v3/comic2/available"), requests)
            } finally { client.close() }
        }
    }

    @Test fun aComicDetailRouteAndAnUnrelatedBusinessMessageCannotExemptThrottling() = runTest {
        val removed = "该作品已下架"
        for ((path, status, reason) in listOf(
            Triple("/api/v3/comic2/book", HttpStatusCode.OK, "Request was throttled"),
            Triple("/api/v3/comics", HttpStatusCode.OK, removed),
            Triple("/api/v3/comic2/book", HttpStatusCode.TooManyRequests, removed)
        )) {
            val engine = MockEngine { respond("""{"code":210,"message":"$reason"}""", status) }
            val client = CopyMangaClient(HttpClient(engine), state())
            try {
                assertFailsWith<RiskControlException> { client.execute(ApiRequest(path)) }
                assertNotNull(client.risk.notice.value)
            } finally { client.close() }
        }
    }
    @Test fun redirectsAndUnauthenticatedMemberRequestsDoNotReplay()=runTest {
        var calls=0;val engine=MockEngine{calls++;respond("",HttpStatusCode.Found,headersOf(HttpHeaders.Location,"https://other.example/"))}
        val client=CopyMangaClient(HttpClient(engine),state())
        assertFailsWith<IllegalStateException>{client.raw(ApiRequest("/api/v3/member/info"))};assertEquals(0,calls)
        assertFailsWith<ApiException>{client.raw(ApiRequest("/api/v3/register",method="POST",form=listOf("username" to "test")))};assertEquals(1,calls);client.close()
    }
    @Test fun generationChangeCancelsInFlightResponse()=runTest {
        val started=CompletableDeferred<Unit>();val release=CompletableDeferred<Unit>()
        val engine=MockEngine{started.complete(Unit);release.await();respond("""{"code":200,"results":{}}""")}
        val state=state();val client=CopyMangaClient(HttpClient(engine),state)
        val call=async{client.raw(ApiRequest("/api/v3/comics"))};started.await();state.update{it.copy(settings=it.settings.copy(apiHost="new.example"))};release.complete(Unit)
        assertFailsWith<CancellationException>{call.await()};client.close()
    }
    @Test fun externalResourcesReceiveNoCredentials()=runTest {
        val engine=MockEngine{request->assertEquals("cdn.example",request.url.host);assertNull(request.headers["Authorization"]);assertNull(request.headers["Cookie"]);assertNull(request.headers["X-auth-signature"]);respond("image")}
        val client=CopyMangaClient(HttpClient(engine),state(true,"secret"),identity=identity)
        assertEquals("image",client.resource("https://cdn.example/page.jpg",1024).decodeToString());client.close()
    }
    @Test fun manualProxyDoesNotSilentlyUseDirectConnection()=runTest {
        var calls=0;val engine=MockEngine{calls++;respond("unused")}
        val state=PortableNetworkState(NetworkSnapshot(settings=NetworkSettings(proxyMode=ProxyMode.MANUAL,proxyAddress="http://127.0.0.1:1234")))
        val client=CopyMangaClient(HttpClient(engine),state)
        assertFailsWith<IllegalArgumentException>{client.raw(ApiRequest("/api/v3/comics"))};assertEquals(0,calls);client.close()
    }
    @Test fun rememberingPasswordWithoutSecureStorageFailsBeforeLogin()=runTest {
        var calls=0;val engine=MockEngine{calls++;respond("unused")};val client=CopyMangaClient(HttpClient(engine),state())
        val users=PortableUserRepository(client)
        assertTrue(users.loginWithOptions("testuser","testpassword",true,true,0).isFailure);assertEquals(0,calls);client.close()
    }
    @Test fun changingProxySettingsRebuildsEngineAndBoundCloneKeepsBinding()=runTest {
        val configured=mutableListOf<ProxyMode>();val requests=mutableListOf<String>()
        fun clientFor(label:String)=HttpClient(MockEngine{requests+=label;respond("{\"code\":200,\"results\":{}}")})
        val state=state()
        val client=CopyMangaClient(clientFor("unused"),state,proxy=PortableProxyPolicy{},engineProvider={settings->configured+=settings.proxyMode;clientFor(settings.proxyMode.name)})
        client.raw(ApiRequest("/api/v3/comics"))
        state.update{it.copy(settings=it.settings.copy(proxyMode=ProxyMode.DIRECT))}
        client.raw(ApiRequest("/api/v3/comics"))
        val bound=client.withEngineClient(clientFor("bound"),PortableProxyPolicy{})
        bound.raw(ApiRequest("/api/v3/comics"))
        assertEquals(listOf(ProxyMode.SYSTEM,ProxyMode.DIRECT),configured)
        assertEquals(listOf("SYSTEM","DIRECT","bound"),requests)
        bound.close();client.close()
    }
    @Test fun wwwCookiesRespectPathAndDoNotReachApi()=runTest {
        var calls=0
        val engine=MockEngine { request ->
            calls++
            when(calls) {
                1->{assertEquals("webp=1", request.headers["Cookie"]);respond("{\"code\":200,\"results\":{}}",headers=headersOf(HttpHeaders.SetCookie,"site=abc; Path=/comic; Secure"))}
                2->{assertEquals("site=abc; webp=1",request.headers["Cookie"]);respond("{\"code\":200,\"results\":{}}")}
                3->{assertEquals("webp=1",request.headers["Cookie"]);respond("{\"code\":200,\"results\":{}}")}
                else->{assertNull(request.headers["Cookie"]);respond("{\"code\":200,\"results\":{}}")}
            }
        }
        val client=CopyMangaClient(HttpClient(engine),state())
        client.raw(ApiRequest("/comic/book",www=true))
        client.raw(ApiRequest("/comic/book/chapter/id",www=true))
        client.raw(ApiRequest("/h5",www=true))
        client.raw(ApiRequest("/api/v3/comics"))
        assertEquals(4,calls);client.close()
    }

    @Test fun retiredBoundClientFailsBeforeOpeningAnyConnection()=runTest {
        var calls=0
        val source=HttpClient(MockEngine{calls++;respond("unused")})
        val state=state();val client=CopyMangaClient(source,state)
        val bound=client.withEngineClient(source,generation=state.snapshot.generation)
        state.update{it.copy(settings=it.settings.copy(apiHost="changed.example"))}
        assertFailsWith<IllegalStateException>{bound.raw(ApiRequest("/api/v3/comics"))}
        assertFailsWith<IllegalStateException>{bound.resource("https://cdn.example/image",1024)}
        assertEquals(0,calls)
        state.awaitRetiredRequests(state.snapshot.generation)
        bound.close();client.close();source.close()
    }

    @Test fun resourceLimitStopsStreamingBeforeEntireBodyIsBuffered()=runTest {
        val channel=ByteChannel(autoFlush=true)
        // Ktor 3.6 ByteChannel buffers 1 MiB before applying backpressure. A body of
        // exactly that size can be fully produced before the reader gets scheduled,
        // even when the response is streamed correctly. Exceed that transport buffer.
        val totalBytes=8*1024*1024
        var produced=0
        val producer=backgroundScope.launch {
            try {
                repeat(totalBytes/1024) { channel.writeFully(ByteArray(1024));produced+=1024 }
            } catch(_:Exception) { /* Reader cancellation is expected when the size limit is reached. */ }
            finally { channel.close() }
        }
        val engine=HttpClient(MockEngine(MockEngineConfig().apply {
            dispatcher=StandardTestDispatcher(testScheduler)
            addHandler { respond(channel) }
        }))
        val client=CopyMangaClient(engine,state())
        try {
            val failure=assertFailsWith<IllegalStateException>{client.resource("https://cdn.example/oversized.jpg",64)}
            assertEquals("响应超过大小限制",failure.message)
            // Join without cancelling: the bounded reader must close the channel and
            // release the blocked producer itself, rather than relying on test cleanup.
            producer.join()
            assertNotNull(channel.closedCause,"The bounded reader must cancel the oversized response")
            assertTrue(produced<totalBytes,"An oversized response must stop before downloading its entire body")
        } finally {
            producer.cancelAndJoin();client.close();engine.close()
        }
    }

}
