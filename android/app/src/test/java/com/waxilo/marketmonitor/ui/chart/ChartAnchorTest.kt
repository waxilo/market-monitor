package com.waxilo.marketmonitor.ui.chart

import com.waxilo.marketmonitor.domain.kline.CandleInterval
import com.waxilo.marketmonitor.domain.kline.OfficialInterval
import com.waxilo.marketmonitor.domain.model.Kline
import com.waxilo.marketmonitor.domain.model.MarketType
import com.waxilo.marketmonitor.domain.repository.ChartLine
import com.waxilo.marketmonitor.domain.repository.ChartLineKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/**
 * 两点直线的「时间戳 ⇄ 浮点下标」折算。
 *
 * 这一组守的是**不等距序列**：真实 K 线并不按周期严格等分 —— 月线相邻是 28~31 天、
 * 交易所停摆与冷门标的会缺根、翻页拼接留空档。旧口径 `(t - first) / stepMs` 假设等距，
 * 误差会沿序列累加，表现为「小周期画的线一切到大周期就整体偏移」（2026-12-02 用户报障）。
 *
 * 所以断言的重点不是「算得出一个数」，而是**这个数等于那根蜡烛在序列里的真实位置**。
 */
class ChartAnchorTest {

    private val hour = 60 * 60_000L
    private val day = 86_400_000L

    /** 时间戳落在 2023-11-14 前后的整点，避免负数与溢出干扰 */
    private val base = 1_700_000_000_000L / hour * hour

    private fun candle(openTime: Long): Kline = Kline(
        openTime = openTime,
        closeTime = openTime + hour,
        open = BigDecimal.ONE,
        high = BigDecimal("2"),
        low = BigDecimal.ONE,
        close = BigDecimal.ONE,
        volume = BigDecimal.ONE,
        quoteVolume = BigDecimal.ONE,
    )

    /** 严格每 [hour] 一根 */
    private fun even(count: Int, start: Long = base): List<Kline> =
        (0 until count).map { candle(start + it * hour) }

    /**
     * 第 [gapAfter] 根之后缺 [missing] 根：后段仍按真实 1 小时递增，于是「理论下标」
     * （均分口径）比真实下标大 [missing] —— 这正是偏移的来源。
     */
    private fun withGap(count: Int, gapAfter: Int, missing: Int): List<Kline> =
        (0 until count).map { i ->
            val offset = if (i <= gapAfter) i else i + missing
            candle(base + offset * hour)
        }

    // ── 等距序列：老行为不能退化 ──────────────────────────────

    @Test
    fun `等距序列上 与均分口径逐点一致`() {
        val list = even(50)
        for (i in list.indices) {
            assertEquals(
                "第 $i 根",
                i.toDouble(),
                ChartModel.indexOfTime(list, list[i].openTime, hour)!!,
                1e-9,
            )
        }
    }

    @Test
    fun `等距序列上 任意浮点下标往返恒等`() {
        val list = even(50)
        for (k in listOf(0.0, 3.0, 7.5, 23.25, 49.0)) {
            val t = ChartModel.timeAtIndex(list, k, hour)!!
            assertEquals("index=$k", k, ChartModel.indexOfTime(list, t, hour)!!, 1e-9)
        }
    }

    // ── 不等距序列：本轮修的就是这里 ──────────────────────────

    @Test
    fun `缺口序列 折出的是真实下标 不是理论下标`() {
        // 第 10 根之后缺 3 根：序列第 20 根的真实开盘时间是 base + 23h
        val list = withGap(count = 30, gapAfter = 10, missing = 3)
        assertEquals(base + 23 * hour, list[20].openTime)

        val index = ChartModel.indexOfTime(list, list[20].openTime, hour)!!
        assertEquals("必须落在序列第 20 根", 20.0, index, 1e-9)
        // 旧均分口径会给出 23 —— 线就右偏了 3 格
        assertNotEquals("不能是均分口径的 23", 23.0, index, 1e-6)
    }

    @Test
    fun `段内插值 按相邻两根的真实间距分摊`() {
        // 第 10~11 根之间因缺口拉开成 4 小时
        val list = withGap(count = 30, gapAfter = 10, missing = 3)
        assertEquals(4 * hour, list[11].openTime - list[10].openTime)

        // 落在第 11 根前 1 小时 = 跨度的 3/4 ⇒ 下标 10.75
        val t = list[10].openTime + 3 * hour
        assertEquals(10.75, ChartModel.indexOfTime(list, t, hour)!!, 1e-9)
    }

    @Test
    fun `缺口序列上 往返仍然恒等 不漂移`() {
        val list = withGap(count = 40, gapAfter = 6, missing = 2)
        for (k in listOf(0.0, 4.5, 6.0, 7.25, 17.5, 39.0)) {
            val t = ChartModel.timeAtIndex(list, k, hour)!!
            assertEquals("index=$k", k, ChartModel.indexOfTime(list, t, hour)!!, 1e-6)
        }
    }

    @Test
    fun `月线 28与31天 端点仍落在正确那一根`() {
        val month = CandleInterval.of(OfficialInterval.MONTH_1M)
        // 1/31 + 2/28 + 3/31 天的真实月份开盘（月长不是固定 30 天）
        val opens = listOf(0L, 31L, 59L, 90L, 120L, 151L).map { base + it * day }
        val list = opens.map(::candle)

        // 第 3 根（3/1，base+59 天）：均分口径会算成 59/30 = 1.967，肉眼就是「偏了小半格」
        assertEquals(2.0, ChartModel.indexOfTime(list, list[2].openTime, month.durationMs)!!, 1e-9)
        assertEquals(4.0, ChartModel.indexOfTime(list, list[4].openTime, month.durationMs)!!, 1e-9)
    }

    // ── 边界 ──────────────────────────────────────────────

    @Test
    fun `首尾之外 按周期外推`() {
        val list = even(10)
        // 未来：末根之后 3 格
        assertEquals(
            12.0,
            ChartModel.indexOfTime(list, list.last().openTime + 3 * hour, hour)!!,
            1e-9,
        )
        // 更早：首根之前 2 格（左侧空白是「没加载」，不是预测，但仍要能落点）
        assertEquals(-2.0, ChartModel.indexOfTime(list, base - 2 * hour, hour)!!, 1e-9)
        // 反向外推
        assertEquals(base - 2 * hour, ChartModel.timeAtIndex(list, -2.0, hour)!!)
        assertEquals(list.last().openTime + 3 * hour, ChartModel.timeAtIndex(list, 12.0, hour)!!)
    }

    @Test
    fun `空序列与非法周期 返回 null 而不是瞎算`() {
        assertNull(ChartModel.indexOfTime(emptyList(), base, hour))
        assertNull(ChartModel.timeAtIndex(emptyList(), 0.0, hour))
        assertNull(ChartModel.indexOfTime(even(5), base, 0L))
        assertNull(ChartModel.timeAtIndex(even(5), Double.NaN, hour))
    }

    @Test
    fun `单根序列 也能折 只是没有相邻可插值`() {
        val one = even(1)
        assertEquals(2.5, ChartModel.indexOfTime(one, base + 9_000_000L, hour)!!, 1e-9)
        assertEquals(base + 9_000_000L, ChartModel.timeAtIndex(one, 2.5, hour)!!)
    }

    // ── 集成：用户报的那一幕（小周期画、切大周期） ──────────────

    @Test
    fun `小周期画的线 切到大周期仍落在同一根蜡烛上`() {
        // 日线序列：第 10、11 天缺根（真实数据常见）
        val dayOpens = (0 until 60).filter { it != 10 && it != 11 }.map { base + it * day }
        val days = dayOpens.map(::candle)

        // 线是在小周期上画的，落库只存绝对时间：第 14 天与第 20 天开盘
        val saved = ChartLine(
            id = 1L,
            market = MarketType.FUTURES,
            symbol = "BTCUSDT",
            kind = ChartLineKind.TREND,
            t1 = base + 14 * day,
            p1 = BigDecimal("100"),
            t2 = base + 20 * day,
            p2 = BigDecimal("200"),
            createdAt = 1L,
        )

        val guide = saved.toGuideLine(days, CandleInterval.of(OfficialInterval.D1))!!
        // 因为缺了 10、11 两天，第 14 天在序列里是第 12 个元素；第 20 天是第 18 个
        assertEquals("左端", 12.0, guide.anchor1!!.index, 1e-9)
        assertEquals("右端", 18.0, guide.anchor2!!.index, 1e-9)

        // 再折回时间，必须一字不差（反复拖动/切周期不会累积漂移）
        val back = guide.toChartLine(MarketType.FUTURES, "BTCUSDT", days, CandleInterval.of(OfficialInterval.D1), 1L)!!
        assertEquals(saved.t1, back.t1)
        assertEquals(saved.t2, back.t2)
    }
}
