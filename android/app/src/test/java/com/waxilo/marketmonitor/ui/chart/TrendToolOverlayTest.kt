package com.waxilo.marketmonitor.ui.chart

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 直线工具两阶段的辅助元素绘制决策（2026-12-28）：
 * - 第一点：画横竖虚线准星（未动过在图中央待命），不画预览线与圆点；
 * - 第二点：隐藏横竖虚线准星，画预览无限直线 + 起点圆点 + 终点圆点。
 */
class TrendToolOverlayTest {

    // 主图矩形：宽 1200、y 在 100..700
    private val left = 0f
    private val top = 100f
    private val right = 1200f
    private val bottom = 700f

    private fun overlay(
        active: Boolean = true,
        seed: Offset? = null,
        cursor: Offset? = null,
    ) = trendToolOverlay(active, seed, cursor, left, top, right, bottom)

    @Test
    fun `非直线工具——不产出任何辅助元素`() {
        val s = overlay(active = false, seed = Offset(100f, 200f), cursor = Offset(300f, 400f))
        assertNull(s.crosshair)
        assertNull(s.previewLine)
        assertNull(s.seedDot)
        assertNull(s.endDot)
    }

    @Test
    fun `第一点待命——准星在图中央，无预览线与圆点`() {
        val s = overlay(seed = null, cursor = null)
        assertEquals(Offset(600f, 400f), s.crosshair)
        assertNull(s.previewLine)
        assertNull(s.seedDot)
        assertNull(s.endDot)
    }

    @Test
    fun `第一点已拖准星——准星跟到拖动位置，仍无虚线以外的元素`() {
        val s = overlay(seed = null, cursor = Offset(260f, 520f))
        assertEquals(Offset(260f, 520f), s.crosshair)
        assertNull(s.previewLine)
        assertNull(s.seedDot)
        assertNull(s.endDot)
    }

    @Test
    fun `第二点——隐藏虚线准星，画预览无限直线与起终点圆点`() {
        val seed = Offset(200f, 500f)
        val cursor = Offset(500f, 350f)
        val s = overlay(seed = seed, cursor = cursor)

        assertNull("第二点阶段不应再画横竖虚线准星", s.crosshair)
        assertEquals(seed, s.seedDot)
        assertEquals(cursor, s.endDot)

        val span = s.previewLine
        assertNotNull(span)
        val (a, b) = span!!
        // 斜率 = -150 / 300 = -0.5，无限延长裁到主图 [0,1200]×[100,700]：
        // 左边 x=0 处 y = 500 - (-0.5*200)? 直线 y = 600 - 0.5x：x=0 → y=600；y=100 → x=1000
        assertEquals(0f, a.x, 0.01f)
        assertEquals(600f, a.y, 0.01f)
        assertEquals(1000f, b.x, 0.01f)
        assertEquals(100f, b.y, 0.01f)
    }

    @Test
    fun `第二点准星刚压种子——无虚线准星也不画退化预览线，起终点圆点照常`() {
        val seed = Offset(300f, 400f)
        val s = overlay(seed = seed, cursor = seed)
        assertNull(s.crosshair)
        assertNull(s.previewLine)
        assertEquals(seed, s.seedDot)
        assertEquals(seed, s.endDot)
    }

    @Test
    fun `第二点未显式设准星——退回种子位置，与旧版 crosshairPos 兜底一致`() {
        val seed = Offset(300f, 400f)
        val s = overlay(seed = seed, cursor = null)
        assertNull(s.crosshair)
        assertNull(s.previewLine)
        assertEquals(seed, s.seedDot)
        assertEquals(seed, s.endDot)
    }

    @Test
    fun `第二点水平与垂直预览线——正确横贯或竖贯主图`() {
        val h = overlay(seed = Offset(200f, 350f), cursor = Offset(900f, 350f))
        assertNull(h.crosshair)
        val hp = h.previewLine!!
        assertEquals(0f, hp.first.x, 0.01f)
        assertEquals(1200f, hp.second.x, 0.01f)
        assertEquals(350f, hp.first.y, 0.01f)
        assertEquals(350f, hp.second.y, 0.01f)
        assertEquals(Offset(900f, 350f), h.endDot)

        val v = overlay(seed = Offset(700f, 200f), cursor = Offset(700f, 600f))
        assertNull(v.crosshair)
        val vp = v.previewLine!!
        assertEquals(700f, vp.first.x, 0.01f)
        assertEquals(700f, vp.second.x, 0.01f)
        assertEquals(100f, minOf(vp.first.y, vp.second.y), 0.01f)
        assertEquals(700f, maxOf(vp.first.y, vp.second.y), 0.01f)
    }

    @Test
    fun `非法非有限坐标——不画虚线也不崩`() {
        val s = overlay(seed = Offset(100f, 200f), cursor = Offset(Float.NaN, 300f))
        assertNull(s.crosshair)
        assertNull(s.previewLine)
    }
}
