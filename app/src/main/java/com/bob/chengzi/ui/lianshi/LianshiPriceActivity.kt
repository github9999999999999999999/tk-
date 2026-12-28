package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.hbox
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 比价恢复（阶段6，移植 v24 body5c/body9/body10 实机口径）：
 * 海纳真比价（Bob 本机自填 Key，AndroidKeyStore AES/GCM 加密，沿用旧别名
 * lianshi_ai_key 与旧 prefs 回退，覆盖升级不用重填）+ 额度本机计数
 * 27000 提醒/30000 停 + 六图标三层兜底跳 APP（带词深链→包名开首页粘贴→没装网页）。
 * 不爬三家、不选难完成拼团、Bob 自己付款；无 Key 明示填 Key，不做假结果。
 */
class LianshiPriceActivity : LianshiToolActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showMain()
    }

    private fun showMain() {
        val list = page("比价", "真比价 · 拼多多 / 京东 / 淘宝 · 不要难完成拼团")
        val kwEt = editField("商品名，如：花生油 5升", prefString("cmp_kw"))
        list.addView(kwEt)
        list.addView(primaryBtn("真比价（海纳查三家）") {
            val kw = kwEt.text.toString().trim()
            if (kw.isEmpty()) { toast("先输入商品名"); return@primaryBtn }
            putPref("cmp_kw", kw)
            hainaSearch(kw)
        })
        list.addView(note("海纳本月已用 ${hainaUsed()} / 30000 次（本机计数），" +
            "27000 次起提醒、到上限停下不扣费。"))
        list.addView(card("海纳 Key 设置",
            if (loadHainaKey().isNotEmpty()) "已填，只存本机加密保存" else "还没填，点这里填你申请的 Key") {
            hainaKeyDialog { showMain() }
        })
        list.addView(section("去各家看（点图标开对应 APP，带词搜索）"))
        // {名称, 图标字, 颜色, 包名, APP链接模板, 网页链接模板}；豆包只跳转不带词
        val shops = listOf(
            Shop("拼多多", "拼", Color.rgb(224, 48, 49), "com.xunmeng.pinduoduo",
                "https://mobile.yangkeduo.com/search_result.html?search_key=%s",
                "https://mobile.yangkeduo.com/search_result.html?search_key=%s"),
            Shop("京东", "京", Color.rgb(200, 22, 35), "com.jingdong.app.mall",
                "openapp.jdmobile://virtual?params=%s",
                "https://search.jd.com/Search?keyword=%s"),
            Shop("淘宝", "淘", Color.rgb(255, 106, 0), "com.taobao.taobao",
                "taobao://s.taobao.com/search?q=%s",
                "https://s.taobao.com/search?q=%s"),
            Shop("什么值得买", "值", Color.rgb(216, 30, 6), "com.smzdm.client.android",
                "https://search.smzdm.com/?c=home&s=%s",
                "https://search.smzdm.com/?c=home&s=%s"),
            Shop("慢慢买", "慢", Color.rgb(32, 120, 200), "com.manmanbuy.bijia",
                "https://s.manmanbuy.com/Default.aspx?key=%s",
                "https://s.manmanbuy.com/Default.aspx?key=%s"),
            Shop("豆包", "豆", Color.rgb(120, 170, 220), "com.larus.nova", "", "")
        )
        var row: LinearLayout? = null
        shops.forEachIndexed { i, shop ->
            if (i % 3 == 0) {
                row = hbox(this).apply { setPadding(0, dp(6), 0, dp(2)) }
                list.addView(row)
            }
            val cell = vbox(this).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true; isFocusable = true
                contentDescription = shop.name
                setOnClickListener {
                    if (shop.name == "豆包") { openDoubao(); return@setOnClickListener }
                    val kw = kwEt.text.toString().trim()
                    if (kw.isEmpty()) { toast("先输入商品名"); return@setOnClickListener }
                    putPref("cmp_kw", kw)
                    openShop(shop, kw)
                }
            }
            cell.addView(tv(shop.icon, 24f, Color.WHITE, bold = true).apply {
                gravity = Gravity.CENTER
                background = rounded(shop.color, 14)
            }, lp(dp(56), dp(56)))
            cell.addView(tv(shop.name, 13f, LianshiUi.muted).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(5), 0, dp(4))
            })
            row?.addView(cell, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { weight = 1f })
        }
        list.addView(note("点图标先复制关键词：带词深链直达搜索，深链失效开 APP 首页粘贴，" +
            "没装才回网页。价格以商品页为准，你自己付款。"))
    }

    private class Shop(val name: String, val icon: String, val color: Int,
                       val pkg: String, val appUrl: String, val webUrl: String)

    /** 三层兜底（v24 v22 实机口径）：复制关键词→带词深链→包名开首页→网页。 */
    private fun openShop(shop: Shop, kw: String) {
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("keyword", kw))
        } catch (_: Exception) { }
        val enc = URLEncoder.encode(kw, "UTF-8")
        val appUrl = if (shop.name == "京东") {
            val json = "{\"category\":\"jump\",\"des\":\"productList\"," +
                "\"keyWord\":\"" + kw.replace("\"", "") + "\",\"from\":\"search\"}"
            "openapp.jdmobile://virtual?params=" + URLEncoder.encode(json, "UTF-8")
        } else String.format(Locale.US, shop.appUrl, enc)
        val webUrl = String.format(Locale.US, shop.webUrl, enc)
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(appUrl)).apply {
                setPackage(shop.pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            return
        } catch (_: Exception) { }
        try {
            val launch = packageManager.getLaunchIntentForPackage(shop.pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
                toast("已复制「$kw」，在搜索框粘贴")
                return
            }
        } catch (_: Exception) { }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)))
        } catch (_: Exception) {
            toast("打不开")
        }
    }

    private fun openDoubao() {
        try {
            val i = packageManager.getLaunchIntentForPackage("com.larus.nova")
            if (i != null) { startActivity(i); return }
        } catch (_: Exception) { }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.doubao.com/chat/")))
        } catch (_: Exception) {
            toast("打不开豆包")
        }
    }

    // ---------- 海纳 Key（本机加密，旧别名/旧 prefs 回退） ----------
    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry("lianshi_ai_key", null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder("lianshi_ai_key",
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build())
        return gen.generateKey()
    }

    private fun saveHainaKey(key: String) {
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
            val enc = cipher.doFinal(key.toByteArray(Charsets.UTF_8))
            putPref("haina_key_enc",
                Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
                    Base64.encodeToString(enc, Base64.NO_WRAP))
        } catch (_: Exception) {
            toast("Key 保存失败")
        }
    }

    private fun loadHainaKey(): String {
        return try {
            val s = prefString("haina_key_enc")
            if (s.isEmpty()) return ""
            val parts = s.split(":")
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val enc = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(enc), Charsets.UTF_8)
        } catch (_: Exception) { "" }
    }

    private fun hainaMonth(): String {
        val c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"))
        return "${c.get(Calendar.YEAR)}-${c.get(Calendar.MONTH) + 1}"
    }

    private fun hainaUsed(): Int =
        if (hainaMonth() != prefs.getString("haina_ym", "")) 0
        else prefs.getInt("haina_count", 0)

    private fun hainaCountOne() {
        prefs.edit().putString("haina_ym", hainaMonth())
            .putInt("haina_count", hainaUsed() + 1).apply()
    }

    private fun hainaKeyDialog(after: () -> Unit) {
        val et = EditText(this).apply {
            hint = "海纳 API Key（只存这台手机，加密保存）"
            setText(loadHainaKey())
        }
        val form = vbox(this).apply {
            setPadding(dp(20), dp(10), dp(20), 0)
            addView(et)
            addView(note("每月免费 30000 次，本机已用 ${hainaUsed()} 次。" +
                "快用完会提醒，到上限停下不自动扣费。不要充值。"))
        }
        AlertDialog.Builder(this).setTitle("海纳真比价设置").setView(form)
            .setPositiveButton("保存") { _, _ ->
                saveHainaKey(et.text.toString().trim())
                after()
            }
            .setNegativeButton("取消", null).show()
    }

    // ---------- 海纳真比价 ----------
    private fun hainaSearch(kw: String) {
        if (loadHainaKey().isEmpty()) {
            toast("先填海纳 Key")
            hainaKeyDialog { if (loadHainaKey().isNotEmpty()) hainaSearch(kw) }
            return
        }
        when (LianshiToolsLogic.quotaState(hainaUsed())) {
            LianshiToolsLogic.Quota.STOP -> AlertDialog.Builder(this)
                .setTitle("海纳额度已到上限")
                .setMessage("本机计数本月已用 ${hainaUsed()} 次，免费上限 30000 次。" +
                    "再搜可能付费，已停下。去海纳官网核对用量后再决定。")
                .setPositiveButton("知道了", null).show()
            LianshiToolsLogic.Quota.WARN -> AlertDialog.Builder(this)
                .setTitle("海纳额度快用完了")
                .setMessage("本机计数本月已用 ${hainaUsed()} / 30000 次，超额要付费。还继续搜这一次吗？")
                .setPositiveButton("继续搜") { _, _ -> hainaSearchRun(kw) }
                .setNegativeButton("不搜了", null).show()
            LianshiToolsLogic.Quota.OK -> hainaSearchRun(kw)
        }
    }

    private class Row(val mall: String, val title: String, val price: Double,
                      val perLiter: Double, val url: String)

    private fun hainaSearchRun(kw: String) {
        val list = page("真比价「$kw」", "正在查海纳三家价格…") { showMain() }
        async({ hainaCall(kw) }) { rows, err ->
            if (err != null || rows == null) {
                val l = page("真比价失败", "检查 Key 是否有效、接口是否开通") { showMain() }
                l.addView(card("出错了", (err?.message ?: "未知错误") +
                    "\n\n额度计数未增加。也可以用下面六家入口带词去看。"))
                l.addView(primaryBtn("回比价页") { showMain() })
                return@async
            }
            hainaCountOne()
            val l = page("真比价「$kw」", "按每升价排序 · 接口标价下单前核商品页") { showMain() }
            if (rows.isEmpty()) {
                l.addView(card("没查到结果", "换个关键词试试，或用六家入口带词去看。"))
            }
            val sb = StringBuilder()
            for (r in rows) {
                val priceText = if (r.price > 0) "¥" + fmt(r.price) else "价格未知"
                val perText = if (r.perLiter != Double.MAX_VALUE)
                    "（约 " + fmt(r.perLiter) + " 元/升）" else ""
                sb.append("· ${r.mall}  $priceText$perText\n  ${r.title}\n\n")
                l.addView(card("${r.mall}  $priceText$perText", r.title) {
                    if (r.url.isNotEmpty()) {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.url)))
                        } catch (_: Exception) { toast("打不开商品页") }
                    }
                })
            }
            if (rows.isNotEmpty()) {
                l.addView(primaryBtn("复制结果（可粘给豆包）") {
                    try {
                        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("price", sb.toString().trim()))
                        toast("已复制")
                    } catch (_: Exception) { toast("复制失败") }
                })
            }
            l.addView(note("本月海纳已用 ${hainaUsed()} / 30000 次（本机计数）。" +
                "接口标价，下单前核商品页规格与优惠；不要难完成拼团，你自己付款。"))
            list.removeAllViews()
        }
    }

    private fun fmt(v: Double) = String.format(Locale.US, "%.2f", v)

    /** 海纳 MCP 调用（v24 实机口径）：initialize → initialized → tools/call product_search_pro。 */
    private fun hainaCall(kw: String): List<Row> {
        val init = JSONObject().apply {
            put("jsonrpc", "2.0"); put("id", 1); put("method", "initialize")
            put("params", JSONObject().apply {
                put("protocolVersion", "2025-03-26")
                put("capabilities", JSONObject())
                put("clientInfo", JSONObject().apply {
                    put("name", "lianshi-reader"); put("version", "6")
                })
            })
        }
        var session = hainaPost(init.toString(), null).second
        val notif = JSONObject().apply {
            put("jsonrpc", "2.0"); put("method", "notifications/initialized")
            put("params", JSONObject())
        }
        try { session = hainaPost(notif.toString(), session).second } catch (_: Exception) { }
        val call = JSONObject().apply {
            put("jsonrpc", "2.0"); put("id", 2); put("method", "tools/call")
            put("params", JSONObject().apply {
                put("name", "product_search_pro")
                put("arguments", JSONObject().apply {
                    put("product_query", kw); put("size", 30)
                })
            })
        }
        return parseHaina(hainaPost(call.toString(), session).first)
    }

    private fun hainaPost(body: String, session: String?): Pair<String, String?> {
        val conn = URL("https://gw-openapi.zhidemai.com/ai-mcp/streamable/mcp")
            .openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = 60000
            conn.doOutput = true
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json, text/event-stream")
            conn.setRequestProperty("MCP-Protocol-Version", "2025-03-26")
            conn.setRequestProperty("x-api-key", loadHainaKey())
            if (session != null) conn.setRequestProperty("Mcp-Session-Id", session)
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val newSession = conn.getHeaderField("Mcp-Session-Id")
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            var resp = stream?.readBytes()?.toString(Charsets.UTF_8) ?: ""
            if (code !in 200..299) throw Exception("HTTP $code")
            if (resp.contains("data:")) {
                var last = ""
                for (line in resp.split("\n")) {
                    val t = line.trim()
                    if (t.startsWith("data:")) last = t.substring(5).trim()
                }
                if (last.isNotEmpty()) resp = last
            }
            return resp to (newSession ?: session)
        } finally {
            conn.disconnect()
        }
    }

    private fun parseHaina(resp: String): List<Row> {
        val json = JSONObject(resp)
        if (json.has("error")) throw Exception("海纳返回错误")
        val result = json.optJSONObject("result") ?: throw Exception("海纳无结果")
        val rows = ArrayList<Row>()
        val content: JSONArray? = result.optJSONArray("content")
        if (content != null) {
            for (i in 0 until content.length()) {
                val text = content.optJSONObject(i)?.optString("text", "") ?: ""
                if (text.isEmpty()) continue
                try {
                    val inner = JSONObject(text)
                    var data = inner.optJSONArray("data")
                    if (data == null) data = inner.optJSONObject("data")?.optJSONArray("list")
                    if (data != null) {
                        for (j in 0 until data.length()) {
                            val row = data.optJSONObject(j) ?: continue
                            val title = row.optString("title", "")
                            val priceStr = row.optString("price", "")
                                .replace("¥", "").replace("￥", "").replace(",", "").trim()
                            val price = Regex("""(\d+(?:\.\d+)?)""").find(priceStr)
                                ?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
                            val liters = LianshiToolsLogic.titleLiters(title)
                            val perLiter = if (price > 0 && liters > 0) price / liters
                            else Double.MAX_VALUE
                            rows.add(Row(
                                row.optString("mall_name", row.optString("mall", "")),
                                title, price, perLiter, row.optString("url", "")))
                        }
                    }
                } catch (_: Exception) { }
            }
        }
        if (rows.isEmpty() && result.optBoolean("isError", false))
            throw Exception("接口未开通或参数错误")
        return rows.sortedWith(compareBy<Row> { it.perLiter }.thenBy { it.price })
    }
}
