package com.bob.chengzi.ui.lianshi

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** AI漫画 / AI出图 页面共用的小工具。 */
internal object LianshiVisualUi {

    fun friendly(err: Throwable?): String {
        val m = err?.message ?: "未知错误"
        return when {
            m.contains("timeout", true) || m.contains("timed out", true) -> "等太久超时了"
            m.contains("Unable to resolve host", true) -> "网络连不上"
            else -> m
        }
    }

    fun needImageConfig(activity: Activity): LianshiImageLogic.ImageConfig? {
        val cfg = LianshiImageStore.load(activity)
        val err = LianshiImageLogic.validate(cfg)
        if (err == null) return cfg
        AlertDialog.Builder(activity)
            .setTitle("还没配好出图模型")
            .setMessage("$err。\n出图用的是云端的图像模型（按张计费）。先去「出图设置」选一家、填 Key，再回来出图。")
            .setPositiveButton("去出图设置") { _, _ ->
                activity.startActivity(Intent(activity, LianshiImageSettingsActivity::class.java))
            }
            .setNegativeButton("取消", null)
            .show()
        return null
    }

    fun formatTime(ms: Long): String {
        if (ms <= 0L) return "—"
        val fmt = if (System.currentTimeMillis() - ms < 24 * 3600_000L) "HH:mm" else "MM-dd HH:mm"
        return SimpleDateFormat(fmt, Locale.CHINA).format(Date(ms))
    }

    fun decodeSampled(file: File?, maxSide: Int): Bitmap? {
        if (file == null || !file.isFile) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) return null
            var sample = 1
            while (maxOf(w, h) / sample > maxSide) sample *= 2
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (_: Throwable) {
            null
        }
    }

    fun saveToGallery(context: Context, bitmap: Bitmap, displayName: String): String? {
        val name = if (displayName.lowercase().endsWith(".jpg")) displayName else "$displayName.jpg"
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Lianshi")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                } ?: return null
                "相册 Pictures/Lianshi"
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "Lianshi").apply { mkdirs() }
                val f = File(dir, name)
                FileOutputStream(f).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                "App 图片目录 ${f.absolutePath}"
            }
        } catch (_: Throwable) {
            null
        }
    }
}
