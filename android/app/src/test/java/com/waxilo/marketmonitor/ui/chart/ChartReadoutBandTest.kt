package com.waxilo.marketmonitor.ui.chart

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 横屏全屏读数带压缩（2026-12-28）：
 * - compact（全屏横屏）：单行 OHLC 带高 20dp，指标全关时**不再白留 18dp 空行**，每开一族指标加 12dp；
 * - 非 compact（竖屏）：沿用原公式，一个像素都不变。
 */
class ChartReadoutBandTest {
    @Test
    fun `竖屏读数带公式保持不变`() {
        assertEquals(46f, chartReadoutBandDp(readoutLines = 0, hasCandleReadout = true, compactReadout = false), 0f)
        assertEquals(46f, chartReadoutBandDp(readoutLines = 1, hasCandleReadout = true, compactReadout = false), 0f)
        assertEquals(58f, chartReadoutBandDp(readoutLines = 2, hasCandleReadout = true, compactReadout = false), 0f)
        assertEquals(18f, chartReadoutBandDp(readoutLines = 0, hasCandleReadout = false, compactReadout = false), 0f)
    }

    @Test
    fun `全屏紧凑读数带无指标不留空行`() {
        assertEquals(20f, chartReadoutBandDp(readoutLines = 0, hasCandleReadout = true, compactReadout = true), 0f)
    }

    @Test
    fun `全屏紧凑读数带按指标族数线性加高`() {
        assertEquals(32f, chartReadoutBandDp(readoutLines = 1, hasCandleReadout = true, compactReadout = true), 0f)
        assertEquals(44f, chartReadoutBandDp(readoutLines = 2, hasCandleReadout = true, compactReadout = true), 0f)
        assertEquals(56f, chartReadoutBandDp(readoutLines = 3, hasCandleReadout = true, compactReadout = true), 0f)
    }

    @Test
    fun `没有小条与指标时不预留读数高度`() {
        assertEquals(0f, chartReadoutBandDp(readoutLines = 0, hasCandleReadout = false, compactReadout = true), 0f)
        assertEquals(24f, chartReadoutBandDp(readoutLines = 2, hasCandleReadout = false, compactReadout = true), 0f)
    }
}
