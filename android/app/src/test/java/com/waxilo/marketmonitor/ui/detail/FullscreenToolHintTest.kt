package com.waxilo.marketmonitor.ui.detail

import com.waxilo.marketmonitor.ui.chart.DrawTool
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 全屏提示文案挪到指标行右端内联展示后，各分支口径与原浮层完全一致。 */
class FullscreenToolHintTest {
    @Test
    fun `锁定态不出提示`() {
        assertNull(fullscreenToolHint(true, DrawTool.NONE, hasSelectedLine = false, hasAnyLine = true))
        assertNull(fullscreenToolHint(true, DrawTool.HORIZONTAL, hasSelectedLine = false, hasAnyLine = true))
    }

    @Test
    fun `未选工具时按选中和图上是否有线分档`() {
        assertNull(fullscreenToolHint(false, DrawTool.NONE, hasSelectedLine = false, hasAnyLine = false))
        assertEquals(
            "点线选中再按住拖动 · 点空白取消 · 选中后右侧可备注/删除",
            fullscreenToolHint(false, DrawTool.NONE, hasSelectedLine = false, hasAnyLine = true),
        )
        assertEquals(
            "右侧可以给这条线写备注或删掉它 · 点空白退出",
            fullscreenToolHint(false, DrawTool.NONE, hasSelectedLine = true, hasAnyLine = true),
        )
    }

    @Test
    fun `各划线工具给对应操作提示`() {
        assertEquals(
            "上下拖动放告警线 · 涨跌都提醒 · 落一根即收起",
            fullscreenToolHint(false, DrawTool.ALERT, hasSelectedLine = false, hasAnyLine = false),
        )
        assertEquals(
            "拖动放水平线 · 落一根即自动收起",
            fullscreenToolHint(false, DrawTool.HORIZONTAL, hasSelectedLine = false, hasAnyLine = false),
        )
        assertEquals(
            "拖动准星调整位置，点一下定第一点 · 再拖到终点点一下连成线（太近=撤销）",
            fullscreenToolHint(false, DrawTool.TREND, hasSelectedLine = false, hasAnyLine = false),
        )
    }
}
