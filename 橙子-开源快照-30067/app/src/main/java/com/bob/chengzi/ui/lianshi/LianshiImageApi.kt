package com.bob.chengzi.ui.lianshi

import android.util.Base64
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

/**
 * 出图接口（阻塞调用，界面层放后台线程）：
 * - OpenAI 兼容：POST {base}/images/generations（OpenAI / 豆包 / 智谱 / 通义 / 自定义）；
 * - 硅基流动：同一个地址，但参数用 image_size + batch_size；
 * - Gemini 图像：POST {base}/models/{model}:generateContent，responseModalities=IMAGE，取 inlineData。
 * Key 只发到用户自己填的接口，不内置、不中转、不记录。
 */
object LianshiImageApi {

    private const val READ_TIMEOUT_MS = 200_000

    fun generate(cfg: LianshiImageLogic.ImageConfig, prompt: String, ratio: LianshiImageLogic.Ratio): ByteArray {
        val err = LianshiImageLogic.validate(cfg)
        if (err != null) throw IllegalStateException(err)
        return when (cfg.protocol) {
            LianshiImageLogic.PROTO_GEMINI -> generateGemini(cfg, prompt, ratio)
            LianshiImageLogic.PROTO_SILICON -> generateOpenAi(cfg, prompt, ratio, silicon = true)
            else -> generateOpenAi(cfg, prompt, ratio, silicon = false)
        }
    }

    private fun generateOpenAi(
        cfg: LianshiImageLogic.ImageConfig,
        prompt: String,
        ratio: LianshiImageLogic.Ratio,
        silicon: Boolean
    ): ByteArray {
        val url = joinEndpoint(cfg.baseUrl, "/images/generations")
        val body = org.json.JSONObject()
            .put("model", cfg.model)
            .put("prompt", LianshiImageLogic.promptWithRatio(prompt, ratio))
        val size = LianshiImageLogic.sizeParam(cfg.providerId, ratio)
        if (silicon) {
            body.put("image_size", size ?: "1024x1024")
            body.put("batch_size", 1)
        } else {
            body.put("n", 1)
            if (!size.isNullOrBlank()) body.put("size", size)
        }
        val headers = HashMap<String, String>()
        if (cfg.key.isNotBlank()) headers["Authorization"] = "Bearer ${cfg.key.trim()}"
        val (code, text) = post(url, headers, body.toString())
        val detail = LianshiImageLogic.extractErrorMessage(text).orEmpty()
        if (code !in 200..299) throw IllegalStateException(httpError(code, detail))
        LianshiImageLogic.extractB64(text)?.let { return decodeB64(it) }
        val imgUrl = LianshiImageLogic.extractUrl(text)
            ?: throw IllegalStateException(
                if (detail.isNotEmpty()) "出图接口返回错误：$detail"
                else "出图接口没返回图片（模型名可能不是出图模型，或这家返回格式不一样）"
            )
        return download(imgUrl)
    }

    private fun generateGemini(
        cfg: LianshiImageLogic.ImageConfig,
        prompt: String,
        ratio: LianshiImageLogic.Ratio
    ): ByteArray {
        val base = cfg.baseUrl.trim().trimEnd('/')
        val mdl = cfg.model.trim().removePrefix("models/")
        val keyQ = URLEncoder.encode(cfg.key.trim(), "UTF-8")
        val url = "$base/models/$mdl:generateContent?key=$keyQ"
        val body = org.json.JSONObject()
            .put(
                "contents",
                org.json.JSONArray().put(
                    org.json.JSONObject().put("role", "user").put(
                        "parts",
                        org.json.JSONArray().put(
                            org.json.JSONObject().put("text", LianshiImageLogic.promptWithRatio(prompt, ratio))
                        )
                    )
                )
            )
            .put(
                "generationConfig",
                org.json.JSONObject()
                    .put("responseModalities", org.json.JSONArray().put("IMAGE"))
                    .put("candidateCount", 1)
            )
        val (code, text) = post(url, emptyMap(), body.toString())
        val detail = LianshiImageLogic.extractErrorMessage(text).orEmpty()
        if (code !in 200..299) throw IllegalStateException(httpError(code, detail))
        val b64 = LianshiImageLogic.extractGeminiB64(text)
            ?: throw IllegalStateException(
                if (detail.isNotEmpty()) "Gemini 返回错误：$detail"
                else "Gemini 没返回图片（模型名可能不是出图模型，或被安全策略拦了）"
            )
        return decodeB64(b64)
    }

    private fun decodeB64(b64: String): ByteArray = try {
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        if (bytes.isEmpty()) throw IllegalStateException("图片数据是空的")
        bytes
    } catch (e: IllegalStateException) {
        throw e
    } catch (e: Exception) {
        throw IllegalStateException("图片数据解析失败：${e.message ?: "格式不对"}")
    }

    private fun download(url: String): ByteArray {
        val conn = open(url)
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 20000
            conn.readTimeout = 90000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) LianshiReader")
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("下载图片失败（HTTP $code）")
            val bytes = conn.inputStream.use { it.readBytes() }
            if (bytes.isEmpty()) throw IllegalStateException("下载到的图片是空的")
            return bytes
        } catch (e: SocketTimeoutException) {
            throw IllegalStateException("下载图片超时了，再试一次")
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: IOException) {
            throw IllegalStateException("下载图片网络出错：${e.message ?: "连接失败"}")
        } finally {
            conn.disconnect()
        }
    }

    private fun post(url: String, headers: Map<String, String>, body: String): Pair<Int, String> {
        val conn = open(url)
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = READ_TIMEOUT_MS
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Accept", "application/json")
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            return code to text
        } catch (e: SocketTimeoutException) {
            throw IllegalStateException("等太久了超时（出图有时要 1-2 分钟，网络慢就再试一次）")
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

    private fun open(url: String): HttpURLConnection = try {
        URL(url).openConnection() as HttpURLConnection
    } catch (e: Exception) {
        throw IllegalStateException("接口地址不对：${e.message ?: "格式有误"}")
    }

    private fun joinEndpoint(baseUrl: String, suffix: String): String {
        val b = baseUrl.trim().trimEnd('/')
        return if (b.endsWith(suffix)) b else b + suffix
    }

    private fun httpError(code: Int, detail: String): String {
        val hint = when {
            code == 401 || code == 403 -> "Key 不对或没有权限"
            code == 404 -> "接口地址或模型名不对"
            code == 429 -> "请求太频繁或额度用完了"
            code == 400 -> "请求被拒（模型名、尺寸或参数可能不对）"
            code in 500..599 -> "出图服务那边出错了"
            else -> "出图失败"
        }
        return "$hint（HTTP $code）" + if (detail.isNotBlank()) "：$detail" else ""
    }
}
