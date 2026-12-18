package dev.silkagent.app.core.transport

import dev.silkagent.app.core.model.ProviderConfig
import dev.silkagent.app.core.model.ProviderProtocol
import dev.silkagent.app.core.model.StreamChunk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class AgentTransportTest {

    private data class ObservedRequest(
        val url: String,
        val provider: String?,
        val authorization: String?,
        val model: String,
    )

    private fun response(
        request: Request,
        status: Int = 200,
        body: String,
        contentType: String = "text/event-stream; charset=utf-8",
    ): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(status)
        .message(if (status in 200..299) "OK" else "Failure")
        .body(body.toResponseBody(contentType.toMediaType()))
        .build()

    private fun observeRequest(request: Request): ObservedRequest {
        val buffer = Buffer()
        request.body?.writeTo(buffer)
        val json = kotlinx.serialization.json.Json.parseToJsonElement(buffer.readUtf8()).jsonObject
        val model = json["model"]?.jsonPrimitive?.content.orEmpty()
        return ObservedRequest(
            url = request.url.toString(),
            provider = request.header("X-Provider"),
            authorization = request.header("Authorization"),
            model = model,
        )
    }

    private fun config(
        protocol: ProviderProtocol = ProviderProtocol.OPENAI_COMPATIBLE,
        baseUrl: String = "https://provider.example/v1",
        providerKey: String = "test-key",
        model: String = "shared-model",
        customHeaders: String = "",
    ) = ProviderConfig(
        protocol = protocol,
        baseUrl = baseUrl,
        apiKey = providerKey,
        model = model,
        customHeaders = customHeaders,
    )

    @Test
    fun defaultClientBoundsSilentStreamsAndDisablesAutomaticRetry() {
        val client = TransportRegistry.defaultOkHttpClient()

        assertEquals(120_000, client.readTimeoutMillis)
        assertFalse(client.retryOnConnectionFailure)
    }

    @Test
    fun streamPostDoesNotAutomaticallyFollowRedirects() = runBlocking {
        val requestedUrls = CopyOnWriteArrayList<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                requestedUrls += request.url.toString()
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(307)
                    .message("Temporary Redirect")
                    .header("Location", "https://redirect.example/v1/chat/completions")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val result = runCatching { TransportRegistry(client).streamChat(config(), emptyList()).toList() }

        assertTrue(result.exceptionOrNull() is ProviderTransportException)
        assertEquals(listOf("https://provider.example/v1/chat/completions"), requestedUrls)
    }

    @Test
    fun endpointPathsAreAppendedBeforeQueryAndModelsEndpointIsIdempotent() {
        assertEquals(
            "https://api.example/v1/chat/completions?tenant=alpha",
            EndpointResolver.resolveChatEndpoint(
                "https://api.example/v1?tenant=alpha",
                "",
                "/chat/completions",
            ),
        )
        assertEquals(
            "https://api.example/v1/models?tenant=alpha",
            EndpointResolver.resolveModelsEndpoint("https://api.example/v1/chat/completions?tenant=alpha"),
        )
        assertEquals(
            "https://api.example/v1/models",
            EndpointResolver.resolveModelsEndpoint("https://api.example/v1/models/"),
        )
    }

    @Test
    fun sameModelIdUsesTheSelectedProvidersEndpointAndHeaders() = runBlocking {
        val observed = CopyOnWriteArrayList<ObservedRequest>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                observed += observeRequest(chain.request())
                response(chain.request(), body = "data: [DONE]\n\n")
            }
            .build()
        val transport = TransportRegistry(client)

        val providers = listOf(
            config(baseUrl = "https://alpha.example/v1", providerKey = "test-alpha", customHeaders = "X-Provider: alpha"),
            config(baseUrl = "https://beta.example/v2", providerKey = "test-beta", customHeaders = "X-Provider: beta"),
        )
        providers.forEach { provider ->
            assertEquals(listOf(StreamChunk.Done), transport.streamChat(provider, emptyList()).toList())
        }

        assertEquals(
            listOf(
                ObservedRequest("https://alpha.example/v1/chat/completions", "alpha", "Bearer test-alpha", "shared-model"),
                ObservedRequest("https://beta.example/v2/chat/completions", "beta", "Bearer test-beta", "shared-model"),
            ),
            observed,
        )
    }

    @Test
    fun allProviderProtocolsRequireTheirOwnExplicitStreamTerminator() = runBlocking {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val body = when (chain.request().url.encodedPath.substringAfterLast('/')) {
                    "responses" -> "event: response.completed\ndata: {\"type\":\"response.completed\"}\n\n"
                    "messages" -> "data: {\"type\":\"message_stop\"}\n\n"
                    else -> "data: [DONE]\n\n"
                }
                response(chain.request(), body = body)
            }
            .build()
        val transport = TransportRegistry(client)
        val protocols = listOf(
            ProviderProtocol.OPENAI_COMPATIBLE,
            ProviderProtocol.OPENAI_RESPONSES,
            ProviderProtocol.ANTHROPIC,
            ProviderProtocol.ANTIGRAVITY_GATEWAY,
        )

        for (protocol in protocols) {
            val chunks = transport.streamChat(config(protocol = protocol), emptyList()).toList()
            assertEquals(protocol.name, StreamChunk.Done, chunks.last())
        }
    }

    @Test
    fun unexpectedEofIsAnInterruptedStreamNotSuccessfulDone() = runBlocking {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                response(
                    chain.request(),
                    body = "data: {\"choices\":[{\"delta\":{\"content\":\"partial\"}}]}\n\n",
                )
            }
            .build()

        val error = runCatching {
            TransportRegistry(client).streamChat(config(), emptyList()).toList()
        }.exceptionOrNull() as? ProviderTransportException

        assertNotNull(error)
        assertEquals(ProviderErrorCategory.STREAM_INTERRUPTED, error?.category)
    }

    @Test
    fun httpAndTimeoutFailuresAreClassifiedWithoutEchoingResponseSecrets() = runBlocking {
        val secret = "test-private-marker"
        val notFoundClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                response(chain.request(), status = 404, body = "upstream echoed $secret")
            }
            .build()
        val notFound = runCatching {
            TransportRegistry(notFoundClient).streamChat(config(), emptyList()).toList()
        }.exceptionOrNull() as? ProviderTransportException

        assertNotNull(notFound)
        assertEquals(ProviderErrorCategory.ENDPOINT_OR_MODEL, notFound?.category)
        assertTrue(notFound?.message.orEmpty().contains("HTTP 404"))
        assertTrue(notFound?.message.orEmpty().contains("无法区分"))
        assertFalse(notFound?.message.orEmpty().contains(secret) == true)

        val timeoutClient = OkHttpClient.Builder()
            .addInterceptor { throw SocketTimeoutException("upstream echoed $secret") }
            .build()
        val timedOut = runCatching {
            TransportRegistry(timeoutClient).streamChat(config(), emptyList()).toList()
        }.exceptionOrNull() as? ProviderTransportException

        assertNotNull(timedOut)
        assertEquals(ProviderErrorCategory.NETWORK_TIMEOUT, timedOut?.category)
        assertFalse(timedOut?.message.orEmpty().contains(secret) == true)
    }

    @Test
    fun delayedModelCatalogResponsesStayBoundToTheirProviderConfig() = runBlocking {
        val alphaStarted = CompletableDeferred<Unit>()
        val releaseAlpha = CountDownLatch(1)
        val observed = CopyOnWriteArrayList<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                observed += request.url.toString()
                val model = if (request.url.host == "alpha.example") {
                    alphaStarted.complete(Unit)
                    releaseAlpha.await(2, TimeUnit.SECONDS)
                    "alpha-model"
                } else {
                    releaseAlpha.countDown()
                    "beta-model"
                }
                response(
                    request,
                    body = "{\"data\":[{\"id\":\"$model\"}]}",
                    contentType = "application/json",
                )
            }
            .build()
        val transport = TransportRegistry(client)
        val alphaRequest = async {
            transport.fetchModels(config(baseUrl = "https://alpha.example/v1")).getOrThrow()
        }

        try {
            withTimeout(5_000) { alphaStarted.await() }
            val betaModels = transport.fetchModels(config(baseUrl = "https://beta.example/v2")).getOrThrow()
            assertEquals(listOf("beta-model"), betaModels)
            assertEquals(listOf("alpha-model"), alphaRequest.await())
            assertEquals(
                listOf("https://alpha.example/v1/models", "https://beta.example/v2/models"),
                observed,
            )
        } finally {
            releaseAlpha.countDown()
        }
    }

    @Test
    fun modelCatalogAuthenticationFailureIsActionableAndRedacted() = runBlocking {
        val secret = "test-private-marker"
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                response(chain.request(), status = 401, body = "echo $secret", contentType = "application/json")
            }
            .build()

        val failure = TransportRegistry(client).fetchModels(config()).exceptionOrNull()

        assertTrue(failure is ProviderTransportException)
        assertEquals(ProviderErrorCategory.AUTHENTICATION, (failure as ProviderTransportException).category)
        assertTrue(failure.message.orEmpty().contains("API Key"))
        assertFalse(failure.message.orEmpty().contains(secret))
    }

    @Test
    fun structured404CodesDistinguishModelAndEndpointFromAmbiguousNotFound() = runBlocking {
        val cases = listOf(
            "model_not_found" to ProviderErrorCategory.MODEL_UNAVAILABLE,
            "endpoint_not_found" to ProviderErrorCategory.ENDPOINT_PATH,
            "unknown_resource" to ProviderErrorCategory.ENDPOINT_OR_MODEL,
        )

        for ((code, expectedCategory) in cases) {
            val client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    response(
                        chain.request(),
                        status = 404,
                        body = "{\"error\":{\"code\":\"$code\",\"message\":\"private response detail\"}}",
                        contentType = "application/json",
                    )
                }
                .build()
            val error = TransportRegistry(client).fetchModels(config()).exceptionOrNull() as? ProviderTransportException

            assertNotNull(code, error)
            assertEquals(code, expectedCategory, error?.category)
            assertFalse(code, error?.message.orEmpty().contains("private response detail"))
        }
    }

    @Test
    fun providerErrorEventsFailWithoutEchoingSensitivePayloads() = runBlocking {
        val secret = "test-private-marker"
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val body = when (chain.request().url.encodedPath.substringAfterLast('/')) {
                    "responses" -> "data: {\"type\":\"response.failed\",\"error\":{\"message\":\"$secret\"}}\n\n"
                    "messages" -> "data: {\"type\":\"error\",\"error\":{\"message\":\"$secret\"}}\n\n"
                    else -> "data: {\"error\":{\"message\":\"$secret\"}}\n\n"
                }
                response(chain.request(), body = body)
            }
            .build()
        val transport = TransportRegistry(client)

        for (protocol in listOf(
            ProviderProtocol.OPENAI_COMPATIBLE,
            ProviderProtocol.OPENAI_RESPONSES,
            ProviderProtocol.ANTHROPIC,
            ProviderProtocol.ANTIGRAVITY_GATEWAY,
        )) {
            val error = runCatching {
                transport.streamChat(config(protocol = protocol), emptyList()).toList()
            }.exceptionOrNull() as? ProviderTransportException
            assertNotNull(protocol.name, error)
            assertEquals(protocol.name, ProviderErrorCategory.UPSTREAM, error?.category)
            assertFalse(protocol.name, error?.message.orEmpty().contains(secret))
        }
    }

    @Test
    fun interleavedOpenAiFragmentsKeepRealCallIdsAcrossCompatibleBridges() = runBlocking {
        val body = """
            data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"first","function":{"name":"alpha","arguments":"{"}},{"index":1,"id":"second","function":{"name":"beta","arguments":"{"}}]}}]}
            data: {"choices":[{"delta":{"tool_calls":[{"index":1,"function":{"arguments":"\"b\":2}"}}]}}]}
            data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"a\":1}"}}]}}]}
            data: [DONE]
        """.trimIndent()
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), body = body) }.build()
        val transport = TransportRegistry(client)
        for (protocol in listOf(ProviderProtocol.OPENAI_COMPATIBLE, ProviderProtocol.OPENAI_RESPONSES, ProviderProtocol.ANTIGRAVITY_GATEWAY)) {
            val chunks = transport.streamChat(config(protocol), emptyList()).toList()
            val calls = chunks.filterIsInstance<StreamChunk.ToolCallDelta>()
            assertEquals(listOf("first", "second", "second", "first"), calls.map { it.id })
            val arguments = calls.groupBy { it.id }.mapValues { (_, deltas) -> deltas.joinToString("") { it.argumentsDelta } }
            assertEquals(mapOf("first" to "{\"a\":1}", "second" to "{\"b\":2}"), arguments)
            assertEquals(StreamChunk.Done, chunks.last())
        }
    }

    private fun burstBody(count: Int): String = buildString {
        repeat(count) { append("data: {\"choices\":[{\"delta\":{\"content\":\"$it\"}}]}\n\n") }
        append("data: [DONE]\n\n")
    }

    @Test
    fun slowCollectorReceivesEveryChunkInOrderAfterBufferFills() = runBlocking {
        val body = burstBody(512)
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), body = body) }.build()
        val received = mutableListOf<StreamChunk>()
        withTimeout(10_000) {
            TransportRegistry(client).streamChat(config(), emptyList()).buffer(0).collect { chunk ->
                if (received.isEmpty()) delay(100)
                received.add(chunk)
            }
        }
        assertEquals((0 until 512).map { StreamChunk.TextDelta(it.toString()) } + StreamChunk.Done, received)
    }

    @Test
    fun cancellingBackpressuredCollectorReleasesCallbackThread() = runBlocking {
        val firstChunk = CompletableDeferred<Unit>()
        val body = burstBody(512)
        val client = OkHttpClient.Builder().addInterceptor { response(it.request(), body = body) }.build()
        val job = launch {
            TransportRegistry(client).streamChat(config(), emptyList()).buffer(0).collect {
                firstChunk.complete(Unit)
                awaitCancellation()
            }
        }
        try {
            val gotFirst = withTimeoutOrNull(3_000) { firstChunk.await(); true } ?: false
            assertTrue("stage=first gotFirst=$gotFirst running=${client.dispatcher.runningCallsCount()}", gotFirst)
            delay(100)
            assertTrue("stage=after-delay running=${client.dispatcher.runningCallsCount()}", client.dispatcher.runningCallsCount() > 0)
            val cancelled = withTimeoutOrNull(3_000) { job.cancelAndJoin(); true } ?: false
            assertTrue("stage=cancel cancelled=$cancelled running=${client.dispatcher.runningCallsCount()}", cancelled)
            val idle = withTimeoutOrNull(3_000) {
                while (client.dispatcher.runningCallsCount() > 0) delay(10)
                true
            } ?: false
            if (!idle) {
                val dump = Thread.getAllStackTraces().entries
                    .filter { it.key.name.contains("OkHttp", ignoreCase = true) || it.key.name.contains("Test worker") }
                    .joinToString("\n") { (t, st) -> "${t.name} [${t.state}]\n" + st.take(22).joinToString("\n") { "  $it" } }
                org.junit.Assert.fail("stage=idle running=${client.dispatcher.runningCallsCount()}\n$dump")
            }
        } finally {
            job.cancel()
        }
    }

    @Test
    fun upstreamCallCancellationAndTimeoutBothFinishCollection() = runBlocking {
        for (timeout in listOf(false, true)) {
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                chain.call().cancel()
                if (timeout) throw SocketTimeoutException("private timeout detail")
                throw java.io.IOException("private cancel detail")
            }.build()
            val failure = withTimeout(5_000) {
                runCatching { TransportRegistry(client).streamChat(config(), emptyList()).toList() }.exceptionOrNull()
            }
            assertTrue(failure is ProviderTransportException)
            assertEquals(
                if (timeout) ProviderErrorCategory.NETWORK_TIMEOUT else ProviderErrorCategory.NETWORK,
                (failure as ProviderTransportException).category,
            )
            assertFalse(failure.message.orEmpty().contains("private"))
        }
    }

    @Test
    fun cancellingCollectionCancelsTheUnderlyingHttpCall() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val capturedCall = AtomicReference<Call?>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                capturedCall.set(chain.call())
                entered.countDown()
                release.await(2, TimeUnit.SECONDS)
                response(chain.request(), body = "data: [DONE]\n\n")
            }
            .build()
        val job = launch(Dispatchers.IO) {
            TransportRegistry(client).streamChat(config(), emptyList()).collect { }
        }

        try {
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            job.cancelAndJoin()
            assertTrue(capturedCall.get()?.isCanceled() == true)
        } finally {
            release.countDown()
        }
    }
}
