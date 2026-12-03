package com.waxilo.marketmonitor.domain.alert

import com.waxilo.marketmonitor.domain.model.MarketType
import java.math.BigDecimal

/** 触发条件。key 为持久化与 Webhook 报文使用的稳定标识。 */
enum class AlertCondition(val key: String, val label: String) {
    /** 达到目标价即触发：涨到或跌到都算，方向在触发时按实际穿越自动判定。 */
    REACH("reach", "达到"),

    /**
     * 上破/下破：编辑器不提供（用户只选「达到」，方向在触发时按实际穿越判定），
     * 保留是因为历史数据里存过这两个 key 的规则仍要能正常求值与展示。
     */
    ABOVE("above", "上破"),
    BELOW("below", "下破"),
    OUT_OF_RANGE("out_of_range", "区间外"),
    RISE_BY("rise_by", "涨幅达到"),
    FALL_BY("fall_by", "跌幅达到"),
    ;

    companion object {
        fun fromKey(key: String): AlertCondition? = entries.firstOrNull { it.key == key }

        /** 编辑器对外提供的条件选项：用户不选方向，「达到」自动判定。 */
        val EDITOR_CHOICES: List<AlertCondition> = listOf(REACH, OUT_OF_RANGE, RISE_BY, FALL_BY)
    }
}

enum class AlertRepeatMode(val key: String, val label: String) {
    /** 命中一次后不再提醒：触发即从列表退场。留给「只想响一次」的场景，不是默认。 */
    ONCE("once", "单次"),

    /**
     * 每次穿越都提醒：只在「不满足 → 满足」的边沿触发，翻到另一侧再翻回来就再报一次。
     * 没有冷却压制 —— 每次穿越都推送（同侧连续不重复报）。**默认值**。
     */
    EVERY_CROSS("every_cross", "每次穿越"),
    ;

    companion object {
        /** 未知 key 一律回落「每次穿越」：历史值 repeat 已下线，其语义本就是反复提醒。 */
        fun fromKey(key: String): AlertRepeatMode = entries.firstOrNull { it.key == key } ?: EVERY_CROSS
    }
}

enum class AlertDirection(val key: String) {
    ABOVE("above"),
    BELOW("below"),
    UP("up"),
    DOWN("down"),
    ;

    companion object {
        fun fromKey(key: String): AlertDirection? = entries.firstOrNull { it.key == key }
    }
}

/** 价格预警规则（PRD FR-3.1）。金额一律 BigDecimal，序列化为字符串。 */
data class AlertRule(
    val id: Long = 0L,
    val market: MarketType,
    val symbol: String,
    val name: String,
    val condition: AlertCondition,
    /** ABOVE / BELOW 的目标价。 */
    val threshold: BigDecimal? = null,
    /** OUT_OF_RANGE 的下界。 */
    val rangeLower: BigDecimal? = null,
    /** OUT_OF_RANGE 的上界。 */
    val rangeUpper: BigDecimal? = null,
    /** RISE_BY / FALL_BY 的百分数阈值，按 24h 开盘基准，正数填写。 */
    val changePercent: BigDecimal? = null,
    /** 默认「每次穿越」：每次穿越都推送；需要只响一次才显式选 [AlertRepeatMode.ONCE]。 */
    val repeatMode: AlertRepeatMode = AlertRepeatMode.EVERY_CROSS,
    val enabled: Boolean = true,
    val playSound: Boolean = true,
    val vibrate: Boolean = true,
    /** 关联的 Webhook 端点 id；为空表示不推送外部。 */
    val webhookIds: List<Long> = emptyList(),
    /**
     * 图上这条线自己的备注（全屏选中后在竖栏里加），null = 没备注。
     *
     * **与 [name] 分家**：name 是「这条线是谁画的」（自动线 `8时EMA50` 还是 EMA 面板的
     * 认领键），note 是用户随手写的一句话。让备注去改 name 会把面板的回显弄丢。
     */
    val note: String? = null,
    /**
     * 图上这条线画成虚线。纯样式开关（**默认 true = 虚线**，2026-12-03 用户：划线一律虚线），
     * 不影响判定、推送或重复模式。
     *
     * 与 `ChartLine.dashed` 同一口径 —— 两条存储路径（预警线走本规则、画线走 `chart_line`）
     * 都得有这个字段，否则竖栏里同一枚「线型」按钮在两类线上会表现不一致。
     */
    val dashed: Boolean = true,
    /**
     * 图上这条线右轴的价位牌显不显示。**默认 false**（与 `ChartLine.showBadge` 同口径：
     * 划线一律不挂价签，需要时在竖栏里逐条打开）。
     */
    val showBadge: Boolean = false,
    val createdAt: Long = 0L,
) {
    val symbolKey: String get() = "${market.key}:$symbol"
}

/** 规则的运行时状态，与规则本体分开持久化。 */
data class AlertState(
    val lastPrice: BigDecimal? = null,
    val lastTriggeredAt: Long? = null,
    /** 条件在上一轮观测中是否已满足，用于「穿越」边沿判定。 */
    val wasSatisfied: Boolean = false,
    /** ONCE 模式的一次性闸门。 */
    val fired: Boolean = false,
)

sealed interface AlertDecision {
    data object Silent : AlertDecision

    data class Triggered(
        val rule: AlertRule,
        val direction: AlertDirection,
        val price: BigDecimal,
        val changePercent: Double?,
        val atMs: Long,
    ) : AlertDecision
}
