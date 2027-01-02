/*
 * Copyright 2023-2026 Leonard Lemke
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package de.lemke.oneurl.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import com.android.volley.NoConnectionError
import com.android.volley.Request
import com.android.volley.RequestQueue
import com.android.volley.toolbox.StringRequest
import de.lemke.oneurl.di.NetworkModule
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.GenerateURLResult
import de.lemke.oneurl.domain.model.OpenProvider
import de.lemke.oneurl.domain.model.TargetURL
import io.kotest.matchers.shouldBe
import java.io.BufferedReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.time.Clock
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Provider
import kotlin.concurrent.thread
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** Creates links over Android's own HTTP client, which repeats a request by itself when a reused connection drops. */
@MediumTest
@RunWith(AndroidJUnit4::class)
class CreateRequestConnectionTest {
    private val server = DroppingServer()
    private val requestQueue: RequestQueue = NetworkModule.provideRequestQueue()
    private val client = DefaultShortURLClient(DefaultVolleyQueue(Provider { requestQueue }), FakeApiKeyStore(), Clock.systemUTC())

    @After
    fun stop() {
        requestQueue.stop()
        server.close()
    }

    @Test
    fun aGetCreateRequestOnADroppedConnectionGoesOutOnce() = createGoesOutOnce(Request.Method.GET, "GET")

    @Test
    fun aPostCreateRequestOnADroppedConnectionGoesOutOnce() = createGoesOutOnce(Request.Method.POST, "POST")

    private fun createGoesOutOnce(
        method: Int,
        methodName: String,
    ) = runTest {
        val longURL = checkNotNull(TargetURL.from("https://example.com"))
        client.create(LocalProvider(server.url("answered"), method), longURL, "") shouldBe GenerateURLResult.Success("ok")

        val result = client.create(LocalProvider(server.url("dropped"), method), longURL, "")

        result shouldBe GenerateURLResult.Failure(GenerateURLError.ServiceOffline)
        server.requests shouldBe listOf("$methodName /answered", "$methodName /dropped")
    }

    private class LocalProvider(
        override val baseURL: String,
        private val method: Int,
    ) : OpenProvider {
        override val name = "local"

        override fun getCreateRequest(
            queue: VolleyQueue,
            longURL: TargetURL,
            alias: String,
            successCallback: (shortURL: String) -> Unit,
            errorCallback: (error: GenerateURLError) -> Unit,
        ): Request<*> =
            object : StringRequest(
                method,
                baseURL,
                successCallback,
                { error -> errorCallback(if (error is NoConnectionError) GenerateURLError.ServiceOffline else GenerateURLError.Unknown()) },
            ) {
                override fun getParams() = mapOf("url" to longURL.value)
            }
    }

    /** Keeps a connection open after it answered `/answered`, and closes it without an answer after it read `/dropped`. */
    private class DroppingServer : AutoCloseable {
        val requests = CopyOnWriteArrayList<String>()
        private val socket = ServerSocket(0, BACKLOG, InetAddress.getByName(HOST))
        private val connections = CopyOnWriteArrayList<Socket>()

        init {
            thread(isDaemon = true) {
                untilClosed {
                    while (true) {
                        val connection = socket.accept()
                        connections += connection
                        thread(isDaemon = true) { untilClosed { connection.use(::serve) } }
                    }
                }
            }
        }

        fun url(path: String) = "http://$HOST:${socket.localPort}/$path"

        override fun close() {
            socket.close()
            connections.forEach(Socket::close)
        }

        private fun serve(connection: Socket) {
            val reader = connection.getInputStream().bufferedReader()
            var request = reader.readRequest()
            while (request != null) {
                requests += request
                if (request.endsWith("/dropped")) return
                val answer = listOf("HTTP/1.1 200 OK", "Content-Length: 2", "", "ok").joinToString("\r\n")
                connection.getOutputStream().write(answer.toByteArray())
                request = reader.readRequest()
            }
        }

        /** Reads one request with its body and returns its method and path, or null when the client closed the connection. */
        private fun BufferedReader.readRequest(): String? {
            val head = generateSequence(::readLine).takeWhile(String::isNotEmpty).toList()
            val length =
                head
                    .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                    ?.substringAfter(':')
                    ?.trim()
                    ?.toInt() ?: 0
            repeat(length) { read() }
            return head.firstOrNull()?.substringBeforeLast(' ')
        }

        private fun untilClosed(block: () -> Unit) {
            try {
                block()
            } catch (_: SocketException) {
                // close() ends the blocking accept and read calls this way.
            }
        }
    }

    private companion object {
        const val HOST = "127.0.0.1"
        const val BACKLOG = 5
    }
}
