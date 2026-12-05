package com.waxilo.marketmonitor.ui.chart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 视窗的边界判据（PRD FR-2.2「拖到最左端加载更早的历史」）。
 *
 * 这里只钉一件事，但它是翻页能不能触发的前提：**「窗口贴到最老一根」这件事
 * 必须由一个浮点容差友好的判据回答**。
 *
 * 背景：触发点原先写的是 `startIndex(barCount) == 0`。而 `startIndex` 是
 * `floor(barCount + rightOffset - visibleBars)` —— 三个浮点量相减再取 floor。
 * `clamp()` 把 `rightOffset` 夹到最小值的那个瞬间，理论上该等于 0，但
 * `visibleBars` 一旦是**非整数值**（双指缩放后必然是小数），中间的浮点舍入
 * 会让结果落在 0 的左侧一丁点，`floor` 于是给出 **-1**，
 * `== 0` 永远不成立 ⇒ 往更早方向翻页**整段失效**。
 *
 * 所以判据必须是 `<= 0`（[ChartViewport.atOldestEdge]），而不是 `== 0`。
 * 本测试用「缩放过的整数序列 + 拖到最左」这组输入把 -1 这一格钉住：
 * 它是这件事的证据，不是边角料。
 */
class ChartViewportTest {

    /** 与详情页首屏同量级：一页 500 根基础周期蜡烛。 */
    private val bars = 500

    @Test
    fun `双指缩放后贴到最左端时 startIndex 是 -57，写 startIndex == 0 会永远触发不了翻页`() {
        // 57.37f 是「捏合过一次」的典型可见根数：只要不是整数，下面的减法就会留残差
        val zoomed = ChartViewport(visibleBars = 57.37f, rightOffset = 0f)
        // 一路往右拖（看更早），越界的意图由 clamp 夹到下限 -(barCount-1)
        // （2026-12-05 起唯一硬约束是「至少露一根」，数据可整体滑出一屏）
        val atLeftEdge = zoomed.pan(deltaBars = 10_000f, barCount = bars)

        // 值本身必须钉住：这就是 `== 0` 失效的那一格（500 - 499 - 57.37 = -56.37 → floor = -57）
        assertEquals(-57, atLeftEdge.startIndex(bars))
        assertFalse("这正是不该再用的判据", atLeftEdge.startIndex(bars) == 0)
        assertTrue("贴到最左端必须被判成「可以往更早翻」", atLeftEdge.atOldestEdge(bars))
    }

    @Test
    fun `可见根数是整数时算式在浮点里精确——旧判据只是「碰巧」能用`() {
        val plain = ChartViewport(visibleBars = 60f, rightOffset = 0f)
        val atLeftEdge = plain.pan(deltaBars = 10_000f, barCount = bars)

        // 整条算式在浮点里精确：500 - 499 - 60 = -59，floor 不留残差 ——
        // 旧写法 `== 0` 在任何可见根数下都断，非整数只是让失效更隐蔽
        assertEquals(-59, atLeftEdge.startIndex(bars))
        assertTrue(atLeftEdge.atOldestEdge(bars))
    }

    @Test
    fun `没拖到最左端时不算贴边`() {
        val mid = ChartViewport(visibleBars = 60f, rightOffset = -100f)
        assertTrue("窗口左端还在第 340 根，不该判贴边", mid.startIndex(bars) > 0)
        assertFalse(mid.atOldestEdge(bars))
    }

    @Test
    fun `序列比窗口还窄时左端落在序列外，也必须算贴边`() {
        // 短序列（如 1M 周期只有 13 根）配 60 根宽的窗口：clamp 的最小偏移是 0，
        // 左端于是停在负数（plotRange 故意不夹）。写 == 0 的话这类图永远翻不动。
        val short = ChartViewport(visibleBars = 60f, rightOffset = 0f)
        assertEquals(-47, short.startIndex(13))
        assertTrue(short.atOldestEdge(13))
    }

    @Test
    fun `空序列不算贴边——没有序列可翻`() {
        val any = ChartViewport(visibleBars = 60f, rightOffset = 0f)
        assertFalse(any.atOldestEdge(0))
    }

    /* ── needsOlder：翻页判据与「有没有在拖动」解耦 ─────────────────────── */

    @Test
    fun `一直缩小把窗口撑得比数据还宽时必须判「要补页」`() {
        // 这才是用户报的场景：手指只捏合、没拖动。初始 60 根，一次放大因子拉到 600 根。
        // 焦点贴右端（anchorRatio = 1f，与捏合默认一致）：锚点在最新一根附近，
        // 左端一路越过序列起点 —— 旧写法只在 onPan 里判，这里没人问。
        // （锚点在窗口中部时左端不会越过起点：锚点优先，补页等往左拖再触发。）
        val start = ChartViewport(visibleBars = 60f, rightOffset = 3f)
        val zoomed = start.zoom(barFactor = 10f, anchorRatio = 1f, barCount = bars)

        assertEquals(600f, zoomed.visibleBars)
        assertTrue("左端已经越过序列起点", zoomed.startIndex(bars) <= 0)
        assertTrue("缩小时必须判「要补页」", zoomed.needsOlder(bars))
    }

    @Test
    fun `数据撑满窗口且贴着最新一根时不补页`() {
        val v = ChartViewport(visibleBars = 60f, rightOffset = 3f)
        assertEquals(443f, v.plotStart(bars))
        assertFalse("视窗左侧还有 443 根余量", v.needsOlder(bars))
    }

    @Test
    fun `左端进入提前量就算要补页——不必等到贴上最老一根`() {
        // 提前量 = 一屏（可见 60 根）。左端剩 50 根时就该提前去要，
        // 此时 startIndex 还是 50，atOldestEdge 仍是 false —— 两个判据在这里必须分得开。
        val near = ChartViewport(visibleBars = 60f, rightOffset = -390f)
        assertEquals(50f, near.plotStart(bars))
        assertFalse("还没贴到最老一根", near.atOldestEdge(bars))
        assertTrue("但已经在提前量里", near.needsOlder(bars))
    }

    @Test
    fun `提前量夹在上下限之间——很窄的窗口也有 24 根、很宽的窗口不超过 120 根`() {
        // 可见 15 根：余量 24 根时就该要，而不是 15 根
        val narrow = ChartViewport(visibleBars = 15f, rightOffset = -(bars - 15 - 20).toFloat())
        assertEquals(20f, narrow.plotStart(bars))
        assertTrue(narrow.needsOlder(bars))
        // 可见 600 根：余量 120 根就够，不必等到剩 600 根
        val wide = ChartViewport(visibleBars = 600f, rightOffset = 0f)
        assertEquals(-100f, wide.plotStart(bars))
        assertTrue(wide.needsOlder(bars))
    }

    @Test
    fun `短序列与空序列`() {
        // 13 根的 1M 图：窗口比数据宽，必须一直可补（补不到会由 hasMore 收口）
        assertTrue(ChartViewport(visibleBars = 60f, rightOffset = 0f).needsOlder(13))
        // 空序列没有「更早」可翻
        assertFalse(ChartViewport(visibleBars = 60f, rightOffset = 0f).needsOlder(0))
    }

    /* ── intentFor：横向平移松手后保住纵向取景，K 线不再跳 ─────────────── */

    @Test
    fun `把冻结量程还原成意图后重放的量程逐值相等——松手不跳`() {
        // 新窗口的自动量程（base）与手势期间冻结的量程（frozen）不同：
        // 旧行为松手即切回 base，K 线整块上下跳，正是用户报的现象
        val base = ValueRange(80_000.0, 82_000.0)
        val frozen = ValueRange(79_000.0, 83_000.0)

        val intent = base.intentFor(frozen)
        assertTrue("跨度合法时必须还原成功", intent != null)
        val replay = base
            .scaled(intent!!.zoom, base)
            .panned(intent.pan, base)

        assertEquals(frozen.low, replay.low, 1e-6)
        assertEquals(frozen.high, replay.high, 1e-6)
    }

    @Test
    fun `冻结量程就是自动量程时还原出的意图仍是默认值——不会平白标成「已缩放」`() {
        // 没捏合、没竖拖过的图：松手前后量程本来就一样，意图必须留在自动量程上
        val base = ValueRange(80_000.0, 82_000.0)
        val intent = base.intentFor(base)!!

        assertEquals(1f, intent.zoom, 1e-6f)
        assertEquals(0f, intent.pan, 1e-6f)
    }

    @Test
    fun `量程退化或非有限时还原失败——调用方保持原意图`() {
        val base = ValueRange(80_000.0, 82_000.0)
        assertEquals(null, base.intentFor(ValueRange(81_000.0, 81_000.0)))
        assertEquals(null, ValueRange(1.0, 1.0).intentFor(base))
        assertEquals(null, base.intentFor(ValueRange(Double.NaN, 82_000.0)))
    }

    @Test
    fun `重叠比例决定还要不要把取景钉住`() {
        val shown = ValueRange(80_000.0, 82_000.0)
        // 数据完整落在冻结量程里：重叠 100%
        assertEquals(1f, ValueRange(80_500.0, 81_500.0).overlapShare(shown), 1e-6f)
        // 只剩一半：重叠 50%
        assertEquals(0.5f, ValueRange(81_000.0, 83_000.0).overlapShare(shown), 1e-6f)
        // 完全错开：重叠 0 —— 这时硬钉就是一张空图，调用方会退回自动适配
        assertEquals(0f, ValueRange(83_000.0, 85_000.0).overlapShare(shown), 1e-6f)
        // 本身退化：无从判断，按「看得见」处理，不打断
        assertEquals(1f, ValueRange(81_000.0, 81_000.0).overlapShare(shown), 1e-6f)
    }

    @Test
    fun `isInitial 只认默认宽度 + 默认留白（复位小标的横向判据）`() {
        assertTrue(ChartViewport.initial().isInitial())
        // 浮点缩放回不到精确整数：容差内仍算默认
        assertTrue(ChartViewport(60.0004f, 3f).isInitial())
        // 缩放过宽度
        assertFalse(ChartViewport(80f, ChartViewport.DEFAULT_RIGHT_BLANK).isInitial())
        // 往前拖看历史
        assertFalse(ChartViewport(ChartViewport.DEFAULT_VISIBLE, -24f).isInitial())
        // 重开详情的取景：宽度保留、右端回默认 ⇒ 缩放过就仍亮复位
        assertFalse(ChartViewport(80f, -24f).copy(rightOffset = ChartViewport.DEFAULT_RIGHT_BLANK).isInitial())
    }

    // ── 蜡烛实体宽度（candleBodyWidth）：缩放变密时必须留缝 ────────────────────
    //
    // 2026-11-21 用户报「缩放时 K 线贴在一起」。旧公式 `max(1f, slot * 0.66f)` 在
    // 槽宽 3~7px 时实体占去大半，相邻两根只剩零点几像素 ⇒ 整排糊成一条色带。
    // 判据一律是「缝」而不是「宽度」：宽度可以随槽宽变，缝不能没有。

    @Test
    fun `密档 槽宽 3_4px 时实体只有 1px 缝剩 2px 以上`() {
        val slot = 3.4f
        val body = candleBodyWidth(slot)
        assertEquals(1f, body, 0.001f)
        assertTrue("缝必须 >= 2px", slot - body >= 2f)
    }

    @Test
    fun `中密档 槽宽 7px 时实体 4px 缝 3px`() {
        val slot = 7f
        val body = candleBodyWidth(slot)
        // 0.58 × 7 = 4.06（不做像素取整，Compose 是浮点绘制）
        assertEquals(4.06f, body, 0.001f)
        assertTrue("缝必须 >= 2px", slot - body >= 2f)
    }

    @Test
    fun `常规档 槽宽 24px 时实体随占比走 缝仍然充足`() {
        val slot = 24f
        val body = candleBodyWidth(slot)
        // 0.58 × 24 = 13.92，不受上限约束（cap = 22）
        assertEquals(13.92f, body, 0.001f)
        assertTrue("缝必须 >= 2px", slot - body >= 2f)
    }

    @Test
    fun `极限档 槽宽不足 3px 时退成 1px 也不越界`() {
        listOf(0.8f, 1.2f, 1.6f, 2f, 2.4f).forEach { slot ->
            val body = candleBodyWidth(slot)
            assertEquals("slot=$slot 只画 1px", 1f, body, 0.001f)
            // 槽宽 < 1px 时 1px 是物理下限，允许超出（否则等于不画）
            assertTrue("slot=$slot 不许超出槽宽", body <= maxOf(1f, slot))
        }
    }

    @Test
    fun `任何槽宽下缝都不会消失（2px 以上）`() {
        // 3px 是能同时放下「1px 实体 + 2px 缝」的最小槽宽
        var slot = 3f
        while (slot <= 200f) {
            val body = candleBodyWidth(slot)
            assertTrue("slot=$slot body=$body 缝不足", slot - body >= 2f)
            slot += 0.37f
        }
    }

    // ── 十字光标的未来槽（2026-12-02）──────────────────────────────

    /**
     * [ChartViewport.barAt] 必须是绘制端 `xOf(i) = (i - start + 0.5) * slot` 的严格反式，
     * 且**不夹回序列末根** —— 右侧留白就是未来的槽，夹回去用户就只能读已走完的行情。
     */
    @Test
    fun `barAt 与 xOf 互逆，且越出末根时不夹取`() {
        val n = 100
        val vp = ChartViewport(visibleBars = 60f, rightOffset = 3f) // start = 100 + 3 - 60 = 43
        assertEquals(102.5f, vp.barAt(1f, n), 1e-4f)
        assertEquals(42.5f, vp.barAt(0f, n), 1e-4f)

        val plotW = 1000f
        val slot = plotW / vp.visibleBars
        val x50 = (50f - vp.plotStart(n) + 0.5f) * slot
        assertEquals(50f, vp.barAt(x50 / plotW, n), 1e-3f)
    }

    /** 旧的取整口径不能跟着改：读数与命中仍以真实 K 线为准。 */
    @Test
    fun `indexAt 仍夹回末根`() {
        val n = 100
        val vp = ChartViewport(visibleBars = 60f, rightOffset = 3f)
        assertEquals(n - 1, vp.indexAt(1f, n))
    }

    // ── 缩放锚点：普通缩放必须以手势焦点为不动点（2026-12-05，桌面 chartMath 同口径）──
    //
    // 用户报障：周线缩到最小（整段一屏放下）后「只能在中间缩放」——旧钳制把
    // rightOffset 钉死在 [0, visible-barCount]（短序列）/ start ≥ 0（长序列），
    // 锚点落点全被顶回。新口径唯一硬约束 = 「视窗与数据仍有交集（至少露一根）」。

    /** 绘制端 xOf 的严格反式：i = plotStart + r·visibleBars - 0.5。 */
    private fun idxAt(vp: ChartViewport, r: Float, n: Int): Float =
        vp.plotStart(n) + r * vp.clamp(n).visibleBars - 0.5f

    /** 连捏模拟：返回焦点下数据下标相对起点的最大漂移（根）；过程断言「至少露一根」。 */
    private fun zoomDrift(n: Int, r: Float, factor: Float, steps: Int, init: ChartViewport): Float {
        var vp = init
        val a0 = idxAt(vp, r, n)
        var maxD = 0f
        repeat(steps) {
            vp = vp.zoom(factor, r, n)
            val start = vp.plotStart(n)
            val overlap = minOf(start + vp.clamp(n).visibleBars, n.toFloat()) - maxOf(start, 0f)
            assertTrue("视窗与数据失去交集: $vp", overlap >= 0.5f)
            maxD = maxOf(maxD, abs(idxAt(vp, r, n) - a0))
        }
        return maxD
    }

    @Test
    fun `周线缩到最小后捏合_锚点不漂移_400根`() {
        listOf(0.2f, 0.5f, 0.8f).forEach { r ->
            val d = zoomDrift(400, r, 0.85f, 12, ChartViewport(600f, 100f))
            assertTrue("r=$r 漂移 $d 根", d < 1e-3f)
        }
    }

    @Test
    fun `周线缩到最小后张开_锚点不漂移_400根`() {
        listOf(0.2f, 0.5f, 0.8f).forEach { r ->
            val d = zoomDrift(400, r, 1.18f, 8, ChartViewport(600f, 100f))
            assertTrue("r=$r 漂移 $d 根", d < 1e-3f)
        }
    }

    @Test
    fun `短序列13根_焦点落在K线上_锚点不漂移`() {
        listOf(0.8f, 0.95f).forEach { r ->
            val d = zoomDrift(13, r, 0.85f, 12, ChartViewport(60f, 3f))
            assertTrue("r=$r 漂移 $d 根", d < 1e-3f)
        }
    }

    @Test
    fun `短序列13根_焦点落在左侧空白_深度捏合仍至少露一根`() {
        // 锚点在数据之外：锚点优先，数据滑向右缘直至保险丝（至少露一根）兜底
        listOf(0.05f, 0.3f).forEach { r ->
            zoomDrift(13, r, 0.85f, 12, ChartViewport(60f, 3f))
        }
    }

    @Test
    fun `长序列缩放锚点回归_500根`() {
        listOf(0.05f, 0.3f, 0.5f, 0.8f, 0.95f).forEach { r ->
            val zin = zoomDrift(500, r, 0.85f, 8, ChartViewport(60f, 3f))
            val zout = zoomDrift(500, r, 1.18f, 8, ChartViewport(60f, 3f))
            assertTrue("放大 r=$r 漂移 $zin", zin < 1e-3f)
            assertTrue("缩小 r=$r 漂移 $zout", zout < 1e-3f)
        }
    }

    @Test
    fun `钳制边界_短序列允许右溢_保险丝至少露一根`() {
        assertEquals(-5f, ChartViewport(60f, -5f).clamp(13).rightOffset, 1e-4f)
        assertEquals(-12f, ChartViewport(60f, -13f).clamp(13).rightOffset, 1e-4f)
        assertEquals(45f, ChartViewport(60f, 46f).clamp(13).rightOffset, 1e-4f)
        assertEquals(-441f, ChartViewport(60f, -441f).clamp(500).rightOffset, 1e-4f)
        assertEquals(-499f, ChartViewport(60f, -500f).clamp(500).rightOffset, 1e-4f)
    }

    @Test
    fun `平移可越过右缘_最少露一根_左拖口径不变`() {
        assertEquals(-12f, ChartViewport(60f, 3f).pan(100f, 13).rightOffset, 1e-4f)
        assertEquals(45f, ChartViewport(60f, 3f).pan(-100f, 13).rightOffset, 1e-4f)
        assertEquals(-97f, ChartViewport(60f, 3f).pan(100f, 500).rightOffset, 1e-4f)
    }
}
