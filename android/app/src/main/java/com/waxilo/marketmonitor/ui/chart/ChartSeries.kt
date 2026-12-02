package com.waxilo.marketmonitor.ui.chart

import com.waxilo.marketmonitor.domain.format.PriceFormatter
import com.waxilo.marketmonitor.domain.indicator.Indicators
import com.waxilo.marketmonitor.domain.indicator.MaFamily
import com.waxilo.marketmonitor.domain.kline.CandleInterval
import com.waxilo.marketmonitor.domain.model.Kline
import com.waxilo.marketmonitor.domain.model.OpenInterestPoint
import com.waxilo.marketmonitor.domain.model.OpenInterestSeries
import com.waxilo.marketmonitor.domain.model.closeDouble
import com.waxilo.marketmonitor.domain.model.highDouble
import com.waxilo.marketmonitor.domain.model.lowDouble
import com.waxilo.marketmonitor.domain.model.volumeDouble
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * 线条配色只给语义角色，具体颜色由主题在绘制层解析，避免图表模型绑死配色。
 * PRIMARY~UNDENARY 是十一个老色位：BOLL 三条统一用 OCTONARY（7，中性冷灰），
 * MA 用其余八位；`EMA1~EMA8` 是 EMA 一族自己的八位（11~18，见 [EMA_LINE_ROLES]）——
 * 两族各八条、各占各的色位，同时画满也不撞色。
 * [LABEL] 不是一条线，只给读数行里那些中性文字（指标名、参数）用。
 *
 * ⚠️ 枚举 ordinal 必须与 [com.waxilo.marketmonitor.ui.theme.ChartLineColors] 的下标一一对应，
 * 新增色位时**两者一起往后加**（UP / DOWN / LABEL 排在最后，不占调色板）。
 */
enum class LineRole {
    PRIMARY, SECONDARY, TERTIARY, ACCENT, QUATERNARY, QUINARY, SENARY, OCTONARY,
    NONARY, DENARY, UNDENARY,
    EMA1, EMA2, EMA3, EMA4, EMA5, EMA6, EMA7, EMA8,
    UP, DOWN, LABEL,
}

/**
 * MA 可用的八个色位（与桌面端 `chartSeries.MA_ROLES` 同序）。
 * 用户偏好里存的是「期数 → 槽位 0~7」，换色/增删都不会让别的均线跟着变。
 */
val MA_LINE_ROLES: List<LineRole> = listOf(
    LineRole.PRIMARY,
    LineRole.SECONDARY,
    LineRole.TERTIARY,
    LineRole.ACCENT,
    LineRole.QUATERNARY,
    LineRole.NONARY,
    LineRole.DENARY,
    LineRole.UNDENARY,
)

/** EMA 一族的八个色位（`ChartLineColors` 的 11~18），与 MA / BOLL 都不撞色。 */
val EMA_LINE_ROLES: List<LineRole> = listOf(
    LineRole.EMA1,
    LineRole.EMA2,
    LineRole.EMA3,
    LineRole.EMA4,
    LineRole.EMA5,
    LineRole.EMA6,
    LineRole.EMA7,
    LineRole.EMA8,
)

/** 每族的色槽数量（= 色板可用位数 = 该族条数上限）。 */
const val MA_COLOR_SLOT_COUNT = 8

/** 族 → 该族的色位表（槽位号就是下标）。 */
private fun rolesOf(family: MaFamily): List<LineRole> = when (family) {
    MaFamily.MA -> MA_LINE_ROLES
    MaFamily.EMA -> EMA_LINE_ROLES
}

/** 某族的色槽 → 线条角色；越界钳进 `0..7`（正常值已由 ViewModel 归一化校验）。 */
fun maRoleForSlot(family: MaFamily, slot: Int): LineRole {
    val roles = rolesOf(family)
    return roles[slot.coerceIn(0, roles.lastIndex)]
}

/** 图上的一条折线（均线族、BOLL 上下轨、MACD 的 DIF/DEA…）。 */
data class ChartLine(
    val label: String,
    val role: LineRole,
    val values: DoubleArray,
)

/**
 * 读数行里的一个片段：文字 + 配色角色。
 * 与折线共用 [LineRole]，于是「这个数字属于哪条线」由颜色直接说清，
 * 不必再为每条线单独钉一行图例（那正是旧版左上角那一大块 OHLC 的来历）。
 */
data class ReadoutSegment(val text: String, val role: LineRole)

/** 主图叠加：收盘价衍生出的均线与布林带（不填充带内区域，三条轨就是整个通道）。 */
data class OverlayData(
    val lines: List<ChartLine>,
)

/** 一个副图窗格。[bars] 非空时按柱状绘制（VOL、MACD 柱），否则画折线。 */
data class SubPaneData(
    val title: String,
    val lines: List<ChartLine>,
    val bars: DoubleArray? = null,
    /** 柱状指标（VOL）从 0 起画，否则每根柱子的底边会跟着窗口最小值跳动。 */
    val fromZero: Boolean = false,
    val fixedRange: ValueRange? = null,
    val decimals: Int = PriceFormatter.DEFAULT_DECIMALS,
    /** 纵轴刻度用 K/M/B 缩写（持仓量这种上亿的量级，58dp 的轴宽放不下原数）。 */
    val compactAxis: Boolean = false,
    /**
     * 这块副图自己的读数行（币安式：参数名 + 各线数值，各自配色）。
     * 入参是「蜡烛下标」与「价格小数位」：MACD 与价格同量级所以跟着价格走，
     * RSI / KDJ 有界在 0~100，固定两位更稳。
     */
    val readoutAt: (Int, Int) -> List<ReadoutSegment> = { _, _ -> emptyList() },
)

/**
 * 可选副图。**不含「不显示」**——空集本身就是「不显示」，
 * 用枚举值表达「无」会和「支持多选」互相打架（多选时空集才是唯一的"无"）。
 */
enum class SubPaneKind(val label: String) {
    VOLUME("VOL"),
    MACD("MACD"),
    RSI("RSI"),
    KDJ("KDJ"),
    /** 持仓量：永续专属，且只有部分合约源提供历史（见 FuturesDialectAdapter.openInterest）。 */
    OI("OI"),
    ;
}

/**
 * 图表序列（PRD FR-2.2：指标一律由本地按原始蜡烛计算）。
 * 构建一次可能涉及上千次浮点运算，因此只在「数据或参数变化」时重建，
 * 缩放与平移不触发重算——那只是换 [ChartViewport.window] 的取数区间。
 */
data class ChartSeries(
    val candles: List<Kline>,
    val closes: DoubleArray,
    val overlay: OverlayData,
    /** 副图列表：空列表表示不显示副图，多元素表示多副图纵向堆叠。 */
    val subPanes: List<SubPaneData>,
) {
    val size: Int get() = candles.size

    /** 主图纵向范围：影线 + 可见的叠加线，否则均线会顶穿画布。 */
    fun mainRange(start: Int, end: Int): ValueRange {
        val lows = DoubleArray(size) { candles[it].lowDouble() }
        val highs = DoubleArray(size) { candles[it].highDouble() }
        val base = listOfNotNull(
            ValueRange.of(lows, start, end),
            ValueRange.of(highs, start, end),
        ).let { ranges ->
            if (ranges.isEmpty()) null else ValueRange(
                ranges.minOf { it.low },
                ranges.maxOf { it.high },
            )
        } ?: return ValueRange(0.0, 1.0)
        val withOverlays = overlay.lines.mapNotNull { ValueRange.of(it.values, start, end) }
        val all = listOf(base) + withOverlays
        return ValueRange(all.minOf { it.low }, all.maxOf { it.high }).padded()
    }

    /**
     * 单块副图的纵向范围：固定刻度（RSI / KDJ）优先，其余按可见窗口取值。
     * 每块副图各算各的，互不影响——多选时 MACD 与 VOL 的量级差好几个数量级。
     */
    fun subRange(pane: SubPaneData, start: Int, end: Int): ValueRange {
        pane.fixedRange?.let { return it }
        val fromBars = pane.bars?.let { ValueRange.of(it, start, end) }
        val fromLines = pane.lines.mapNotNull { ValueRange.of(it.values, start, end) }
        val all = listOfNotNull(fromBars) + fromLines
        if (all.isEmpty()) return ValueRange(0.0, 1.0)
        val low = if (pane.fromZero) 0.0 else all.minOf { it.low }
        val high = all.maxOf { it.high }
        if (low >= high) return ValueRange(low, high + 1.0)
        return ValueRange(low, high).padded(if (pane.fromZero) 0.0 else 0.08)
    }

    /**
     * 主图指标读数（币安式那一行彩色参数）。[index] 取十字光标所在根；
     * 没有长按时调用方传末根，于是这行平时读的就是最新一根的数值。
     */
    fun mainReadoutAt(index: Int, priceDecimals: Int): List<ReadoutSegment> =
        overlay.lines.map { line ->
            ReadoutSegment(
                "${line.label}: ${readoutNumber(line.values.getOrNull(index), priceDecimals)}",
                line.role,
            )
        }

    /**
     * 单块副图的读数行。[index] 由调用方保证落在序列内（十字光标的下标已由视窗夹好）。
     */
    fun subReadoutAt(pane: SubPaneData, index: Int, priceDecimals: Int): List<ReadoutSegment> =
        pane.readoutAt(index, priceDecimals)
}

/**
 * 主图读数带的行数（MA 一族一行、EMA 一族一行、BOLL 一族一行）。
 *
 * 这个数决定顶部读数带占多高（见 `KlineChart` 的 `readoutBandHeight`），
 * 而**加载中的骨架图也要算它** —— 那时还没有序列，只能按「开了哪些指标」数。
 * 两个取法必须等价，否则读数带差一行，数据到位的瞬间整张图往下跳一格
 * （等价性有单测锁，见 ChartModelTest）。
 */
fun ChartSeries.mainReadoutLineCount(): Int =
    overlay.lines.map { readoutFamilyOf(it.role) }.distinct().size

/** 同一件事的「配置口径」：与 [mainReadoutLineCount] 等价，供还没有序列的骨架图用。 */
fun mainReadoutLineCount(
    maPeriods: List<Int>,
    emaPeriods: List<Int>,
    showBoll: Boolean,
): Int =
    // 只认正周期：与 [Indicators.movingAverages] 的过滤一致，否则负周期上两口径会分叉
    (if (maPeriods.any { it > 0 }) 1 else 0) +
        (if (emaPeriods.any { it > 0 }) 1 else 0) +
        (if (showBoll) 1 else 0)

/** 读数带里的「族」：一族一行，顺序固定 MA → EMA → BOLL。 */
private enum class ReadoutFamily { MA, EMA, BOLL }

private fun readoutFamilyOf(role: LineRole): ReadoutFamily = when (role) {
    in EMA_LINE_ROLES -> ReadoutFamily.EMA
    LineRole.OCTONARY -> ReadoutFamily.BOLL
    else -> ReadoutFamily.MA
}

/**
 * 主图读数带的分行（[index] 处的各线数值）：一族一行，空族不出行。
 *
 * 分组看**角色**而不是名字前缀：`EMA12` 的名字以 E 开头、`MA12` 以 M 开头，
 * 按前缀判也不会错，但角色是「这条线属于哪一族」的唯一定义处（见 [readoutFamilyOf]），
 * 名字只是它的显示形式 —— 判据挂在定义上，改名时才不会悄悄分错行。
 */
fun ChartSeries.mainReadoutGroups(index: Int, priceDecimals: Int): List<List<ReadoutSegment>> {
    val byFamily = mainReadoutAt(index, priceDecimals).groupBy { readoutFamilyOf(it.role) }
    return ReadoutFamily.entries.mapNotNull { family ->
        byFamily[family]?.takeIf { it.isNotEmpty() }
    }
}

/** 读数用的数字：千分位分组，缺值与 NaN 走统一占位而不是 0。 */
private fun readoutNumber(value: Double?, decimals: Int): String =
    if (value == null || value.isNaN()) PriceFormatter.NO_DATA
    else String.format(Locale.US, "%,.${decimals}f", value)

/**
 * 把持仓量采样对齐到蜡烛时间轴：每根蜡烛取「时间不晚于其开盘时间」的最近一个采样
 * （阶梯保持，采样之间不插值）。序列开始前的根为 NaN——不足则缺，不拿未来的数据回填。
 * [baseCoin] 为 true（Bybit）时采样是基础币数量，乘该根收盘价折美元，与其余三家同口径。
 * [points] 必须已按时间升序（各解析器保证了这一点）。
 */
fun alignOpenInterest(
    candles: List<Kline>,
    points: List<OpenInterestPoint>,
    baseCoin: Boolean = false,
): DoubleArray {
    val out = DoubleArray(candles.size) { Double.NaN }
    if (points.isEmpty()) return out
    var cursor = 0
    var last = Double.NaN
    for (i in candles.indices) {
        val time = candles[i].openTime
        while (cursor < points.size && points[cursor].time <= time) {
            last = points[cursor].value
            cursor++
        }
        if (last.isNaN()) continue
        out[i] = if (baseCoin) last * candles[i].closeDouble() else last
    }
    return out
}

/**
 * 十字光标 tooltip（PRD FR-2.1：OHLC + 时间 + 涨幅）。
 * 涨幅按「与上一根收盘比」计算，这是行业惯例，也是 24h 涨幅之外的第二套口径，
 * 因此文案里显式写「较上根」。
 */
data class CandleTooltip(
    val time: String,
    val open: String,
    val high: String,
    val low: String,
    val close: String,
    val changeText: String,
    val volume: String,
    val up: Boolean,
)

object ChartModel {

    /**
     * 一族的均线：期数升序、颜色跟期数走（拖动/增删别的均线不会改已有线的颜色）。
     *
     * 放在族这一层，是为了让 MA 与 EMA **走同一条代码路径** —— 两族唯一的差别是
     * 用哪个算法（SMA / EMA）与哪套色位，排序、标签、兜底色这些规则完全一致。
     */
    private fun maLines(
        closes: DoubleArray,
        family: MaFamily,
        periods: List<Int>,
        colors: Map<Int, Int>,
    ): List<ChartLine> =
        Indicators.movingAverages(closes, periods.sorted(), family).entries.sortedBy { it.key }
            .mapIndexed { index, (period, values) ->
                ChartLine(
                    label = family.lineLabel(period),
                    role = maRoleForSlot(family, colors[period] ?: index),
                    values = values,
                )
            }

    fun build(
        candles: List<Kline>,
        maPeriods: List<Int>,
        showBoll: Boolean,
        subPanes: List<SubPaneKind>,
        bollPeriod: Int = 20,
        macdParams: Triple<Int, Int, Int> = Triple(12, 26, 9),
        rsiPeriod: Int = 14,
        /** 持仓量序列（副图 OI 用）。null / 空序列时该块整块不出现，不画空板。 */
        openInterest: OpenInterestSeries? = null,
        /** MA 一族的期数 → 颜色槽位（见 [MA_LINE_ROLES]）；缺映射时按升序序号兜底。 */
        maColors: Map<Int, Int> = emptyMap(),
        /** EMA 一族画哪几档；空 = 不画 EMA（整族藏起来时调用方就传空）。 */
        emaPeriods: List<Int> = emptyList(),
        /** EMA 一族的期数 → 颜色槽位（见 [EMA_LINE_ROLES]）。 */
        emaColors: Map<Int, Int> = emptyMap(),
    ): ChartSeries {
        val closes = DoubleArray(candles.size) { candles[it].closeDouble() }
        // 族的顺序固定 MA → EMA：与指标条上两枚 chip、读数带的分行次序一一对应，
        // 因此「先点哪一枚」不会改变线上下的叠放与读数的先后。
        val lines = maLines(closes, MaFamily.MA, maPeriods, maColors) +
            maLines(closes, MaFamily.EMA, emaPeriods, emaColors)
        val boll = if (showBoll) Indicators.boll(closes, bollPeriod) else null
        val overlayLines = if (boll == null) {
            lines
        } else {
            // 三条都要加：只加上下轨的话中轨（SMA）画不出来；
            // 三线同色：BOLL 读作「一条通道」，不像 MA 那样按线分色（与桌面端同口径）
            lines + listOf(
                ChartLine("BOLL.MB", LineRole.OCTONARY, boll.middle),
                ChartLine("BOLL.UP", LineRole.OCTONARY, boll.upper),
                ChartLine("BOLL.DN", LineRole.OCTONARY, boll.lower),
            )
        }
        return ChartSeries(
            candles = candles,
            closes = closes,
            overlay = OverlayData(lines = overlayLines),
            // 按枚举声明顺序输出，保证「多选后副图从上到下的次序」稳定，
            // 不随用户点击先后跳来跳去。
            subPanes = SubPaneKind.entries
                .filter { it in subPanes }
                .mapNotNull { buildSubPane(candles, closes, it, macdParams, rsiPeriod, openInterest) },
        )
    }

    fun tooltip(
        candles: List<Kline>,
        index: Int,
        interval: CandleInterval,
        tickSize: BigDecimal?,
    ): CandleTooltip? {
        val candle = candles.getOrNull(index) ?: return null
        val previous = candles.getOrNull(index - 1)
        val change = previous?.let { prev ->
            if (prev.close.signum() == 0) null
            else candle.close.subtract(prev.close)
                .divide(prev.close, java.math.MathContext.DECIMAL128)
                .multiply(BigDecimal.valueOf(100))
                .toDouble()
        }
        return CandleTooltip(
            time = formatTime(candle.openTime, interval.minutes),
            open = PriceFormatter.format(candle.open, tickSize),
            high = PriceFormatter.format(candle.high, tickSize),
            low = PriceFormatter.format(candle.low, tickSize),
            close = PriceFormatter.format(candle.close, tickSize),
            changeText = if (change == null) "较上根 --" else "较上根 ${PriceFormatter.formatChange(change)}",
            volume = PriceFormatter.formatCompact(candle.volume),
            up = change == null || change >= 0,
        )
    }

    private fun buildSubPane(
        candles: List<Kline>,
        closes: DoubleArray,
        kind: SubPaneKind,
        macdParams: Triple<Int, Int, Int>,
        rsiPeriod: Int,
        openInterest: OpenInterestSeries?,
    ): SubPaneData? = when (kind) {
        SubPaneKind.VOLUME -> {
            val volumes = DoubleArray(candles.size) { candles[it].volumeDouble() }
            SubPaneData(
                title = "VOL",
                lines = emptyList(),
                bars = volumes,
                fromZero = true,
                readoutAt = { i, _ ->
                    listOf(
                        ReadoutSegment(
                            "VOL: ${PriceFormatter.formatQuantity(candles.getOrNull(i)?.volume)}",
                            LineRole.LABEL,
                        )
                    )
                },
            )
        }

        SubPaneKind.MACD -> {
            val macd = Indicators.macd(closes, macdParams.first, macdParams.second, macdParams.third)
            SubPaneData(
                title = "MACD(${macdParams.first},${macdParams.second},${macdParams.third})",
                lines = listOf(
                    ChartLine("DIF", LineRole.PRIMARY, macd.dif),
                    ChartLine("DEA", LineRole.SECONDARY, macd.signal),
                ),
                bars = macd.histogram,
                // MACD 与价格同量级，所以小数位跟着价格走；柱值按正负取涨跌色，
                // 与画柱子用的是同一套语言。
                readoutAt = { i, decimals ->
                    val hist = macd.histogram.getOrNull(i)
                    listOf(
                        ReadoutSegment("MACD(${macdParams.first},${macdParams.second},${macdParams.third})", LineRole.LABEL),
                        ReadoutSegment("DIF: ${readoutNumber(macd.dif.getOrNull(i), decimals)}", LineRole.PRIMARY),
                        ReadoutSegment("DEA: ${readoutNumber(macd.signal.getOrNull(i), decimals)}", LineRole.SECONDARY),
                        ReadoutSegment(
                            "MACD: ${readoutNumber(hist, decimals)}",
                            if (hist != null && hist < 0) LineRole.DOWN else LineRole.UP,
                        ),
                    )
                },
            )
        }

        SubPaneKind.RSI -> {
            val rsi = Indicators.rsi(closes, rsiPeriod)
            SubPaneData(
                title = "RSI($rsiPeriod)",
                lines = listOf(ChartLine("RSI", LineRole.PRIMARY, rsi)),
                fixedRange = ValueRange(0.0, 100.0),
                readoutAt = { i, _ ->
                    listOf(
                        ReadoutSegment("RSI($rsiPeriod)", LineRole.LABEL),
                        ReadoutSegment("RSI: ${readoutNumber(rsi.getOrNull(i), 2)}", LineRole.PRIMARY),
                    )
                },
            )
        }

        SubPaneKind.KDJ -> {
            val high = DoubleArray(candles.size) { candles[it].highDouble() }
            val low = DoubleArray(candles.size) { candles[it].lowDouble() }
            val kdj = Indicators.kdj(high, low, closes)
            SubPaneData(
                title = "KDJ(9,3,3)",
                lines = listOf(
                    ChartLine("K", LineRole.PRIMARY, kdj.k),
                    ChartLine("D", LineRole.SECONDARY, kdj.d),
                    ChartLine("J", LineRole.TERTIARY, kdj.j),
                ),
                readoutAt = { i, _ ->
                    listOf(
                        ReadoutSegment("KDJ(9,3,3)", LineRole.LABEL),
                        ReadoutSegment("K: ${readoutNumber(kdj.k.getOrNull(i), 2)}", LineRole.PRIMARY),
                        ReadoutSegment("D: ${readoutNumber(kdj.d.getOrNull(i), 2)}", LineRole.SECONDARY),
                        ReadoutSegment("J: ${readoutNumber(kdj.j.getOrNull(i), 2)}", LineRole.TERTIARY),
                    )
                },
            )
        }

        SubPaneKind.OI -> {
            if (openInterest == null || openInterest.points.isEmpty()) {
                null
            } else {
                val values = alignOpenInterest(candles, openInterest.points, openInterest.baseCoin)
                SubPaneData(
                    title = "OI",
                    lines = listOf(ChartLine("OI", LineRole.PRIMARY, values)),
                    // 上亿的量级：纵轴用 K/M/B 缩写，原数（58dp 轴宽）放不下
                    compactAxis = true,
                    readoutAt = { i, _ ->
                        listOf(
                            ReadoutSegment("OI: ${PriceFormatter.formatCompact(values.getOrNull(i))}", LineRole.PRIMARY)
                        )
                    },
                )
            }
        }
    }

    /**
     * 时间戳 → **浮点槽位下标**（两点直线的锚点用）。与 [timeAtIndex] 严格互逆。
     *
     * 数据内按**相邻两根的真实开盘时间**插值，不用 `(t - first) / stepMs` 均分：
     * 序列并不严格等距 —— 月线相邻间隔是 28~31 天而不是 30 天，交易所停摆 / 冷门标的
     * 缺根、翻页拼接的空档，都会让后面的每一根比「理论下标」少一格。均分口径下这个
     * 误差会沿序列累加，**小周期画的线一切到大周期就整体偏移**（2026-12-02 用户报障），
     * 因为绘制是按真实槽位走的（`xOf(i)`），两端必须用同一套下标。
     *
     * 首尾之外按 [stepMs] 外推：线画到未来或更早的空白处都是合法的，那里没有真实蜡烛可查。
     * 序列为空 / 周期非正 / 时间戳非有限返回 null（调用方跳过这一条，宁可不画）。
     */
    fun indexOfTime(candles: List<Kline>, t: Long, stepMs: Long): Double? {
        val n = candles.size
        if (n == 0 || stepMs <= 0L) return null
        val first = candles[0].openTime
        // 先转 Double 再相减：极端时间戳下 Long 相减会溢出
        val offset = t.toDouble() - first.toDouble()
        if (n == 1) return offset / stepMs
        val last = candles[n - 1].openTime
        if (t <= first) return offset / stepMs
        if (t >= last) return (n - 1) + (t.toDouble() - last.toDouble()) / stepMs
        // 二分：找最后一根 openTime <= t 的蜡烛（lo 与 hi 必然相邻）
        var lo = 0
        var hi = n - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (candles[mid].openTime <= t) lo = mid else hi = mid
        }
        val span = candles[hi].openTime - candles[lo].openTime
        return if (span > 0L) {
            lo + (t.toDouble() - candles[lo].openTime.toDouble()) / span
        } else {
            // 两根同一开盘时间（脏数据）：退化成该槽，不做除零
            lo.toDouble()
        }
    }

    /**
     * 浮点槽位下标 → 时间戳（[indexOfTime] 的反函数；数据窗口外同样按 [stepMs] 外推）。
     *
     * 落库只存时间戳，所以每次拖动都要把草稿下标折回时间 —— 必须与 [indexOfTime]
     * 严格互逆，否则「拖一下松手」就会让线自己挪一点，反复几次累计漂移。
     */
    fun timeAtIndex(candles: List<Kline>, index: Double, stepMs: Long): Long? {
        val n = candles.size
        if (n == 0 || stepMs <= 0L || !index.isFinite()) return null
        val first = candles[0].openTime
        if (n == 1) return first + (index * stepMs).roundToLong()
        val last = candles[n - 1].openTime
        if (index <= 0.0) return first + (index * stepMs).roundToLong()
        if (index >= n - 1) return last + ((index - (n - 1)) * stepMs).roundToLong()
        val i = floor(index).toInt().coerceIn(0, n - 2)
        val frac = index - i
        val span = candles[i + 1].openTime - candles[i].openTime
        return candles[i].openTime + (frac * span).roundToLong()
    }

    /**
     * 槽位下标 → 该槽的**开盘时间**（越出序列末根时按周期外推，未来槽用）。
     *
     * 真实下标直接取那根蜡烛的开盘时间；未来下标按「末根开盘 + 相差格数 × 周期」推。
     * 与桌面 `chartMath.timeAtIndex` 同口径（那边还负责数据内插值与左侧外推，这里只服务
     * 十字光标的未来区 —— 左侧空白是「更早但没加载」，不属于预测）。
     *
     * 序列为空或周期非正返回 null：没有基准就推不出时间，宁可让调用方不画标。
     */
    fun slotOpenTime(candles: List<Kline>, index: Int, interval: CandleInterval): Long? {
        val last = candles.lastOrNull() ?: return null
        if (index <= candles.lastIndex) return candles.getOrNull(index)?.openTime
        val step = interval.durationMs
        if (step <= 0L) return null
        return last.openTime + (index - candles.lastIndex) * step
    }

    /** 日内周期显示到时分，日线及以上显示日期，避免十字光标读出无关字段。 */
    fun formatTime(epochMs: Long, intervalMinutes: Long): String {
        val pattern = if (intervalMinutes >= 1_440) "yyyy-MM-dd" else "MM-dd HH:mm"
        return SimpleDateFormat(pattern, Locale.US).format(Date(epochMs))
    }

    /**
     * 时间轴标签的像素落点。
     *
     * 单独抽出来是因为这段纯数学必须能跑单测——放进 Composable 里就依赖
     * [androidx.compose.ui.text.TextMeasurer]，只能靠截图肉眼看，回归了也不知道。
     *
     * 规则（三条缺一不可）：
     * 1. 以蜡烛中心为锚点、按标签宽度折半得到左边缘；
     * 2. 左边缘**夹进** `[0, plotWidth - labelWidth]`，避免首尾被切掉半个字；
     * 3. 夹完之后仍要与**上一条已画标签**保持 `minGap`：
     *    间距不够就整条丢掉。少了第 3 条，被夹回来的首条标签就会和第二条糊在一起
     *    （真实踩过：`17:18` 与 `17:23` 贴成 `17:1817:23`）。
     *
     * @param centersPx 候选位置的横向中心，按 [step] 从窗口起点起逐根取
     * @param step 每画一条前进几根蜡烛；至少 1
     * @return 每个元素是一条标签的左边缘（dp 无关，纯像素），已按绘制顺序排列，
     *         同时给出它对应的候选下标，便于调用方取时间文案
     */
    fun timeLabelPlacements(
        centersPx: List<Float>,
        labelWidthPx: Float,
        plotWidthPx: Float,
        minGapPx: Float,
        step: Int,
    ): List<TimeLabelPlacement> {
        if (centersPx.isEmpty() || plotWidthPx <= 0f) return emptyList()
        val stride = maxOf(1, step)
        val rightLimit = maxOf(0f, plotWidthPx - labelWidthPx)
        val placed = ArrayList<TimeLabelPlacement>(centersPx.size / stride + 1)
        var lastLeft = Float.NEGATIVE_INFINITY
        var index = 0
        while (index < centersPx.size) {
            val left = (centersPx[index] - labelWidthPx / 2f).coerceIn(0f, rightLimit)
            if (left - lastLeft >= minGapPx) {
                lastLeft = left
                placed += TimeLabelPlacement(index = index, leftPx = left)
            }
            index += stride
        }
        return placed
    }
}

/**
 * 一条要画的时间轴标签：对应第 [index] 根候选蜡烛，左边缘落在 [leftPx]。
 */
data class TimeLabelPlacement(val index: Int, val leftPx: Float)
