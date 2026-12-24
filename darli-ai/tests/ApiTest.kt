package ai.arena.darli.tests

import ai.arena.darli.api.ApiException
import ai.arena.darli.api.Msg
import ai.arena.darli.api.ProviderCfg
import ai.arena.darli.api.ProviderClient
import ai.arena.darli.util.JO
import ai.arena.darli.util.Json
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.system.exitProcess

/**
 * JVM fixture-server tests for the API layer (no device, no network).
 * Run: bash darli-ai/test.sh
 */

private var passed = 0
private fun check(name: String, cond: Boolean) {
    if (cond) {
        passed++
        println("PASS  $name")
    } else {
        println("FAIL  $name")
        exitProcess(1)
    }
}

private fun respond(ex: HttpExchange, code: Int, body: String) {
    val bytes = body.toByteArray(Charsets.UTF_8)
    ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
    ex.sendResponseHeaders(code, bytes.size.toLong())
    ex.responseBody.use { it.write(bytes) }
}

fun main() {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val port = server.address.port
    val base = "http://127.0.0.1:$port/v1"

    val modelsJson = """{"object":"list","data":[{"id":"gpt-6-luna","context_window":1000000,"capabilities":["streaming","tools","vision"]},{"id":"deepseek-v4.1-flash-1017","context_window":128000,"capabilities":["streaming","tools"]}]}"""

    var failFirstChat = true // first non-stream chat returns 503 → client must retry
    var chatPosts = 0

    server.createContext("/v1/models") { ex ->
        val auth = ex.requestHeaders.getFirst("Authorization")
        if (auth != "Bearer fm_testkey") {
            respond(ex, 401, """{"error":"invalid key"}""")
        } else {
            respond(ex, 200, modelsJson)
        }
    }

    server.createContext("/v1/chat/completions") { ex ->
        chatPosts++
        val body = ex.requestBody.readBytes().toString(Charsets.UTF_8)
        val req = Json.parse(body) as JO
        val stream = req.bool("stream") == true
        if (!stream) {
            if (failFirstChat) {
                failFirstChat = false
                respond(ex, 503, """{"error":"capacity"}""")
            } else {
                val msgs = req.arr("messages")
                val lastUser = msgs?.items?.mapNotNull { it as? JO }
                    ?.lastOrNull { it.str("role") == "user" }?.str("content") ?: ""
                if (lastUser == "use_tools") {
                    respond(
                        ex, 200, """{"choices":[{"message":{"role":"assistant","content":"","tool_calls":[{"id":"call_1","type":"function","function":{"name":"create_file","arguments":"{\"path\":\"a.txt\"}"}}]},"finish_reason":"tool_calls"}]}"""
                    )
                } else {
                    respond(
                        ex, 200,
                        """{"choices":[{"message":{"role":"assistant","content":"echo:$lastUser"},"finish_reason":"stop"}]}"""
                    )
                }
            }
        } else {
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, 0)
            val chunks = listOf(
                """{"choices":[{"delta":{"content":"سلام "}}]}""",
                """{"choices":[{"delta":{"content":"دنیا"}}]}""",
                """{"choices":[{"delta":{},"finish_reason":"stop"}]}"""
            )
            ex.responseBody.use { w ->
                for (c in chunks) {
                    w.write(("data: $c\n\n").toByteArray(Charsets.UTF_8))
                    w.flush()
                    Thread.sleep(3)
                }
                w.write("data: [DONE]\n\n".toByteArray(Charsets.UTF_8))
                w.flush()
            }
        }
    }

    server.start()
    try {
        val good = ProviderClient(ProviderCfg("fm", "FreeModel", base, "fm_testkey"))

        // 1) models list + auth
        val models = good.listModels()
        check("models: 2 entries", models.size == 2)
        check("models: ids parsed", models[0].id == "gpt-6-luna" && models[1].id == "deepseek-v4.1-flash-1017")
        check("models: context_window", models[0].ctx == 1000000L)
        check("models: capabilities", models[0].caps.contains("vision") && models[1].caps.contains("tools"))

        val bad = ProviderClient(ProviderCfg("fm", "FreeModel", base, "wrong-key"), retries = 0)
        val err = try {
            bad.listModels(); null
        } catch (e: ApiException) {
            e
        }
        check("models: 401 on bad key", err != null && err.code == 401)

        // 2) retry: first chat POST gets 503, client retries and succeeds
        val r1 = good.chat("gpt-6-luna", listOf(Msg("user", "hello")))
        check("chat: retry after 503 succeeded", r1.text == "echo:hello" && chatPosts == 2)

        // 3) one-shot chat echo + finish_reason
        val r2 = good.chat("gpt-6-luna", listOf(Msg("user", "بدرود")))
        check("chat: echo content", r2.text == "echo:بدرود")
        check("chat: finish=stop", r2.finish == "stop")

        // 4) tool_calls parsing
        val r3 = good.chat("gpt-6-luna", listOf(Msg("user", "use_tools")))
        check("chat: tool_calls parsed", r3.toolCalls.size == 1)
        check("chat: tool name", r3.toolCalls[0].obj("function")?.str("name") == "create_file")

        // 5) SSE streaming
        val deltas = mutableListOf<String>()
        val r4 = good.chatStream("gpt-6-luna", listOf(Msg("user", "stream please"))) { deltas.add(it) }
        check("stream: joined text", r4.text == "سلام دنیا")
        check("stream: delta count", deltas.size == 2)
        check("stream: finish reason", r4.finish == "stop")

        // 6) ChatStore end-to-end against the fixture (stream into history)
        ai.arena.darli.data.ChatStore.clear()
        check("store: starts empty", ai.arena.darli.data.ChatStore.turns.isEmpty())
        var doneErr: String? = "pending"
        val latch = java.util.concurrent.CountDownLatch(1)
        ai.arena.darli.data.ChatStore.send(
            ProviderCfg("fm", "FreeModel", base, "fm_testkey"),
            "gpt-6-luna",
            "درود",
            onTurn = {},
            onDelta = { _, _ -> },
            onDone = { _, err -> doneErr = err; latch.countDown() }
        )
        check("store: latch fired", latch.await(15, java.util.concurrent.TimeUnit.SECONDS))
        check("store: no error", doneErr == null)
        check("store: 2 turns", ai.arena.darli.data.ChatStore.turns.size == 2)
        check("store: user text", ai.arena.darli.data.ChatStore.turns[0].content == "درود")
        check("store: assistant streamed", ai.arena.darli.data.ChatStore.turns[1].content == "سلام دنیا")
        check("store: apiMsgs excludes nothing here", ai.arena.darli.data.ChatStore.apiMsgs().size == 2)

        // 7) JSON round-trip incl. Persian + escapes
        val obj = Json.o(
            "name" to Json.s("دارلی \"هوش\" مصنوعی\nخط۲"),
            "n" to Json.n(42),
            "ok" to Json.b(true),
            "list" to Json.a(Json.s("x"), Json.n(1.5))
        )
        val back = Json.parse(Json.write(obj)) as JO
        check("json: persian+escapes roundtrip", back.str("name") == "دارلی \"هوش\" مصنوعی\nخط۲")
        check("json: numbers", back.num("n") == 42.0)
        check("json: bool", back.bool("ok") == true)
        check("json: array", back.arr("list")?.size == 2)

        println("ALL $passed TESTS PASSED")
    } finally {
        server.stop(0)
    }
}
