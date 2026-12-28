package com.bob.chengzi.ui.lianshi

import androidx.annotation.Keep

/**
 * 长截图地基纯逻辑（阶段4）：切段计划 + OCR 段文本合并去重。
 * 初稿由 SCNet-Max 生成，经审改：段高按宽高比取（宽的 2 倍，夹 1200..2400）、
 * 重叠为段高 1/10、末段贴底不留碎段、合并前按段号排序。
 * 本轮只做地基，不做假 UI、不宣称 AI/OCR 已可用；接 OCR 引擎时喂 plan 的段区间，
 * 识别结果喂 mergeOcr，低置信/空段清单原样标给用户，不编造。
 */
@Keep
object LianshiLongImage {

    /** 宽于此才可能读清字；54px 宽的压坏图直接判定不可读。 */
    const val MIN_READABLE_WIDTH = 200
    const val MAX_SEGMENTS = 30
    const val LOW_CONFIDENCE_THRESHOLD = 0.6f

    data class Segment(val index: Int, val top: Int, val bottom: Int) {
        val height: Int get() = bottom - top
    }

    data class Plan(
        val readable: Boolean,
        val reason: String,
        val segments: List<Segment>,
        val segmentHeight: Int,
        val overlap: Int,
        val aspectRatio: Double
    )

    /**
     * 切段计划：段高 = 宽×2（单段宽高比约 1:2，OCR 友好）夹在 1200..2400，
     * 相邻段重叠段高 1/10（夹 100..240）防切断一行字，末段贴底。
     * 过窄/尺寸非法/超最大段数判定不可读并给原因，不硬切。
     */
    fun plan(
        width: Int,
        height: Int,
        maxSegments: Int = MAX_SEGMENTS,
        minWidth: Int = MIN_READABLE_WIDTH
    ): Plan {
        val aspect = if (width > 0) height.toDouble() / width else 0.0
        val segmentHeight = (width * 2).coerceIn(1200, 2400)
        val overlap = (segmentHeight / 10).coerceIn(100, 240)
        fun unreadable(reason: String) =
            Plan(false, reason, emptyList(), segmentHeight, overlap, aspect)
        if (width <= 0 || height <= 0) {
            return unreadable("图片尺寸非法（${width}×${height}），读不了")
        }
        if (width < minWidth) {
            return unreadable(
                "图片只有 ${width}px 宽（少于 ${minWidth}px），文字已被压坏读不清；" +
                    "请发原图文件，或分段截屏再发"
            )
        }
        if (height <= segmentHeight) {
            return Plan(true, "", listOf(Segment(0, 0, height)), segmentHeight, overlap, aspect)
        }
        val step = segmentHeight - overlap
        val tops = ArrayList<Int>()
        var top = 0
        while (top + segmentHeight < height) {
            tops.add(top)
            top += step
        }
        // 末段贴底取满段高，避免尾巴碎段；与上一段重叠变大由合并去重消化
        tops.add(maxOf(top, height - segmentHeight).coerceAtMost(height - 1))
        if (tops.size > maxSegments) {
            return unreadable(
                "图片太长（${width}×${height}），需要 ${tops.size} 段，超过上限 $maxSegments 段；" +
                    "请分几次截屏再发"
            )
        }
        val segments = tops.mapIndexed { index, t ->
            Segment(index, t, minOf(t + segmentHeight, height))
        }
        return Plan(true, "", segments, segmentHeight, overlap, aspect)
    }

    data class OcrSegment(val index: Int, val text: String, val confidence: Float? = null)

    data class MergeResult(
        val text: String,
        val lowConfidenceIndices: List<Int>,
        val emptyIndices: List<Int>
    )

    /**
     * 合并各段 OCR 文本：按段号排序，相邻段重叠区的相同行只留一份
     * （取最大首尾重合行数，行比较忽略首尾与内部多余空白）。
     * 低置信（<0.6）与空段段号单列清单，调用方须标出，不许默默当读准了。
     */
    fun mergeOcr(
        segments: List<OcrSegment>,
        lowThreshold: Float = LOW_CONFIDENCE_THRESHOLD
    ): MergeResult {
        val sorted = segments.sortedBy { it.index }
        val low = sorted
            .filter { it.confidence != null && it.confidence < lowThreshold }
            .map { it.index }
        val empty = sorted.filter { it.text.isBlank() }.map { it.index }
        val merged = ArrayList<String>()
        for (segment in sorted) {
            val lines = segment.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            var overlapLines = 0
            val maxOverlap = minOf(lines.size, merged.size)
            for (k in maxOverlap downTo 1) {
                var same = true
                for (i in 0 until k) {
                    if (normalize(merged[merged.size - k + i]) != normalize(lines[i])) {
                        same = false
                        break
                    }
                }
                if (same) {
                    overlapLines = k
                    break
                }
            }
            merged.addAll(lines.drop(overlapLines))
        }
        return MergeResult(merged.joinToString("\n"), low, empty)
    }

    private fun normalize(line: String): String =
        line.trim().replace(Regex("\\s+"), " ")
}
