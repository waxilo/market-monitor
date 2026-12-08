package com.waxilo.marketmonitor.ui.chart

import com.waxilo.marketmonitor.domain.repository.ChartLineKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 直线拖动预览合并（`mergeTrendPreview`）的规则断言（2026-12-08）。
 *
 * 背景：拖已有直线的逐帧预览从「ViewModel 草稿链路」改为图内本地 state（对齐桌面端
 * 同步重画），合并规则是本改动的核心语义 —— 预览必须**顶替**同 id 的保存线，
 * 且以原线为基底 copy（备注 / 价牌 / 虚线 / 告警色不丢），其余线一根不少。
 */
class TrendPreviewMergeTest {

    private val a1 = TrendAnchor(10.5, 83000.0)
    private val a2 = TrendAnchor(20.5, 83500.0)
    private val movedA1 = TrendAnchor(11.2, 83100.0)

    private fun trend(id: Long, a1: TrendAnchor, a2: TrendAnchor, dashed: Boolean = true, note: String? = "n") =
        DrawGuideLine(
            id = id,
            kind = ChartLineKind.TREND,
            anchor1 = a1,
            anchor2 = a2,
            dashed = dashed,
            note = note,
        )

    private fun horizontal(id: Long, price: Double) =
        DrawGuideLine(id = id, kind = ChartLineKind.HORIZONTAL, price = price)

    /** ① 无预览：清单原样返回（引用相等即可，不复制）。 */
    @Test
    fun noPreviewReturnsSameList() {
        val lines = listOf(trend(1L, a1, a2), horizontal(2L, 82000.0))
        assertEquals(lines, mergeTrendPreview(lines, null))
        assertTrue(mergeTrendPreview(lines, null) === lines)
    }

    /** ② 预览顶替同 id 直线：原来那根不再出现，预览的锚点生效。 */
    @Test
    fun previewReplacesSameIdTrend() {
        val lines = listOf(trend(1L, a1, a2))
        val merged = mergeTrendPreview(lines, TrendDragPreview(1L, movedA1, a2))
        assertEquals(1, merged.size)
        val preview = merged.single()
        assertEquals(1L, preview.id)
        assertEquals(movedA1, preview.anchor1)
        assertEquals(a2, preview.anchor2)
        assertTrue(preview.dragging)
    }

    /** ③ 原线的用户属性原样保留：备注 / 虚线不因拖动被重置成缺省。 */
    @Test
    fun previewKeepsOriginalAttributes() {
        val solid = trend(1L, a1, a2, dashed = false, note = "关键位")
        val merged = mergeTrendPreview(listOf(solid), TrendDragPreview(1L, movedA1, a2))
        val preview = merged.single()
        assertEquals(false, preview.dashed)
        assertEquals("关键位", preview.note)
        assertTrue(preview.dragging)
    }

    /** ④ 其他线一根不少：水平线、别的直线都不被预览波及。 */
    @Test
    fun otherLinesUntouched() {
        val trend1 = trend(1L, a1, a2)
        val trend2 = trend(3L, a2, a1, note = null)
        val hLine = horizontal(2L, 82000.0)
        val merged = mergeTrendPreview(listOf(trend1, hLine, trend2), TrendDragPreview(1L, movedA1, a2))
        assertEquals(3, merged.size)
        assertEquals(hLine, merged.first { it.id == 2L })
        assertEquals(trend2, merged.first { it.id == 3L })
        assertEquals(movedA1, merged.first { it.id == 1L }.anchor1)
    }

    /** ⑤ 新建草稿（id=0）成交瞬间：原线不在清单里，以缺省属性起底、锚点生效。 */
    @Test
    fun previewWithoutBaseLineDefaults() {
        val lines = listOf(horizontal(2L, 82000.0))
        val merged = mergeTrendPreview(lines, TrendDragPreview(0L, a1, a2))
        assertEquals(2, merged.size)
        val preview = merged.last()
        assertEquals(0L, preview.id)
        assertEquals(a1, preview.anchor1)
        assertEquals(a2, preview.anchor2)
        assertTrue(preview.dragging)
        assertNull(preview.note)
        assertTrue(preview.dashed)
    }

    /** ⑥ 清单里根本没有同 id 直线（如它被眼睛藏了）：预览照样以缺省属性出现，水平线保留。 */
    @Test
    fun previewWhenBaseMissingKeepsOthers() {
        val lines = listOf(horizontal(2L, 82000.0))
        val merged = mergeTrendPreview(lines, TrendDragPreview(9L, a1, a2))
        assertEquals(2, merged.size)
        assertEquals(horizontal(2L, 82000.0), merged.first())
        assertEquals(9L, merged.last().id)
    }
}
