package com.bob.chengzi.ui.lianshi

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

/**
 * 知识大脑调模型：OpenAI 兼容 / Google Gemini / Anthropic Claude 三种协议。
 * 只把「问题 + 选中书里检索出的片段 + 当前会话上文」发到用户自己配置的接口；
 * 不记录日志、不外传 Key、不内置任何 Key。
 * 阻塞调用，界面层放后台线程。
 */
object LianshiBrainApi {

    data class ChatMsg(val role: String, val content: String)

    fun ask(
        model: LianshiBrainStore.ModelWithKey,
        system: String,
        history: List<ChatMsg>,
        userContent: String,
        maxTokens: Int = 2048
    ): String {
        if (model.model.isBlank()) throw IllegalStateException("「${model.label}」还没填模型名")
        if (model.baseUrl.isBlank()) throw IllegalStateException("「${model.label}」还没填接口地址（Base URL）")
        if (model.key.isBlank() && LianshiBrainLogic.keyRequired(model.providerId)) {
            throw IllegalStateException("「${model.label}」还没填 API Key")
        }
        return when (model.protocol) {
            LianshiBrainLogic.PROTO_GEMINI -> askGemini(model, system, history, userContent, maxTokens)
            LianshiBrainLogic.PROTO_ANTHROPIC -> askClaude(model, system, history, userContent, maxTokens)
            else -> askOpenAi(model, system, history, userContent, maxTokens)
        }
    }

    /**
     * 不显示过程的「长回答」调用：走流式把整段收集起来，输出上限默认给到 4096。
     * 用于检查本章、大检查、自动记账、改段——这些在思考型模型上普通请求容易把额度耗光、回空正文。
     */
    fun askLong(
        model: LianshiBrainStore.ModelWithKey,
        system: String,
        userContent: String,
        maxTokens: Int = 4096
    ): String = askStream(model, system, emptyList(), userContent, StreamCall(), maxTokens) { }

    // ---------- 流式提问（逐字返回；点「停止」可中断） ----------

    /** 一次流式请求的句柄：点「停止」时调 cancel()，断开连接并让 askStream 抛 CancelledException。 */
    class StreamCall {
        @Volatile
        private var cancelled = false

        @Volatile
        private var conn: HttpURLConnection? = null

        val isCancelled: Boolean get() = cancelled

        fun cancel() {
            cancelled = true
            val c = conn
            runCatching { c?.disconnect() }
        }

        internal fun attach(c: HttpURLConnection?) {
            conn = c
        }
    }

    /** 用户点了「停止」：partial 是已经收到的半截回答。 */
    class CancelledException(val partial: String) : RuntimeException("已停止")

    /**
     * 流式提问：每收到一小段就回调 onDelta，整段结束返回完整回答（去首尾空白）。
     * 点停止会抛 CancelledException（带已收到的半截文字）；
     * 自定义接口若忽略 stream=true 直接回整段 JSON，会自动退回整段解析，不报错。
     */
    fun askStream(
        model: LianshiBrainStore.ModelWithKey,
        system: String,
        history: List<ChatMsg>,
        userContent: String,
        call: StreamCall,
        maxTokens: Int = 2048,
        onDelta: (String) -> Unit
    ): String {
        if (model.model.isBlank()) throw IllegalStateException("「${model.label}」还没填模型名")
        if (model.baseUrl.isBlank()) throw IllegalStateException("「${model.label}」还没填接口地址（Base URL）")
        if (model.key.isBlank() && LianshiBrainLogic.keyRequired(model.providerId)) {
            throw IllegalStateException("「${model.label}」还没填 API Key")
        }
        val sb = StringBuilder()
        fun emit(piece: String) {
            if (piece.isEmpty()) return
            sb.append(piece)
            onDelta(piece)
        }
        if (call.isCancelled) throw CancelledException("")
        try {
            when (model.protocol) {
                LianshiBrainLogic.PROTO_GEMINI ->
                    streamGemini(model, system, history, userContent, maxTokens, call, ::emit)
                LianshiBrainLogic.PROTO_ANTHROPIC ->
                    streamClaude(model, system, history, userContent, maxTokens, call, ::emit)
                else ->
                    streamOpenAi(model, system, history, userContent, maxTokens, call, ::emit)
            }
        } catch (e: CancelledException) {
            throw CancelledException(sb.toString())
        }
        val content = sb.toString().trim()
        if (content.isEmpty()) {
            throw IllegalStateException(
                when (model.protocol) {
                    LianshiBrainLogic.PROTO_GEMINI -> "Gemini 没返回内容，检查模型名对不对（也可能被安全策略拦了）"
                    LianshiBrainLogic.PROTO_ANTHROPIC -> "Claude 没返回内容，检查模型名对不对"
                    else -> "模型没返回正文（可能是会先思考的模型把输出额度用完了，换普通对话模型或再试一次）"
                }
            )
        }
        return content
    }

    private fun streamOpenAi(
        model: LianshiBrainStore.ModelWithKey,
        system: String,
        history: List<ChatMsg>,
        userContent: String,
        maxTokens: Int,
        call: StreamCall,
        emit: (String) -> Unit
    ) {
        val url = joinEndpoint(model.baseUrl, "/chat/completions")
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", system))
        for (m in history) {
            messages.put(JSONObject().put("role", m.role).put("content", m.content))
        }
        messages.put(JSONObject().put("role", "user").put("content", userContent))
        val body = JSONObject()
            .put("model", model.model)
            .put("messages", messages)
            .put("temperature", 0.4)
            .put("max_tokens", maxTokens)
            .put("stream", true)
        val headers = HashMap<String, String>()
        if (model.key.isNotBlank()) headers["Authorization"] = "Bearer ${model.key}"
        postStream(url, headers, body.toString(), call) { payload ->
            // 流式：每个 data 是一条增量；非流式回退：整段只有一个 JSON（message 里带完整 content）
            val json = runCatching { JSONObject(payload) }.getOrNull() ?: return@postStream
            if (json.has("error")) throw IllegalStateException(apiError(json))
            val choice = json.optJSONArray("choices")?.optJSONObject(0) ?: return@postStream
            val delta = choice.optJSONObject("delta")?.optString("content").orEmpty()
            val whole = if (delta.isEmpty()) {
                choice.optJSONObject("message")?.optString("content").orEmpty()
            } else ""
            val piece = delta.ifEmpty { whole }
            if (piece.isNotEmpty()) emit(piece)
        }
    }

    private fun streamGemini(
        model: LianshiBrainStore.ModelWithKey,
        system: String,
        history: List<ChatMsg>,
        userContent: String,
        maxTokens: Int,
        call: StreamCall,
        emit: (String) -> Unit
    ) {
        if (model.key.isBlank()) throw IllegalStateException("「${model.label}」还没填 Gemini API Key")
        val base = model.baseUrl.trim().trimEnd('/')
        val mdl = model.model.trim().removePrefix("models/")
        val keyQ = URLEncoder.encode(model.key.trim(), "UTF-8")
        val url = "$base/models/$mdl:streamGenerateContent?alt=sse&key=$keyQ"
        val body = JSONObject()
        body.put(
            "system_instruction",
            JSONObject().put(
                "parts",
                JSONArray().put(JSONObject().put("text", system))
            )
        )
        val contents = JSONArray()
        for (m in history) {
            val role = if (m.role == "assistant") "model" else "user"
            contents.put(
                JSONObject().put("role", role).put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", m.content))
                )
            )
        }
        contents.put(
            JSONObject().put("role", "user").put(
                "parts",
                JSONArray().put(JSONObject().put("text", userContent))
            )
        )
        body.put("contents", contents)
        body.put(
            "generationConfig",
            JSONObject().put("temperature", 0.4).put("maxOutputTokens", maxTokens)
        )
        var emittedAny = false
        var blockReason = ""
        postStream(url, emptyMap(), body.toString(), call) { payload ->
            val json = runCatching { JSONObject(payload) }.getOrNull() ?: return@postStream
            if (json.has("error")) throw IllegalStateException(apiError(json))
            json.optJSONObject("promptFeedback")?.optString("blockReason")
                ?.takeIf { it.isNotBlank() }?.let { blockReason = it }
            val parts = json.optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts") ?: return@postStream
            for (i in 0 until parts.length()) {
                val t = parts.optJSONObject(i)?.optString("text").orEmpty()
                if (t.isNotEmpty()) {
                    emittedAny = true
                    emit(t)
                }
            }
        }
        if (!emittedAny && blockReason.isNotBlank()) {
            throw IllegalStateException("Gemini 安全策略拦了这次提问（$blockReason），换个问法试试")
        }
    }

    private fun streamClaude(
        model: LianshiBrainStore.ModelWithKey,
        system: String,
        history: List<ChatMsg>,
        userContent: String,
        maxTokens: Int,
        call: StreamCall,
        emit: (String) -> Unit
    ) {
        if (model.key.isBlank()) throw IllegalStateException("「${model.label}」还没填 Claude API Key")
        val url = joinEndpoint(model.baseUrl, "/messages")
        val messages = JSONArray()
        for (m in history) {
            val role = if (m.role == "assistant") "assistant" else "user"
            messages.put(JSONObject().put("role", role).put("content", m.content))
        }
        messages.put(JSONObject().put("role", "user").put("content", userContent))
        val body = JSONObject()
            .put("model", model.model)
            .put("max_tokens", maxTokens)
            .put("temperature", 0.4)
            .put("system", system)
            .put("messages", messages)
            .put("stream", true)
        val headers = mapOf(
            "x-api-key" to model.key.trim(),
            "anthropic-version" to "2023-06-01"
        )
        postStream(url, headers, body.toString(), call) { payload ->
            val json = runCatching { JSONObject(payload) }.getOrNull() ?: return@postStream
            when (val type = json.optString("type")) {
                "error" -> throw IllegalStateException(apiError(json))
                "content_block_delta" -> {
                    val d = json.optJSONObject("delta")
                    if (d?.optString("type") == "text_delta") {
                        val t = d.optString("text").orEmpty()
                        if (t.isNotEmpty()) emit(t)
                    }
                }
                "content_block_start" -> {
                    val cb = json.optJSONObject("content_block")
                    if (cb?.optString("type") == "text") {
                        val t = cb.optString("text").orEmpty()
                        if (t.isNotEmpty()) emit(t)
                    }
                }
                "message", "" -> {
                    // 非流式回退：整段 message JSON，content 数组里取 text
                    if (json.has("error")) throw IllegalStateException(apiError(json))
                    val arr = json.optJSONArray("content")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            if (o.optString("type") == "text") {
                                val t = o.optString("text").orEmpty()
                                if (t.isNotEmpty()) emit(t)
                            }
                        }
                    }
                }
                else -> {}
            }
        }
    }

    // ---------- OpenAI 兼容（DeepSeek / 通义 / Kimi / 智谱 / 豆包 / 硅基流动 / OpenRouter / OpenAI / Ollama / 自定义） ----------

    private fun askOpenAi(
        model: LianshiBrainStore.ModelWithKey,
        system: String,
        history: List<ChatMsg>,
        userContent: String,
        maxTokens: Int
    ): String {
        val url = joinEndpoint(model.baseUrl, "/chat/completions")
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", system))
        for (m in history) {
            messages.put(JSONObject().put("role", m.role).put("content", m.content))
        }
        messages.put(JSONObject().put("role", "user").put("content", userContent))
        val body = JSONObject()
            .put("model", model.model)
            .put("messages", messages)
            .put("temperature", 0.4)
            .put("max_tokens", maxTokens)
            .put("stream", false)
        val headers = HashMap<String, String>()
        if (model.key.isNotBlank()) headers["Authorization"] = "Bearer ${model.key}"
        val resp = postJson(url, headers, body.toString())
        val json = JSONObject(resp)
        if (json.has("error")) throw IllegalStateException(apiError(json))
        val choices = json.optJSONArray("choices")
        val choice = choices?.optJSONObject(0)
        val message = choice?.optJSONObject("message")
        val content = message?.optString("content").orEmpty().trim()
        if (content.isEmpty()) {
            val finish = choice?.optString("finish_reason").orEmpty()
            val hasReasoning = message?.optString("reasoning_content").orEmpty().isNotBlank() ||
                message?.optString("reasoning").orEmpty().isNotBlank()
            val why = when {
                hasReasoning -> "这个模型只回了思考过程、没给正文（思考型模型）；换 deepseek-chat 这类普通对话模型，或再试一次"
                finish == "length" -> "输出到上限被截断了（若模型会先思考，思考会把额度用完）；换普通对话模型或再试一次"
                else -> "模型没返回内容，可能被截断或模型名不对"
            }
            throw IllegalStateException(why)
        }
        return content
    }

    // ---------- Google Gemini ----------

    private fun askGemini(
        model: LianshiBrainStore.ModelWithKey,
        system: String,
        history: List<ChatMsg>,
        userContent: String,
        maxTokens: Int
    ): String {
        if (model.key.isBlank()) throw IllegalStateException("「${model.label}」还没填 Gemini API Key")
        val base = model.baseUrl.trim().trimEnd('/')
        val mdl = model.model.trim().removePrefix("models/")
        val keyQ = URLEncoder.encode(model.key.trim(), "UTF-8")
        val url = "$base/models/$mdl:generateContent?key=$keyQ"
        val body = JSONObject()
        body.put(
            "system_instruction",
            JSONObject().put(
                "parts",
                JSONArray().put(JSONObject().put("text", system))
            )
        )
        val contents = JSONArray()
        for (m in history) {
            val role = if (m.role == "assistant") "model" else "user"
            contents.put(
                JSONObject().put("role", role).put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", m.content))
                )
            )
        }
        contents.put(
            JSONObject().put("role", "user").put(
                "parts",
                JSONArray().put(JSONObject().put("text", userContent))
            )
        )
        body.put("contents", contents)
        body.put(
            "generationConfig",
            JSONObject().put("temperature", 0.4).put("maxOutputTokens", maxTokens)
        )
        val resp = postJson(url, emptyMap(), body.toString())
        val json = JSONObject(resp)
        if (json.has("error")) throw IllegalStateException(apiError(json))
        val candidates = json.optJSONArray("candidates")
        val parts = candidates?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val t = parts.optJSONObject(i)?.optString("text").orEmpty()
                if (t.isNotEmpty()) sb.append(t)
            }
        }
        val content = sb.toString().trim()
        if (content.isEmpty()) {
            val block = json.optJSONObject("promptFeedback")
                ?.optString("blockReason").orEmpty()
            throw IllegalStateException(
                if (block.isNotEmpty()) "Gemini 安全策略拦了这次提问（$block），换个问法试试"
                else "Gemini 没返回内容，检查模型名对不对"
            )
        }
        return content
    }

    // ---------- Anthropic Claude ----------

    private fun askClaude(
        model: LianshiBrainStore.ModelWithKey,
        system: String,
        history: List<ChatMsg>,
        userContent: String,
        maxTokens: Int
    ): String {
        if (model.key.isBlank()) throw IllegalStateException("「${model.label}」还没填 Claude API Key")
        val url = joinEndpoint(model.baseUrl, "/messages")
        val messages = JSONArray()
        for (m in history) {
            val role = if (m.role == "assistant") "assistant" else "user"
            messages.put(JSONObject().put("role", role).put("content", m.content))
        }
        messages.put(JSONObject().put("role", "user").put("content", userContent))
        val body = JSONObject()
            .put("model", model.model)
            .put("max_tokens", maxTokens)
            .put("temperature", 0.4)
            .put("system", system)
            .put("messages", messages)
        val headers = mapOf(
            "x-api-key" to model.key.trim(),
            "anthropic-version" to "2023-06-01"
        )
        val resp = postJson(url, headers, body.toString())
        val json = JSONObject(resp)
        if (json.has("error")) throw IllegalStateException(apiError(json))
        val arr = json.optJSONArray("content")
        val sb = StringBuilder()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("type") == "text") sb.append(o.optString("text").orEmpty())
            }
        }
        val content = sb.toString().trim()
        if (content.isEmpty()) throw IllegalStateException("Claude 没返回内容，检查模型名对不对")
        return content
    }

    // ---------- 网络 ----------

    private fun joinEndpoint(baseUrl: String, suffix: String): String {
        val b = baseUrl.trim().trimEnd('/')
        return if (b.endsWith(suffix)) b else b + suffix
    }

    /**
     * POST 并读流：SSE（text/event-stream）按行把 data: 后面的 JSON 交给 onPayload；
     * 对方没按流式回（返回整段 JSON 或 JSON 数组）时也交给 onPayload，由协议层兜底解析。
     * 点停止时 call.cancel() 会断开连接，这里抛 CancelledException。
     */
    private fun postStream(
        url: String,
        headers: Map<String, String>,
        body: String,
        call: StreamCall,
        onPayload: (String) -> Unit
    ) {
        val conn: HttpURLConnection = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw IllegalStateException("接口地址不对：${e.message ?: "格式有误"}")
        }
        call.attach(conn)
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = 120000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Accept", "text/event-stream")
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errText = conn.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                throw IllegalStateException(friendlyHttpError(code, errText))
            }
            if (call.isCancelled) throw CancelledException("")
            val type = conn.contentType.orEmpty().lowercase()
            if (type.contains("text/event-stream")) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    while (true) {
                        if (call.isCancelled) throw CancelledException("")
                        val line = reader.readLine() ?: break
                        val t = line.trim()
                        if (!t.startsWith("data:")) continue
                        val payload = t.substring(5).trim()
                        if (payload.isEmpty()) continue
                        if (payload == "[DONE]") break
                        onPayload(payload)
                    }
                }
            } else {
                val text = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                val t = text.trim()
                if (t.isNotEmpty()) {
                    when {
                        t.startsWith("[") -> {
                            val arr = runCatching { JSONArray(t) }.getOrNull()
                            if (arr != null) {
                                for (i in 0 until arr.length()) {
                                    arr.optJSONObject(i)?.let { onPayload(it.toString()) }
                                }
                            } else {
                                onPayload(t)
                            }
                        }
                        // 个别网关没标 text/event-stream，却仍按 data: 行返回
                        t.startsWith("data:") || t.contains("\ndata:") -> {
                            for (line in t.split('\n')) {
                                val s = line.trim()
                                if (!s.startsWith("data:")) continue
                                val payload = s.substring(5).trim()
                                if (payload.isEmpty() || payload == "[DONE]") continue
                                onPayload(payload)
                            }
                        }
                        else -> onPayload(t)
                    }
                }
            }
        } catch (e: CancelledException) {
            throw e
        } catch (e: SocketTimeoutException) {
            if (call.isCancelled) throw CancelledException("")
            throw IllegalStateException("等太久了超时了，网络慢就再试一次，或者换个模型")
        } catch (e: UnknownHostException) {
            if (call.isCancelled) throw CancelledException("")
            throw IllegalStateException("连不上这个接口地址，检查网络和 Base URL")
        } catch (e: IllegalStateException) {
            if (call.isCancelled) throw CancelledException("")
            throw e
        } catch (e: IOException) {
            if (call.isCancelled) throw CancelledException("")
            throw IllegalStateException("网络出错：${e.message ?: "连接失败"}")
        } finally {
            call.attach(null)
            conn.disconnect()
        }
    }

    private fun postJson(url: String, headers: Map<String, String>, body: String): String {
        val conn: HttpURLConnection = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw IllegalStateException("接口地址不对：${e.message ?: "格式有误"}")
        }
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = 120000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Accept", "application/json")
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            if (code !in 200..299) throw IllegalStateException(friendlyHttpError(code, text))
            return text
        } catch (e: SocketTimeoutException) {
            throw IllegalStateException("等太久了超时了，网络慢就再试一次，或者换个模型")
        } catch (e: UnknownHostException) {
            throw IllegalStateException("连不上这个接口地址，检查网络和 Base URL")
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: IOException) {
            throw IllegalStateException("网络出错：${e.message ?: "连接失败"}")
        } finally {
            conn.disconnect()
        }
    }

    private fun apiError(json: JSONObject): String {
        val detail = runCatching {
            val err = json.optJSONObject("error")
            err?.optString("message")?.takeIf { it.isNotBlank() }
                ?: json.optString("message").takeIf { it.isNotBlank() }
                ?: json.optString("error").takeIf { it.isNotBlank() }
        }.getOrNull().orEmpty()
        return if (detail.isNotBlank()) "模型返回错误：${detail.replace(Regex("\\s+"), " ").take(180)}"
        else "模型返回错误"
    }

    private fun friendlyHttpError(code: Int, body: String): String {
        val detail = runCatching {
            val o = JSONObject(body)
            o.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: o.optString("message").takeIf { it.isNotBlank() }
                ?: o.optString("error").takeIf { it.isNotBlank() }
                ?: o.optJSONObject("error")?.optString("type")?.takeIf { it.isNotBlank() }
        }.getOrNull().orEmpty().replace(Regex("\\s+"), " ").take(160)
        val hint = when {
            code == 401 || code == 403 -> "Key 不对或没有权限"
            code == 404 -> "接口地址或模型名不对"
            code == 429 -> "请求太频繁或额度用完了"
            code == 400 -> "请求被拒（模型名或参数可能不对）"
            code in 500..599 -> "模型服务那边出错了"
            else -> "请求失败"
        }
        return "$hint（HTTP $code）" + if (detail.isNotEmpty()) "：$detail" else ""
    }
}
