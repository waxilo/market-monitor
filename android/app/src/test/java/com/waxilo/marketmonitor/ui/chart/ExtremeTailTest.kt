package com.waxilo.marketmonitor.ui.chart

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 极值标线尾的落位规则（纯几何，与桌面端 `EXT_LINE_LEN` 同一公式）。
 *
 * 2026-12-08 用户「最高最低两个价格也参考桌面端实现，不再使用价格签」：
 * 虚线从拉满右轴改成币安式短标 —— 从极值 K 线往右一条短虚线、线尾直接标数字。
 * 线尾落位有三条规则，这里的断言就是它们的取值：
 * - 正常：足长（28dp 折算的 px）；
 * - 线尾 + 数字会越出绘图区：缩短到「绘图区右缘 − 数字宽 − 尾垫」；
 * - 极端贴右：兜底最小线段（短一点也比没有强）。
 *
 * ⚠️ 不能无条件减数字宽度 —— 那会让线永远只剩兜底长度（桌面端 2026-12-05 实测踩过）。
 */
class ExtremeTailTest {

    // 统一换算：1dp = 3px（虚构密度），足长 28dp = 84px、尾垫 8dp = 24px、
    // 最小段 2dp = 6px、字间 4dp = 12px
    private val lineLen = 84f
    private val tailPad = 24f
    private val minSeg = 6f

    private fun tail(x0: Float, plotWidth: Float, textWidth: Float) =
        extremeTailX(x0, plotWidth, textWidth, lineLen, tailPad, minSeg)

    /** ① 正常：极值 K 离右缘远，线走足长。 */
    @Test
    fun fullLengthWhenRoomy() {
        assertEquals(184f, tail(100f, plotWidth = 800f, textWidth = 40f), 1e-4f)
    }

    /** ② 线尾 + 数字会越界：线缩短，数字整体收进绘图区。 */
    @Test
    fun shortenedWhenTailWouldOverflow() {
        // 足长 100+84=184，数字需要 184+12+40=236 ≤ 800 不越界 —— 换个更贴边的 x0
        // x0=700：足长 784，右缘预算 = 800-40-24 = 736 ⇒ 缩到 736
        assertEquals(736f, tail(700f, plotWidth = 800f, textWidth = 40f), 1e-4f)
    }

    /** ③ 极端贴右：预算比「x0 + 最小段」还小，兜底走最小段。 */
    @Test
    fun floorAtMinSegmentWhenPinnedRight() {
        // x0=796：预算 736 < 796+6 ⇒ 兜底 802
        assertEquals(802f, tail(796f, plotWidth = 800f, textWidth = 40f), 1e-4f)
    }

    /** ④ 兜底段也可能越出右缘（贴着最后一根画）——维持兜底值不越算越短。 */
    @Test
    fun tailNeverBelowMinSegment() {
        val t = tail(799f, plotWidth = 800f, textWidth = 200f)
        assertEquals(799f + minSeg, t, 1e-4f)
    }

    /** ⑤ x0 在最左端（极值是窗口第一根，xOf 被夹到 0）：线照常足长。 */
    @Test
    fun leftmostCandleStillFullLength() {
        assertEquals(84f, tail(0f, plotWidth = 800f, textWidth = 40f), 1e-4f)
    }
}
