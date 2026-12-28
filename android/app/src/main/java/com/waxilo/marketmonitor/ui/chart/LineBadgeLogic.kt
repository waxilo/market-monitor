package com.waxilo.marketmonitor.ui.chart

/**
 * 右轴价位牌显隐判据（2026-12-28）：
 * 平时尊重每条线的 `showBadge`（默认不挂常驻价签），但**拖动中或选中中**必须亮牌 ——
 * 按住拖动水平线 / 告警线时看不到价位等于盲拖。松手且取消选中后回落到 `showBadge`。
 *
 * 纯函数、零 Compose 依赖，供 JVM 单测直测。
 */
fun lineBadgeShouldShow(showBadge: Boolean, highlighted: Boolean): Boolean = showBadge || highlighted
