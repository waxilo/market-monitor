package com.waxilo.marketmonitor.ui.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 读数带压缩（2026-12-28 全屏 / 2027-01-01 详情页）：
 * - 全屏单行紧凑（COMPACT_SINGLE_LINE）：OHLC 小条带高 20dp，指标全关不再白留空行；
 * - 竖屏详情页双行紧凑（COMPACT_TWO_LINE）：小条带高 24dp，指标全关同样不留空行；
 * - 常规（NORMAL）：沿用旧公式，未切换的布局一个像素都不变。
 */
class ChartReadoutBandTest {
    @Test
    fun `常规读数带公式保持不变`() {
        assertEquals(46f, chartReadoutBandDp(0, true, ReadoutStyle.NORMAL), 0f)
        assertEquals(46f, chartReadoutBandDp(1, true, ReadoutStyle.NORMAL), 0f)
        assertEquals(58f, chartReadoutBandDp(2, true, ReadoutStyle.NORMAL), 0f)
        assertEquals(18f, chartReadoutBandDp(0, false, ReadoutStyle.NORMAL), 0f)
    }

    @Test
    fun `全屏单行紧凑读数带无指标不留空行`() {
        assertEquals(20f, chartReadoutBandDp(0, true, ReadoutStyle.COMPACT_SINGLE_LINE), 0f)
    }

    @Test
    fun `全屏单行紧凑读数带按指标族数线性加高`() {
        assertEquals(32f, chartReadoutBandDp(1, true, ReadoutStyle.COMPACT_SINGLE_LINE), 0f)
        assertEquals(44f, chartReadoutBandDp(2, true, ReadoutStyle.COMPACT_SINGLE_LINE), 0f)
        assertEquals(56f, chartReadoutBandDp(3, true, ReadoutStyle.COMPACT_SINGLE_LINE), 0f)
    }

    @Test
    fun `竖屏紧凑双行读数带无指标不留空行`() {
        assertEquals(24f, chartReadoutBandDp(0, true, ReadoutStyle.COMPACT_TWO_LINE), 0f)
    }

    @Test
    fun `竖屏紧凑双行读数带按指标族数线性加高`() {
        assertEquals(36f, chartReadoutBandDp(1, true, ReadoutStyle.COMPACT_TWO_LINE), 0f)
        assertEquals(48f, chartReadoutBandDp(2, true, ReadoutStyle.COMPACT_TWO_LINE), 0f)
        assertEquals(60f, chartReadoutBandDp(3, true, ReadoutStyle.COMPACT_TWO_LINE), 0f)
    }

    @Test
    fun `竖屏紧凑双行在每个指标档位都比旧公式至少省 10dp 主图高度`() {
        for (lines in 0..3) {
            val legacy = chartReadoutBandDp(lines, true, ReadoutStyle.NORMAL)
            val compact = chartReadoutBandDp(lines, true, ReadoutStyle.COMPACT_TWO_LINE)
            assertTrue(
                "指标 $lines 行时紧凑读数带应至少省 10dp，实际省 ${legacy - compact}dp",
                legacy - compact >= 10f,
            )
        }
    }

    @Test
    fun `没有小条时紧凑样式按指标行数计高而不留空行`() {
        for (style in listOf(ReadoutStyle.COMPACT_SINGLE_LINE, ReadoutStyle.COMPACT_TWO_LINE)) {
            assertEquals(0f, chartReadoutBandDp(0, false, style), 0f)
            assertEquals(24f, chartReadoutBandDp(2, false, style), 0f)
        }
    }
}
