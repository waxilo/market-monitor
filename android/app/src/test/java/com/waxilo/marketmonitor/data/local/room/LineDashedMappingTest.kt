package com.waxilo.marketmonitor.data.local.room

import com.waxilo.marketmonitor.domain.alert.AlertCondition
import com.waxilo.marketmonitor.domain.alert.AlertRule
import com.waxilo.marketmonitor.domain.model.MarketType
import com.waxilo.marketmonitor.domain.repository.ChartLine
import com.waxilo.marketmonitor.domain.repository.ChartLineKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * 线型（实线 / 虚线）与价签（挂 / 不挂）在**存档 ↔ 领域对象**之间不掉链子。
 *
 * 为什么要单测这条：`dashed` / `showBadge` 都是后加的列，两条存储路径各走各的映射
 * （`chart_line` 走 [ChartLineEntity]，`alert_rule` 走 [AlertRuleEntity]）。
 * 漏一处的结果是「切了实线、重启又变回虚线」，而这在界面上完全看不出来 ——
 * 用户只会觉得「这个开关时灵时不灵」。
 *
 * 2026-12-03 起两者的缺省都翻过来了：**出生即虚线 + 不挂价签**（手画 / 系统 / 预警线同口径）。
 *
 * 断言一律落在**值**上：实体里是 0/1，领域对象里是 Boolean，两边都要对得上。
 */
class LineDashedMappingTest {

    private fun line(dashed: Boolean) = ChartLine(
        market = MarketType.SPOT,
        symbol = "BTCUSDT",
        kind = ChartLineKind.HORIZONTAL,
        price = BigDecimal("61000"),
        dashed = dashed,
        createdAt = 1_700_000_000_000,
    )

    @Test
    fun `画线默认是虚线、不挂价签`() {
        // 默认值必须与桌面端 `PriceLine.dashed` / `lineBadgeVisible` 同口径：
        // 什么都不传 = 虚线 + 不挂价签（2026-12-03 用户）
        val fresh = ChartLine(
            market = MarketType.SPOT,
            symbol = "BTCUSDT",
            kind = ChartLineKind.HORIZONTAL,
            price = BigDecimal("61000"),
            createdAt = 0,
        )
        assertTrue(fresh.dashed)
        assertFalse(fresh.showBadge)
        val entity = fresh.toEntity()
        assertEquals(1, entity.dashed)
        assertEquals(0, entity.showBadge)
    }

    @Test
    fun `画线的实线落到实体是 0、读回来仍是实线`() {
        val entity = line(dashed = false).toEntity()
        assertEquals(0, entity.dashed)
        assertFalse(entity.toDomain()!!.dashed)
    }

    @Test
    fun `画线的价签开关落到实体再读回来`() {
        val on = line(dashed = true).copy(showBadge = true).toEntity()
        assertEquals(1, on.showBadge)
        assertTrue(on.toDomain()!!.showBadge)
        val off = line(dashed = true).toEntity()
        assertEquals(0, off.showBadge)
        assertFalse(off.toDomain()!!.showBadge)
    }

    @Test
    fun `v14 迁移后的老行读成虚线 + 不挂价签`() {
        // 迁移写的是 `UPDATE chart_line SET dashed = 1, showBadge = 0`，等价于这一行；
        // 实体缺省值也已翻面，两者必须一致（否则新建的行与迁移出来的行长得不一样）
        val old = ChartLineEntity(
            id = 1,
            market = MarketType.SPOT.key,
            symbol = "BTCUSDT",
            kind = ChartLineKind.HORIZONTAL.key,
            price = "61000",
            t1 = null,
            p1 = null,
            t2 = null,
            p2 = null,
            createdAt = 0,
        )
        assertEquals(1, old.dashed)
        assertEquals(0, old.showBadge)
        val back = old.toDomain()!!
        assertTrue(back.dashed)
        assertFalse(back.showBadge)
    }

    private fun rule(dashed: Boolean) = AlertRule(
        market = MarketType.SPOT,
        symbol = "BTCUSDT",
        name = "61000",
        condition = AlertCondition.REACH,
        threshold = BigDecimal("61000"),
        dashed = dashed,
        createdAt = 1_700_000_000_000,
    )

    @Test
    fun `预警线的虚线落到实体再读回来还是虚线`() {
        val entity = rule(dashed = true).toEntity()
        assertEquals(1, entity.dashed)
        assertTrue(entity.toDomain().dashed)
    }

    @Test
    fun `预警线的实线落到实体是 0`() {
        val entity = rule(dashed = false).toEntity()
        assertEquals(0, entity.dashed)
        assertFalse(entity.toDomain().dashed)
    }

    @Test
    fun `预警线默认也是虚线、不挂价签`() {
        // 预警线走 alert_rule 这张表，默认值必须与 chart_line 同一口径：
        // 否则「同样是线，手画的虚着、预警的实着」
        val fresh = AlertRule(
            market = MarketType.SPOT,
            symbol = "BTCUSDT",
            name = "61000",
            condition = AlertCondition.REACH,
            threshold = BigDecimal("61000"),
            createdAt = 0,
        )
        assertTrue(fresh.dashed)
        assertFalse(fresh.showBadge)
        val entity = fresh.toEntity()
        assertEquals(1, entity.dashed)
        assertEquals(0, entity.showBadge)
        assertTrue(entity.toDomain().dashed)
        assertFalse(entity.toDomain().showBadge)
    }

    @Test
    fun `预警线的价签开关落到实体再读回来`() {
        val on = rule(dashed = true).copy(showBadge = true).toEntity()
        assertEquals(1, on.showBadge)
        assertTrue(on.toDomain().showBadge)
    }
}
