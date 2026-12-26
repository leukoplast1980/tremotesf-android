// SPDX-FileCopyrightText: 2017-2026 Alexey Rochev <equeim@gmail.com>
//
// SPDX-License-Identifier: GPL-3.0-or-later

package org.equeim.tremotesf.rpc

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import org.equeim.tremotesf.rpc.requests.RpcResponse
import timber.log.Timber
import kotlin.time.Duration
import kotlin.time.toJavaDuration

open class RpcClient(
    protected val coroutineScope: CoroutineScope,
    private val retryOnConnectionFailure: Boolean = true
) {
    internal val connectionConfiguration: StateFlow<Result<ConnectionConfiguration>?>
        field = MutableStateFlow(null)

    internal val json = Json { ignoreUnknownKeys = true }

    /**
     * rqbit can only replace the whole list of wanted files, so changing it is not atomic
     */
    internal val wantedFilesMutex = Mutex()

    val shouldConnectToServer = MutableStateFlow(true)

    val disconnectedFromServer: Flow<Unit>
        field = MutableSharedFlow(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        coroutineScope.launch {
            shouldConnectToServer.collect {
                if (!it) {
                    connectionConfiguration.value?.getOrNull()?.httpClient?.apply {
                        dispatcher.cancelAll()
                        connectionPool.evictAll()
                        disconnectedFromServer.tryEmit(Unit)
                    }
                }
            }
        }
    }

    @Synchronized
    fun setConnectionConfiguration(server: Server?) {
        Timber.d("setConnectionConfiguration() called with: server = $server")
        val newConnectionConfiguration = server?.let {
            try {
                Result.success(createConnectionConfiguration(it, retryOnConnectionFailure))
            } catch (e: Exception) {
                Timber.e(e, "Bad connection configuration")
                Result.failure(e)
            }
        }
        connectionConfiguration.value?.getOrNull()?.httpClient?.apply {
            dispatcher.cancelAll()
            dispatcher.executorService.shutdown()
            connectionPool.evictAll()
            disconnectedFromServer.tryEmit(Unit)
        }
        connectionConfiguration.value = newConnectionConfiguration
    }

    /**
     * Performs POST request if [body] is not null and GET request otherwise
     * @param path Path relative to server's API path
     * @param timeout Overrides timeout from server's connection settings
     * @throws RpcRequestError
     */
    internal suspend inline fun <reified ResponseBody : Any> performRequest(
        path: String,
        query: Map<String, String> = emptyMap(),
        body: RequestBody? = null,
        timeout: Duration? = null,
    ): RpcResponse<ResponseBody> = performRequest(path, query, body, timeout, serializer<ResponseBody>())

    private suspend fun <ResponseBody : Any> performRequest(
        path: String,
        query: Map<String, String>,
        body: RequestBody?,
        timeout: Duration?,
        responseBodySerializer: KSerializer<ResponseBody>,
    ): RpcResponse<ResponseBody> {
        val context = RpcRequestContext(path)
        Timber.d("Performing RPC request with $context")
        val configuration =
            (connectionConfiguration.value ?: throw RpcRequestError.NoConnectionConfiguration()).getOrElse {
                throw RpcRequestError.BadConnectionConfiguration(it as Exception)
            }
        if (!shouldConnectToServer.value) {
            throw RpcRequestError.ConnectionDisabled()
        }
        val httpClient = if (timeout != null) {
            configuration.httpClient.newBuilder()
                .readTimeout(timeout.toJavaDuration())
                .callTimeout(timeout.toJavaDuration())
                .build()
        } else {
            configuration.httpClient
        }
        val call = httpClient.newCall(
            Request.Builder()
                .url(
                    configuration.url.newBuilder()
                        .addPathSegments(path)
                        .apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }
                        .build()
                )
                .method(if (body != null) "POST" else "GET", body)
                .tag(RpcRequestContext::class.java, context)
                .apply { configuration.credentials?.let { addHeader(AUTHORIZATION_HEADER, it) } }
                .build()
        )
        return suspendCancellableCoroutine { continuation ->
            call.enqueue(OkHttpCallback(continuation, json, responseBodySerializer, context))
            continuation.invokeOnCancellation {
                call.cancel()
            }
        }
    }
}

internal class RpcRequestContext(private val path: String) {
    override fun toString(): String = "path '$path'"
}

internal val Response.status: String
    get() = if (message.isNotEmpty()) {
        "$code $message"
    } else {
        code.toString()
    }
