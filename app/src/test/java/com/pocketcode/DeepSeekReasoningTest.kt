package com.pocketcode

import com.pocketcode.llm.Block
import com.pocketcode.llm.Message
import com.pocketcode.llm.OpenAiClient
import com.pocketcode.llm.ToolSpec
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Collections

class DeepSeekReasoningTest {
    private suspend fun withServer(sse: String, block: suspend (String, MutableList<String>) -> Unit) {
        val bodies: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val thread = Thread {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (e: Exception) { break }
                socket.use { s ->
                    val raw = s.getInputStream()
                    val header = StringBuilder()
                    while (true) {
                        val c = raw.read()
                        if (c < 0) break
                        header.append(c.toChar())
                        if (header.endsWith("\r\n\r\n")) break
                    }
                    val len = Regex("(?i)content-length:\\s*(\\d+)").find(header)?.groupValues?.get(1)?.toInt() ?: 0
                    val bytes = ByteArray(len)
                    var read = 0
                    while (read < len) {
                        val n = raw.read(bytes, read, len - read)
                        if (n < 0) break
                        read += n
                    }
                    bodies += String(bytes, 0, read, Charsets.UTF_8)
                    val out = s.getOutputStream()
                    val answer = sse.toByteArray()
                    out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nContent-Length: ${answer.size}\r\nConnection: close\r\n\r\n").toByteArray())
                    out.write(answer)
                    out.flush()
                }
            }
        }
        thread.start()
        try {
            block("http://127.0.0.1:${server.localPort}/v1", bodies)
        } finally {
            server.close()
        }
    }

    @Test
    fun keepsReasoningAndSendsItBackForDeepSeek() = runBlocking {
        val sse = listOf(
            """{"choices":[{"delta":{"reasoning_content":"думаю"}}]}""",
            """{"choices":[{"delta":{"content":"ответ"}}]}""",
            """{"choices":[{"delta":{},"finish_reason":"stop"}]}""",
        ).joinToString("") { "data: $it\n\n" } + "data: [DONE]\n\n"

        withServer(sse) { base, bodies ->
            val client = OpenAiClient(base, "key", "deepseek-v4.1-flash")
            val thoughts = StringBuilder()
            val first = client.complete(
                system = "s",
                messages = listOf(Message("user", listOf(Block.Text("привет")))),
                tools = listOf(ToolSpec("ls", "список", JsonObject(emptyMap()))),
                onReasoningDelta = { thoughts.append(it) },
            ) {}
            assertEquals("думаю", thoughts.toString())
            assertTrue(first.blocks.filterIsInstance<Block.Thinking>().any { it.thinking == "думаю" })

            val history = listOf(
                Message("user", listOf(Block.Text("привет"))),
                Message("assistant", first.blocks),
                Message("user", listOf(Block.Text("ещё"))),
            )
            client.complete(system = "s", messages = history, tools = emptyList()) {}
            val body = Json.parseToJsonElement(bodies.last()).jsonObject
            val assistant = body["messages"]!!.jsonArray[2].jsonObject
            assertEquals("думаю", assistant["reasoning_content"]!!.jsonPrimitive.content)

            // Обычной модели reasoning_content не отправляем.
            val other = OpenAiClient(base, "key", "gpt-4o-mini")
            other.complete(system = "s", messages = history, tools = emptyList()) {}
            val otherAssistant = Json.parseToJsonElement(bodies.last()).jsonObject["messages"]!!.jsonArray[2].jsonObject
            assertFalse(otherAssistant.containsKey("reasoning_content"))
        }
    }
}
