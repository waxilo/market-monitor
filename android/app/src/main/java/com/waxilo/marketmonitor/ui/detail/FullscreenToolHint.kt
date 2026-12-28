package com.waxilo.marketmonitor.ui.detail

import com.waxilo.marketmonitor.ui.chart.DrawTool

/**
 * 全屏划线提示文案（2026-12-28 起挪到「指标」行右端内联展示，不再浮在图上压蜡烛）。
 *
 * 文案口径与原底部浮层完全一致，只是把判断从 Composable 里抽成纯函数便于单测。
 * 返回 `null` = 此刻不显示提示（锁定态，或没选工具且图上既没线也没选中）。
 */
internal fun fullscreenToolHint(
    linesLocked: Boolean,
    drawTool: DrawTool,
    hasSelectedLine: Boolean,
    hasAnyLine: Boolean,
): String? = when {
    linesLocked -> null
    drawTool == DrawTool.NONE -> when {
        hasSelectedLine -> "右侧可以给这条线写备注或删掉它 · 点空白退出"
        !hasAnyLine -> null
        else -> "点线选中再按住拖动 · 点空白取消 · 选中后右侧可备注/删除"
    }
    drawTool == DrawTool.ALERT -> "上下拖动放告警线 · 涨跌都提醒 · 落一根即收起"
    drawTool == DrawTool.HORIZONTAL -> "拖动放水平线 · 落一根即自动收起"
    else -> "拖动准星调整位置，点一下定第一点 · 再拖到终点点一下连成线（太近=撤销）"
}
