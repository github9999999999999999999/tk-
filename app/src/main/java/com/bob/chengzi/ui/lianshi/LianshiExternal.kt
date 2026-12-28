package com.bob.chengzi.ui.lianshi

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.util.Locale

/**
 * 外跳 APP 工具：
 * 「选一个打开」页只预置 1 个 AI读书（跳 Gemini Notebook）+ 用户自己添加的 APP；
 * 另有跳豆包粘贴提示词（健康/基金问答用，只复制提示词再跳转）、
 * 金钱鼠下方五理财 APP 外跳（带基金代码复制，不荐股不交易）。
 * 只做跳转，不内置任何书源、内容或阅读配置，图标全部自绘不用对方 Logo。
 */
object LianshiExternal {

    const val DOUBAO_PACKAGE = "com.larus.nova"

    /** 点橙子「选一个打开」页唯一预置：AI读书 → Gemini Notebook（只负责跳转，不带任何内容）。 */
    val aiReadingTarget = JumpTarget(
        label = "AI读书",
        appName = "Gemini Notebook",
        packageName = "com.google.android.apps.labs.language.tailwind",
        downloadUrl = "https://play.google.com/store/apps/details?id=com.google.android.apps.labs.language.tailwind",
        iconType = 16
    )

    /** 跳转目标：标签、APP 名、包名、下载页、自绘图标类型（用于 AI读书 与金钱鼠下方五理财 APP）。 */
    data class JumpTarget(
        val label: String,
        val appName: String,
        val packageName: String,
        val downloadUrl: String,
        val iconType: Int,
        val candidatePackages: List<String> = listOf(packageName)
    )

    /**
     * 金钱鼠页下方五图标：常用理财 APP（Bob 手机都有）。
     * 包名 2026-12-25 逐个多源核实（应用商店包名栏/APK 信息页一致）：
     * 腾讯理财通 com.tencent.fortuneplat、蚂蚁财富 com.antfortune.wealth、
     * 雪球 com.xueqiu.android、同花顺 com.hexin.plat.android、
     * 东方财富 com.eastmoney.android.berlin。图标自绘，不用对方 Logo。
     */
    val financeTargets = listOf(
        JumpTarget("理财通", "腾讯理财通", "com.tencent.fortuneplat", "", 11),
        JumpTarget("蚂蚁财富", "蚂蚁财富", "com.antfortune.wealth", "", 12),
        JumpTarget("雪球", "雪球", "com.xueqiu.android", "", 13),
        JumpTarget("同花顺", "同花顺", "com.hexin.plat.android", "", 14),
        JumpTarget("东方财富", "东方财富", "com.eastmoney.android.berlin", "", 15)
    )

    /**
     * 跳理财 APP：输入框有基金代码先复制（取第一个 6 位代码，粘贴即查）
     * 并提示「代码已复制，粘贴搜索」；为空直接跳。
     * 未装明示不崩溃，不引导第三方下载。
     */
    fun openFinanceApp(activity: Activity, target: JumpTarget, codeText: String) {
        val code = Regex("[0-9]{6}").find(codeText)?.value
            ?: codeText.trim().takeIf { it.isNotEmpty() }
        if (code != null) {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("基金代码", code))
        }
        val launch = activity.packageManager.getLaunchIntentForPackage(target.packageName)
        if (launch == null) {
            AlertDialog.Builder(activity)
                .setTitle("还没装${target.appName}")
                .setMessage(
                    "这台手机还没装${target.appName}，先从手机自带应用商店装官方版本。" +
                        if (code != null) "\n\n基金代码 $code 已复制，装好打开粘贴搜索即可。" else ""
                )
                .setPositiveButton("知道了", null)
                .show()
            return
        }
        if (code != null) {
            Toast.makeText(activity, "代码已复制，粘贴搜索", Toast.LENGTH_LONG).show()
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { activity.startActivity(launch) }.onFailure {
            Toast.makeText(
                activity,
                "${target.appName}没打开" + if (code != null) "，代码已复制可粘贴搜索" else "",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    /**
     * 点橙子：打开三图标整页（7.2 Bob 实机定版，跟主页一样大，
     * 不再是居中弹窗）。版式在 LianshiJumpActivity，跳转逻辑不变。
     */
    fun showJumpPanel(activity: Activity) {
        activity.startActivity(Intent(activity, LianshiJumpActivity::class.java))
    }

    /**
     * 候选包名依次尝试，任一已装即启动主入口；
     * 都未装或全部启动失败才弹窗引导官方下载页，不崩溃、不引导第三方包。
     */
    /** 按包名依次尝试拉起目标 APP；未安装时弹官方下载页。 */
    fun openTarget(activity: Activity, target: JumpTarget) {
        for (pkg in target.candidatePackages) {
            val launch = activity.packageManager.getLaunchIntentForPackage(pkg) ?: continue
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { activity.startActivity(launch) }.isSuccess) return
        }
        showInstallDialog(activity, target)
    }


    private fun showInstallDialog(activity: Activity, target: JumpTarget) {
        AlertDialog.Builder(activity)
            .setTitle("还没装${target.appName}")
            .setMessage(
                "「${target.label}」打开的是${target.appName}，这台手机还没装。\n\n" +
                    "点「去下载」打开下载页，装好后回来点橙子再选「${target.label}」就能进。" +
                    "只从官方或手机自带应用商店装，别装第三方改包。"
            )
            .setPositiveButton("去下载") { _, _ ->
                runCatching {
                    activity.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(target.downloadUrl))
                    )
                }.onFailure {
                    Toast.makeText(activity, "打不开浏览器，地址：${target.downloadUrl}", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("先不装", null)
            .show()
    }

    /** 复制提示词后跳豆包；未装明示并保留已复制内容，可粘贴到任意 AI。 */
    fun copyAndOpenDoubao(activity: Activity, prompt: String) {
        val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("橙子提示词", prompt))
        val launch = activity.packageManager.getLaunchIntentForPackage(DOUBAO_PACKAGE)
        if (launch == null) {
            AlertDialog.Builder(activity)
                .setTitle("还没装豆包")
                .setMessage(
                    "提示词已经复制好了。装好豆包后打开粘贴发送即可；" +
                        "也可以直接粘贴到你常用的任意 AI 对话里，内容一样能用。"
                )
                .setPositiveButton("知道了", null)
                .show()
            return
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { activity.startActivity(launch) }.isSuccess
        Toast.makeText(
            activity,
            if (ok) "提示词已复制，打开豆包后粘贴发送" else "豆包没打开，提示词已复制，可粘贴到任意 AI",
            Toast.LENGTH_LONG
        ).show()
    }

    /**
     * 金钱鼠分散风险提示词：只带代码/名称/占比，不带具体金额。
     * items: (代码, 名称, 占比%)；categories: (类别, 占比%)。
     */
    fun fundPrompt(
        items: List<Triple<String, String, Double>>,
        categories: List<Pair<String, Double>>
    ): String {
        val sb = StringBuilder()
        sb.append("请帮我分析这组基金持仓的分散风险。只给了占比，没有金额。\n\n持仓（代码 名称 占比）：\n")
        for ((code, name, pct) in items) {
            sb.append("· $code $name ${String.format(Locale.US, "%.1f", pct)}%\n")
        }
        if (categories.isNotEmpty()) {
            sb.append("\n按类别粗分占比：\n")
            for ((cat, pct) in categories) {
                sb.append("· $cat ${String.format(Locale.US, "%.1f", pct)}%\n")
            }
        }
        sb.append(
            "\n请按这四点分析：1 集中度（单只是否过高）；2 股债比例是否失衡；" +
                "3 行业与风格重叠（持仓是否押在同一方向）；4 分散改进的思路（只讲结构，不荐具体基金）。\n" +
                "不要推荐买入或卖出任何具体基金，不要预测涨跌，不要给收益承诺。" +
                "最后用大白话总结：这组持仓最大的风险点是什么。"
        )
        return sb.toString()
    }

    /** 健康问豆包提示词：带护栏，中医通识科普口径。 */
    fun healthPrompt(question: String): String =
        "请用中医通识科普的角度回答我的问题，遵守这些边界：" +
            "只讲养生通识与经典源流，不做诊断、不开方、不给药材剂量与煎服法，" +
            "不替代医生；涉及明显不适提醒及时就医，胸痛、呼吸困难、意识不清、" +
            "大出血等急症提醒立即拨打 120。回答用大白话，先给结论再讲道理。\n\n" +
            "我的问题：" + question.trim()
}
