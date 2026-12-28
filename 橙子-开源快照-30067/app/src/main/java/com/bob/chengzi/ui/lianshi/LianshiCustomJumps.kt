package com.bob.chengzi.ui.lianshi

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.widget.Toast

/**
 * 自定义跳转目标（「选一个打开」页用户自选的 APP）：
 * 只存包名 + 显示名（用 APP 自己的名字），存在 lianshi_tools prefs，
 * 同包名覆盖安装更新不会丢（卸载重装才清）。
 * 存储格式：每行 "包名\t名字"，纯文本，单测可直接测解析。
 */
object LianshiCustomJumps {
    const val PREFS = "lianshi_tools"
    const val KEY = "jump_custom_apps"

    data class Item(val packageName: String, val label: String)

    fun parse(raw: String?): List<Item> {
        if (raw.isNullOrEmpty()) return emptyList()
        val out = ArrayList<Item>()
        val seen = HashSet<String>()
        for (line in raw.split('\n')) {
            if (line.isBlank()) continue
            val tab = line.indexOf('\t')
            val pkg = (if (tab >= 0) line.substring(0, tab) else line).trim()
            if (pkg.isEmpty() || !seen.add(pkg)) continue
            val label = (if (tab >= 0) line.substring(tab + 1) else "")
                .trim().ifEmpty { pkg }
            out.add(Item(pkg, label))
        }
        return out
    }

    fun encode(items: List<Item>): String = items.joinToString("\n") { item ->
        val safeLabel = item.label.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()
        item.packageName.trim() + "\t" + safeLabel.ifEmpty { item.packageName.trim() }
    }

    fun load(context: Context): List<Item> =
        parse(prefs(context).getString(KEY, null))

    fun save(context: Context, items: List<Item>) {
        prefs(context).edit().putString(KEY, encode(items)).apply()
    }

    fun add(context: Context, packageName: String, label: String): List<Item> {
        val pkg = packageName.trim()
        val name = label.trim().ifEmpty { pkg }
        val cur = load(context).toMutableList()
        if (cur.none { it.packageName == pkg }) cur.add(Item(pkg, name))
        save(context, cur)
        return cur
    }

    fun remove(context: Context, packageName: String): List<Item> {
        val cur = load(context).filterNot { it.packageName == packageName }
        save(context, cur)
        return cur
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 打开用户自选的 APP；卸载了/没有桌面入口时明示提示，不崩溃。 */
    fun open(activity: Activity, item: Item) {
        val launch = activity.packageManager.getLaunchIntentForPackage(item.packageName)
        if (launch == null) {
            Toast.makeText(
                activity,
                "「${item.label}」这台手机还没装，长按图标可以移除",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { activity.startActivity(launch) }.isFailure) {
            Toast.makeText(activity, "「${item.label}」没打开", Toast.LENGTH_LONG).show()
        }
    }

    /** 长按自定义图标：确认后只删这个跳转图标，不卸载 APP。 */
    fun confirmRemove(activity: Activity, item: Item, onRemoved: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle("移除自定义跳转")
            .setMessage("把「${item.label}」从「选一个打开」里移除吗？\n只删这个图标，不会卸载 APP。")
            .setPositiveButton("移除") { _, _ ->
                remove(activity, item.packageName)
                onRemoved()
            }
            .setNegativeButton("先留着", null)
            .show()
    }
}
