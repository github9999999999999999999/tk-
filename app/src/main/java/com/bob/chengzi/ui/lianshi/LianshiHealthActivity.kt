package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.widget.EditText
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * 健康恢复（阶段6，移植 v24 body7）：中医为主、本地健康记录（旧 prefs 回退）。
 * 「读经典 · 学养生」下 4 张卡片点开直接弹系统文件选择器，选完进入各自独立的
 * 本地书库页（中医经典书目 / 四季养生与日常起居 / 常用穴位 / 经典名方源流），
 * 不再展示内置文字页；问豆包走复制提示词外跳；医书只在独立本地库存放和阅读，
 * 不进入阅读书架。全程标注不替代医生、不诊断；倪海厦 APP 内容不预置不复制。
 */
class LianshiHealthActivity : LianshiToolActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showMain()
    }

    private fun disclaimerCard(): LinearLayout {
        val c = vbox(this).apply {
            background = rounded(Color.rgb(252, 237, 213), 14, LianshiUi.gold, 1)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) }
        }
        c.addView(tv(LianshiToolsLogic.HEALTH_DISCLAIMER, 13.5f,
            Color.rgb(140, 32, 48)).apply {
            setLineSpacing(dp(5).toFloat(), 1.18f)
        })
        return c
    }

    private fun showMain() {
        val list = page("健康", "中医为主 · 养生通识 · 不替代医生")
        list.addView(disclaimerCard())
        list.addView(section("读经典 · 学养生"))
        list.addView(card("中医经典书目", "黄帝内经 · 伤寒论 · 金匮要略 · 神农本草经等导读") {
            pickBooksToImport(REQ_PICK_CLASSICS)
        })
        list.addView(card("四季养生与日常起居", "顺时调养 · 饮食起居 · 情志运动（中医通识）") {
            pickBooksToImport(REQ_PICK_YANGSHENG)
        })
        list.addView(card("常用穴位", "足三里 · 合谷 · 内关 · 涌泉等定位与保健按摩") {
            pickBooksToImport(REQ_PICK_ACUPOINTS)
        })
        list.addView(card("经典名方源流", "四君子汤 · 六味地黄丸等组成与出处（须医师辨证）") {
            pickBooksToImport(REQ_PICK_FORMULAS)
        })
        list.addView(section("记一记"))
        list.addView(card("问豆包（中医问题）", "输入问题，自动拼护栏提示词复制后跳豆包粘贴发送；只讲通识不诊断不开方") {
            askDoubao()
        })
        list.addView(card("我的健康记录", "睡眠饮食 · 身体感受 · 就医用药，只存本机") {
            showRecords()
        })
        list.addView(section("医书库"))
        list.addView(card("我的医书", "点此选文件批量导入 ${LianshiBookText.SUPPORTED_LABEL}，" +
            "或 ${LianshiBookText.ARCHIVE_LABEL}") {
            pickBooksToImport(REQ_PICK_MEDICAL)
        })
    }

    /** 健康页卡片就是导入入口：点卡片直接弹系统文件选择器，可多选；选完进对应本地库页导入并展示。 */
    private fun pickBooksToImport(requestCode: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            putExtra(Intent.EXTRA_MIME_TYPES, PICK_MIME_TYPES)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, requestCode)
        } catch (_: ActivityNotFoundException) {
            toast("这台手机没有文件选择器")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val library = PICK_LIBRARIES[requestCode] ?: return
        if (resultCode != RESULT_OK) return
        val uris = LinkedHashSet<Uri>()
        data?.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i)?.uri?.let(uris::add)
        }
        data?.data?.let(uris::add)
        if (uris.isEmpty()) {
            toast("没有选到文件")
            return
        }
        startActivity(Intent(this, LianshiMedicalBooksActivity::class.java).apply {
            putParcelableArrayListExtra(LianshiMedicalBooksActivity.EXTRA_IMPORT_URIS, ArrayList(uris))
            putExtra(LianshiMedicalBooksActivity.EXTRA_LIBRARY_ID, library.first)
            putExtra(LianshiMedicalBooksActivity.EXTRA_LIBRARY_TITLE, library.second)
        })
    }

    // ---------- 健康记录（只存本机，旧 prefs 回退） ----------
    private fun loadRecords(): JSONArray = try {
        JSONArray(prefString("health_records_json", "[]"))
    } catch (_: Exception) { JSONArray() }

    private fun today(): String {
        val c = Calendar.getInstance()
        return "%04d-%02d-%02d".format(c.get(Calendar.YEAR),
            c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    private fun showRecords() {
        val list = page("我的健康记录", "只保存在这台手机 · 不上传") { showMain() }
        val input = editField("记一条，如：睡眠 7 小时，晨起口干；或就医/用药（遵医嘱）", "")
        input.minLines = 2
        list.addView(input)
        list.addView(primaryBtn("＋ 记下（自动带今天日期）") {
            val text = input.text.toString().trim()
            if (text.isEmpty()) return@primaryBtn
            val arr = loadRecords()
            val next = JSONArray()
            next.put(JSONObject().apply {
                put("date", today()); put("text", text)
            })
            for (i in 0 until arr.length()) next.put(arr.optJSONObject(i))
            putPref("health_records_json", next.toString())
            showRecords()
        })
        val arr = loadRecords()
        if (arr.length() == 0) {
            list.addView(note("还没有记录。把睡眠、饮食、身体感受、就医与用药（遵医嘱）简单记下来，" +
                "复诊时给医生看，比凭记忆说更准。"))
        }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val card = vbox(this).apply {
                background = rounded(Color.rgb(255, 253, 247), 14, LianshiUi.goldLight, 1)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                elevation = dp(2).toFloat()
                layoutParams = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) }
            }
            card.addView(tv(o.optString("date"), 13f, LianshiUi.gold, bold = true))
            card.addView(tv(o.optString("text"), 15.5f, LianshiUi.ink).apply {
                setLineSpacing(dp(5).toFloat(), 1.18f)
                setPadding(0, dp(5), 0, 0)
                setTextIsSelectable(true)
            })
            card.addView(tv("删除这条", 13f, LianshiUi.maroon, bold = true).apply {
                setPadding(0, dp(8), 0, 0)
                isClickable = true
                setOnClickListener {
                    AlertDialog.Builder(this@LianshiHealthActivity)
                        .setTitle("删除这条记录？")
                        .setPositiveButton("删除") { _, _ ->
                            val cur = loadRecords()
                            val next = JSONArray()
                            for (j in 0 until cur.length())
                                if (j != i) next.put(cur.optJSONObject(j))
                            putPref("health_records_json", next.toString())
                            showRecords()
                        }
                        .setNegativeButton("取消", null).show()
                }
            })
            list.addView(card)
        }
    }

    /** 问豆包：APP 内输入问题，拼护栏提示词复制后外跳豆包。 */
    private fun askDoubao() {
        val input = EditText(this).apply {
            hint = "如：冬天手脚凉，日常起居怎么调养？"
            minLines = 3
            gravity = android.view.Gravity.TOP
        }
        AlertDialog.Builder(this)
            .setTitle("问豆包（中医问题）")
            .setMessage("只讲中医通识，不诊断不开方不给剂量；身体明显不适请就医，急症拨 120。")
            .setView(input)
            .setPositiveButton("复制并跳豆包") { _, _ ->
                val q = input.text.toString().trim()
                if (q.isEmpty()) toast("先输入问题")
                else LianshiExternal.copyAndOpenDoubao(this, LianshiExternal.healthPrompt(q))
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private companion object {
        const val REQ_PICK_MEDICAL = 7101
        const val REQ_PICK_CLASSICS = 7102
        const val REQ_PICK_YANGSHENG = 7103
        const val REQ_PICK_ACUPOINTS = 7104
        const val REQ_PICK_FORMULAS = 7105

        /** 入口 → 独立本地库（library_id 必须与 LianshiMedicalBooksActivity 的合法 id 一致）。 */
        val PICK_LIBRARIES: Map<Int, Pair<String, String>> = mapOf(
            REQ_PICK_MEDICAL to (LianshiMedicalBooksActivity.LIB_MEDICAL to "我的医书"),
            REQ_PICK_CLASSICS to (LianshiMedicalBooksActivity.LIB_CLASSICS to "中医经典书目"),
            REQ_PICK_YANGSHENG to (LianshiMedicalBooksActivity.LIB_YANGSHENG to "四季养生与日常起居"),
            REQ_PICK_ACUPOINTS to (LianshiMedicalBooksActivity.LIB_ACUPOINTS to "常用穴位"),
            REQ_PICK_FORMULAS to (LianshiMedicalBooksActivity.LIB_FORMULAS to "经典名方源流")
        )

        val PICK_MIME_TYPES = arrayOf(
            "text/plain",
            "text/html",
            "text/markdown",
            "text/rtf",
            "application/rtf",
            "application/epub+zip",
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.oasis.opendocument.text",
            "application/x-fictionbook+xml",
            "application/xml",
            "application/zip",
            "application/x-zip-compressed",
            "application/octet-stream"
        )
    }
}
