package com.bob.chengzi.ui.lianshi

import android.app.AlertDialog
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.bob.chengzi.ui.lianshi.LianshiUi.dp
import com.bob.chengzi.ui.lianshi.LianshiUi.gold
import com.bob.chengzi.ui.lianshi.LianshiUi.goldLight
import com.bob.chengzi.ui.lianshi.LianshiUi.lp
import com.bob.chengzi.ui.lianshi.LianshiUi.maroon
import com.bob.chengzi.ui.lianshi.LianshiUi.muted
import com.bob.chengzi.ui.lianshi.LianshiUi.rounded
import com.bob.chengzi.ui.lianshi.LianshiUi.tv
import com.bob.chengzi.ui.lianshi.LianshiUi.vbox
import com.bob.chengzi.ui.lianshi.LianshiVisualLogic.TYPE_COMIC

/** 漫画页预览：一页一页往下看，点图看大图；可单页保存或全部保存到相册（Pictures/Lianshi）。 */
class LianshiComicPagesActivity : LianshiToolActivity() {

    private val projectId: String get() = intent.getStringExtra(LianshiVisualListActivity.EXTRA_ID).orEmpty()
    private lateinit var listBox: LinearLayout
    private var saving = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = LianshiVisualStore.load(this, TYPE_COMIC, projectId)
        val list = page("漫画页", p?.title ?: "预览") { finish() }
        list.addView(primaryBtn("保存全部页面到相册") { saveAll() })
        list.addView(note("每页图存在手机里；点图可以看大图。保存到相册的位置是 Pictures/Lianshi。"))
        listBox = vbox(this)
        list.addView(listBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    override fun onResume() {
        super.onResume()
        if (::listBox.isInitialized) refresh()
    }

    private fun refresh() {
        listBox.removeAllViews()
        val files = LianshiVisualStore.pageFiles(this, TYPE_COMIC, projectId)
        if (files.isEmpty()) {
            listBox.addView(note("还没有拼好的漫画页。回上一页点「排版成漫画页」。"))
            return
        }
        files.forEachIndexed { i, f ->
            val bmp = LianshiVisualUi.decodeSampled(f, 1500)
            listBox.addView(tv("第 ${i + 1} 页", 13.5f, gold, bold = true).apply {
                setPadding(dp(4), dp(12), 0, dp(6))
            })
            if (bmp != null) {
                val iv = ImageView(this).apply {
                    setImageBitmap(bmp)
                    adjustViewBounds = true
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    isClickable = true
                    contentDescription = "第${i + 1}页"
                    setOnClickListener { showBig(f) }
                }
                listBox.addView(iv, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            } else {
                listBox.addView(note("这一页图打不开，回上一页重新排版试试。"))
            }
            listBox.addView(tv("保存这一页到相册", 13f, maroon, bold = true).apply {
                gravity = Gravity.CENTER
                background = rounded(android.graphics.Color.rgb(255, 253, 247), 12, goldLight, 1)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                isClickable = true
                isFocusable = true
                setOnClickListener { saveOne(f, i) }
            }, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8)
                bottomMargin = dp(14)
            })
        }
    }

    private fun showBig(f: java.io.File) {
        val bmp = LianshiVisualUi.decodeSampled(f, 1600) ?: return
        val iv = ImageView(this).apply {
            setImageBitmap(bmp)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val dialog = AlertDialog.Builder(this).setView(iv).create()
        iv.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun baseName(): String {
        val p = LianshiVisualStore.load(this, TYPE_COMIC, projectId)
        return LianshiVisualLogic.safeFileName(p?.title ?: "漫画")
    }

    private fun saveOne(f: java.io.File, i: Int) {
        val bmp = LianshiVisualUi.decodeSampled(f, 1800)
        if (bmp == null) {
            toast("这一页打不开")
            return
        }
        val where = LianshiVisualUi.saveToGallery(this, bmp, baseName() + "_第${i + 1}页")
        toast(if (where != null) "已保存到$where" else "保存失败，检查手机存储空间")
    }

    private fun saveAll() {
        if (saving) return
        val files = LianshiVisualStore.pageFiles(this, TYPE_COMIC, projectId)
        if (files.isEmpty()) {
            toast("还没有拼好的漫画页")
            return
        }
        if (saving) return
        saving = true
        toast("正在保存 ${files.size} 页到相册…")
        val name = baseName()
        async(work = {
            var ok = 0
            files.forEachIndexed { i, f ->
                val bmp = LianshiVisualUi.decodeSampled(f, 1800) ?: return@forEachIndexed
                if (LianshiVisualUi.saveToGallery(this, bmp, "${name}_第${i + 1}页") != null) ok++
                bmp.recycle()
            }
            ok
        }) { ok, err ->
            saving = false
            toast(
                when {
                    err != null -> "保存失败：${LianshiVisualUi.friendly(err)}"
                    ok == null || ok == 0 -> "一页都没保存成功，检查存储空间"
                    else -> "已保存 $ok 页到相册（Pictures/Lianshi）"
                }
            )
        }
    }
}
