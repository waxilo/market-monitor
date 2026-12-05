package com.waxilo.marketmonitor.ui.chart

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 图表可视窗口（PRD FR-2.1 的缩放与平移）。
 *
 * **这里只存「用户意图」两个量**：[visibleBars]（看多宽）与 [rightOffset]（右端停在哪儿）。
 * 序列长度 `barCount` **不是视窗的状态，而是每次查询时的入参** —— 它是数据层的投影，
 * 存进来就必须和 `series.size` 保持同步，而「保持同步」正是历史上出问题的地方：
 *
 * > 旧版把 `barCount` 存成字段，靠 `LaunchedEffect(series.size)` 事后对齐。
 * > 但 effect 在组合结束后的副作用里才跑，不参与当前帧绘制 —— 首个「数据已到、
 * > 视窗未对齐」的帧里 `barCount` 还是 0（初始值），`window()`/`clamp()` 全按 0 算，
 * > 量程与窗口一起错位，表现为「首次进入 K 线图挤在一角，切一下周期才恢复」。
 *
 * 改成入参之后，`barCount` 与 `series.size` 在**同一个表达式里**取值，
 * 结构上不可能再脱钩，那几条对齐用的 `LaunchedEffect` 也随之删掉。
 *
 * 因为不碰像素与 Compose 类型，本类在 JVM 单测里可穷举。
 */
data class ChartViewport(
    /**
     * 可见根数（**浮点**）。
     *
     * 为什么不是 `Int`：双指缩放时手指是连续移动的，单帧折算出的根数变化远不到一根
     * （可见 60 根时缓慢捏合一帧只有零点几根）。若把它取整，量化误差会让整张图
     * 「几帧不动、突然跳一根」—— 一根 15px，跳一根就是肉眼可见的横向抖动；
     * 快速捏合时又会被限成每帧一根，画面严重滞后于手指。改成浮点后
     * [zoom] 不再取整，缩放是连续的。
     *
     * 取数据的下标仍必须是整数，所以 [window]/[plotRange] 内部才取整；
     * 像素定位走 [plotStart] 这个浮点左端。
     */
    val visibleBars: Float = DEFAULT_VISIBLE,
    /**
     * 右端**越过最新一根**空出的根数（浮点，理由同 [visibleBars]）。
     *
     * - `0` = 窗口右端正好贴着最新价（默认）；
     * - `> 0` = 最右边是一个窗口左移的效果，最新一根被推到屏幕内偏左，
     *   右侧露出 [rightOffset] 根空白 —— 真实交易软件里都允许这样看形态；
     * - `< 0` = 窗口整体移向更早的数据（`|rightOffset|` 根历史数据被移出右边界之外）。
     *
     * 也就是说：**向右拖（看更早）→ 负数；向左拖（留白看最新形态）→ 正数**。
     * 历史上这里只允许 `>= 0`（把"看更早"当成"留白"），
     * 于是最新一根永远只能顶在最右边，往左拖不动。
     */
    val rightOffset: Float = 0f,
) {

    /** 单屏最少 15 根（再多影线就糊成一条线）；序列本身比它短时以序列为准。 */
    private fun minVisible(barCount: Int): Float = min(MIN_BARS, max(1, barCount)).toFloat()

    /**
     * 窗口宽度上限 [MAX_BARS]，**与序列长短无关**：窗口允许比数据宽，多出来的部分
     * 落在左侧 —— 序列保持原宽停在右端、左端留空（对齐 TradingView/币安，
     * 2026-10-03 用户拍板）。
     *
     * 旧行为写作 `min(barCount, MAX_BARS)`：短序列（如 6 月周期只有 13 根）窗口被
     * 收窄成「整段撑满一屏」，槽宽 = 绘图区宽 / 根数，而实体宽另有固定上限 ⇒
     * 看起来是一张「实体窄、间距巨大」的散图，且 min=max 连缩放都锁死了。
     */
    private fun maxVisible(): Float = MAX_BARS.toFloat()

    private fun effectiveVisible(barCount: Int): Float =
        visibleBars.coerceIn(minVisible(barCount), maxVisible())

    /**
     * 右侧最多能留出多少根空白（让最新一根可以被推到屏幕中间偏左）。
     *
     * 取可见根数的 `(1 - MIN_VISIBLE_SHARE)`：保证数据区至少占满可视区的
     * [MIN_VISIBLE_SHARE] —— 与纵向平移的 `panLimit` 是同一套「不许拖成空屏」原则。
     * 不留这个上限的话，用户可以一路往左拖到只剩一片空白。
     */
    private fun maxRightBlank(visible: Float): Float =
        max(0f, visible * (1f - MIN_VISIBLE_SHARE))

    /**
     * 把意图夹到 [barCount] 允许的范围内。每次查询前都会调用，
     * 因此字段里允许短暂存在越界值（比如刚缩放完还没换过序列）。
     */
    fun clamp(barCount: Int): ChartViewport {
        val visible = effectiveVisible(barCount)
        // 下限 = 「视窗与数据仍有交集」（-(barCount-1)，永远至少露一根 K，不会整屏空白）。
        // 旧口径分两档：长序列钉死 start ≥ 0（左端不许出现数据前空白）、短序列钉死
        // rightOffset ≥ 0（数据右贴边）—— 都会把缩放锚点焊死：周线缩到最小
        // （整段一屏放下）后，锚点算出的落点一进钳制就被顶回去，缩放只能围着数据
        // 被钉住的位置转（2026-12-05 用户报，与桌面 chartMath.ts 同口径）。
        // 放宽后锚点优先，数据可以在缩放/平移中滑出一屏；历史起点处的空白由
        // [atOldestEdge]/[needsOlder] 触发补页（无更早数据时留白，与缩小路径同口径）。
        val minOffset = -(barCount - 1).toFloat()
        // 右界：最新一根被推到屏幕内偏左，右侧最多留 maxRightBlank 根空白
        // （数据区至少占 MIN_VISIBLE_SHARE）。旧口径在**序列比窗口窄**时收成
        // (visible - barCount)，本意是缩小取景保持数据贴右，实为同一根焊死锚点的
        // 元凶，已删（默认的 3 根留白在这个上限内，原样保留）。
        val maxOffset = maxRightBlank(visible)
        val offset = rightOffset.coerceIn(minOffset, maxOffset)
        return copy(visibleBars = visible, rightOffset = offset)
    }

    /**
     * 绘图区左端的**浮点**根下标（可为负、可越出序列末尾）。
     *
     * 与 [plotRange] 的分工：[plotRange] 取整、用来**取数据**（下标不能是小数）；
     * 本函数不取整、用来**算像素** —— 可见根数是连续变化的，位置若按整数根算，
     * 每变一根整张图就横向跳一个槽宽，那正是「捏合时抖动」。
     *
     * 窗口右端 = `barCount - 1 + rightOffset`，故左端 = 右端 - visibleBars + 1。
     */
    fun plotStart(barCount: Int): Float {
        if (barCount <= 0) return 0f
        val current = clamp(barCount)
        return barCount + current.rightOffset - current.visibleBars
    }

    /**
     * **真实数据**的可见区间，两端闭合，保证落在 `0..barCount-1` 内。
     *
     * 右侧留白（`rightOffset > 0`）时窗口右端会越出序列末根，
     * 本函数把它夹回末根 —— 所有**按索引取数据**的地方都用它（索引必须安全）。
     * 需要「含空白的完整绘图区」的地方用 [plotRange]。
     *
     * 两端都**向下取整**：左端 `floor` 能把左侧被裁掉一半的那根也纳进来（它确实可见），
     * 右端 `floor` 恰好排除掉完全落在边界外的那根。
     */
    fun window(barCount: Int): IntRange {
        if (barCount <= 0) return 1..0
        val current = clamp(barCount)
        val end = floor(barCount - 1 + current.rightOffset).toInt().coerceIn(0, barCount - 1)
        val start = floor(barCount + current.rightOffset - current.visibleBars).toInt()
            .coerceIn(0, end)
        return start..end
    }

    /**
     * 完整绘图区区间（含右侧留白），可能**越出** `0..barCount-1`。
     *
     * 供绘制层做「横向位置/网格/时间轴刻度」这类**纯几何**计算：
     * 越界的位置由 `xOf` 落到位图外，再由 `clipRect` 裁掉，不需要索引数据。
     */
    fun plotRange(barCount: Int): IntRange {
        if (barCount <= 0) return 1..0
        val current = clamp(barCount)
        val end = floor(barCount - 1 + current.rightOffset).toInt()
        val start = floor(barCount + current.rightOffset - current.visibleBars).toInt()
        return start..end
    }

    fun startIndex(barCount: Int): Int = plotRange(barCount).first
    fun endIndex(barCount: Int): Int = plotRange(barCount).last

    /**
     * 窗口是否已经贴到（或越过）**最老一根** —— 「拖到最左端就该加载更早的历史」的判据。
     *
     * 必须是 `<= 0`，**不能写成 `startIndex(barCount) == 0`**（2026-10-14 修）：
     * ① [startIndex] 是 `floor(barCount + rightOffset - visibleBars)`，三个浮点量相减再取整。
     *    [clamp] 把 `rightOffset` 夹到最小值的那个瞬间本应得到 0，但 `visibleBars` 只要
     *    是**非整数**（双指缩放后必然如此），中间的舍入会让结果落在 0 左侧一丁点，
     *    `floor` 给出 **-1**，`== 0` 于是永远不成立 ⇒ 往更早方向翻页整段失效。
     *    可见根数恰好是整数（默认 60f）时算式精确、恰好命中 0，那只是巧合。
     * ② 序列比窗口还窄时（`barCount <= visibleBars`，如 1M 只有 13 根）最小偏移夹到
     *    -(barCount-1)，左端停在更远的负数（[plotRange] 故意不夹），`== 0` 同样永远不成立。
     *
     * 空序列返回 false：没有序列就没有「更早」可翻。
     */
    fun atOldestEdge(barCount: Int): Boolean = barCount > 0 && startIndex(barCount) <= 0

    /**
     * 「现在该请上层补一页更早的历史了吗」—— 翻页触发的**唯一判据**，与手势方向无关。
     *
     * 为什么不能只看 [atOldestEdge]（窗口贴到最老一根）：**缩放不改变「贴边」这个状态**。
     * 缩小（可见根数变大）时 [clamp] 会把 `rightOffset` 往小处夹，窗口左端一路越过序列
     * 起点 —— 画面上左侧的数据“用完”了、露出空白，而手指既没拖动，[atOldestEdge] 也只在
     * 缩到极限的那一帧才为真。触发点原先只挂在 `onPan` 上，于是「一直捏合缩小」整段不补页
     * （2026-10-24 用户报的正是这个：往前拖会刷新，一直缩小不刷新）。
     *
     * 取**提前量**而不是「贴到 0」：真到 0 才请求，数据回来之前的那几帧左端就是空白，
     * 一屏一屏地“撞墙”。提前量取一屏，夹在 [MIN_OLDER_MARGIN, MAX_OLDER_MARGIN]。
     *
     * 只回答「需不需要」，不做去重：拖动/缩放/数据落地每帧都会问一次，
     * 该不该真发请求由 ViewModel 按（这一段序列 + 已经请过哪一页）收口。
     */
    fun needsOlder(barCount: Int): Boolean {
        if (barCount <= 0) return false
        val margin = clamp(barCount).visibleBars.coerceIn(MIN_OLDER_MARGIN, MAX_OLDER_MARGIN)
        return plotStart(barCount) < margin
    }

    /**
     * 平移：[deltaBars] > 0 表示手指往右移 = 看更早的数据（窗口左移）；
     * 负值表示手指往左移 = 把最新一根往屏幕里推，右侧露出空白。
     *
     * 不做任何取整 —— 单帧位移折算出来通常不足一根，取整会把零头全抹掉，
     * 历史上表现为「横向完全拖不动」。浮点视窗天然没有这个问题。
     */
    fun pan(deltaBars: Float, barCount: Int): ChartViewport =
        copy(rightOffset = rightOffset - deltaBars).clamp(barCount)

    /**
     * 缩放：[barFactor] 为新可见根数 / 旧可见根数（双指张开 <1，捏合 >1）。
     * [anchorRatio] 为手势焦点在窗口内的横向位置（0 左端、1 右端），缩放时该处的蜡烛保持不动。
     *
     * 可见根数**不取整**（见 [visibleBars] 的说明）：取整会让缓慢捏合被量化成
     * 「几帧不动、突然跳一根」。
     */
    fun zoom(barFactor: Float, anchorRatio: Float = 1f, barCount: Int): ChartViewport {
        val current = clamp(barCount)
        if (barCount <= 0 || !barFactor.isFinite() || barFactor <= 0f) return current
        val target = (current.visibleBars * barFactor.coerceIn(0.05f, 20f))
            .coerceIn(minVisible(barCount), maxVisible())
        // 当前绘图区左端 = (barCount - 1 + O) - V + 1 = barCount + O - V
        val start = barCount + current.rightOffset - current.visibleBars
        val ratio = anchorRatio.coerceIn(0f, 1f)
        val anchor = start + current.visibleBars * ratio
        val newStart = anchor - target * ratio
        // 反推 O'：新右端 newStart + target - 1 应等于 barCount - 1 + O'
        //   => O' = newStart + target - barCount
        return ChartViewport(target, newStart + target - barCount).clamp(barCount)
    }

    /**
     * 第 [index] 根在**绘图区**内的归一化横向位置（0..1）；窗口外返回 NaN。
     *
     * 用 [plotRange] 而非 [window]：右侧留白时两者起点/终点都不同，
     * 用 [window] 算会让十字光标的位置整体偏移。
     */
    fun fractionOf(index: Int, barCount: Int): Float {
        val range = plotRange(barCount)
        if (index !in range || range.last == range.first) return Float.NaN
        val span = clamp(barCount).visibleBars - 1f
        if (span <= 0f) return Float.NaN
        return (index - plotStart(barCount)) / span
    }

    /**
     * 归一化横坐标（0..1）→ **浮点槽位下标**，是绘制端 `xOf(i) = (i - start + 0.5) * slot`
     * 的严格反式，**两端都不夹回序列**（可为负、可越出末根）。
     *
     * 与 [indexAt] 的分工：那个取整并夹回 `0..barCount-1`，供读数与命中（必须落在真实
     * K 线上）；本函数给十字光标定位 —— 视窗右侧那段没有蜡烛的留白同样是「未来的槽」，
     * 光标要能停在上面、读外推出来的时间与价位（2026-12-02 用户「看不到预测的日期和点位」）。
     *
     * 空序列返回 NaN：没有序列就没有任何槽位可言。
     */
    fun barAt(fraction: Float, barCount: Int): Float {
        if (barCount <= 0) return Float.NaN
        val current = clamp(barCount)
        return plotStart(barCount) - 0.5f + fraction.coerceIn(0f, 1f) * current.visibleBars
    }

    /**
     * 归一化横坐标反查蜡烛下标，供十字光标取 tooltip。
     *
     * 结果**夹回 `0..barCount-1`**：右侧留白区内按下时几何上落在最后一根之后，
     * 那个位置没有数据，返回末根是最贴近的语义（而不是返回一个会越界的下标）。
     */
    fun indexAt(fraction: Float, barCount: Int): Int {
        val range = plotRange(barCount)
        if (range.first > range.last || barCount <= 0) return -1
        val span = clamp(barCount).visibleBars - 1f
        if (span <= 0f) return range.first.coerceIn(0, barCount - 1)
        val raw = plotStart(barCount) + fraction.coerceIn(0f, 1f) * span
        return raw.roundToInt().coerceIn(0, barCount - 1)
    }

    companion object {
        const val MIN_BARS = 15
        const val MAX_BARS = 600

        /**
         * 翻页提前量的下限/上限（根）。取「一屏」（= [visibleBars]）夹在这两个数之间：
         * 根数少时至少留 24 根余量（一屏 15 根也能提前半屏去要），
         * 根数多时也不必超过 120 —— 再早请求只是把网络提前量拉长，肉眼一样是「撞墙才来」。
         *
         * 与桌面端 `chartMath` 的 `OLDER_MARGIN_MIN/MAX`（24/120）同口径。
         */
        const val MIN_OLDER_MARGIN = 24f
        const val MAX_OLDER_MARGIN = 120f

        /**
         * 默认可见根数。
         *
         * 取 60 而不是更宽：绘图区宽度约 906px（1080 屏减去 58dp 的价格刻度区），
         * 120 根摊下来每根只有 7.5px、蜡烛实体约 5px，一眼看去整张图又密又小。
         * 60 根每根约 15px，实体宽约 10px，形态看得清，一屏也仍够看出趋势。
         */
        const val DEFAULT_VISIBLE = 60f

        /**
         * 平移/缩放后，可视区里至少要留给「真实数据」的比例（两个方向共用）。
         * 横向用它算右侧留白上限，纵向用它算 `ValueRange.panLimit`。
         *
         * 取 0.25：允许把最新一根推到屏幕中间偏左（留出右侧空白看形态），
         * 但永远拖不成一整屏空白。
         */
        const val MIN_VISIBLE_SHARE = 0.25f

        /**
         * 初始视窗在最新一根右侧留出的空白根数。
         *
         * 留 3 根：最新一根贴着右边缘时右边没有任何参照，正在走的那根蜡烛
         * 等于压在边框上，看不到它后续还能往哪走；留一点空白既让最新一根
         * 离开边框，也和真实交易软件的默认观感一致。
         *
         * 这只是**初始值**，用户随时可以左右拖动改掉（贴边就是 0）。
         */
        const val DEFAULT_RIGHT_BLANK = 3f

        /**
         * 初始视窗：最新一根右侧留 [DEFAULT_RIGHT_BLANK] 根空白、默认宽度。
         * **与序列长度无关**：拿到短序列也不会撑满全屏 —— 窗口保持原宽，
         * 序列停在右端、左侧留空（见 [maxVisible]）。
         */
        fun initial(): ChartViewport = ChartViewport(DEFAULT_VISIBLE, DEFAULT_RIGHT_BLANK)

        /** 判「偏离默认取景」的容差（根）：浮点缩放/平移回不到精确整数，差这点肉眼看不出。 */
        private const val INITIAL_EPS = 1e-3f
    }

    /**
     * 是否仍是默认取景（宽度没缩放过、右端停在最新价的默认留白上）。
     * 与纵向的 `priceZoom/pricePan` 合起来决定「复位」小标亮不亮。
     * 与桌面端 `chartMath.viewportAdjusted` 互为取反、同口径。
     */
    fun isInitial(): Boolean =
        abs(visibleBars - DEFAULT_VISIBLE) <= INITIAL_EPS &&
            abs(rightOffset - DEFAULT_RIGHT_BLANK) <= INITIAL_EPS
}

/**
 * 纵向刻度的「用户意图」：相对某个基准量程的缩放倍数与平移比例，
 * 语义与 [ValueRange.scaled] / [ValueRange.panned] 完全一致（`zoom = 1, pan = 0` = 自动量程）。
 */
data class PriceIntent(val zoom: Float, val pan: Float)

/** 一段数值的最小/最大值，图表纵轴与副图窗格共用。 */
data class ValueRange(val low: Double, val high: Double) {

    /** 上下各留 [ratio] 的余量，否则最长影线会贴着边框。 */
    fun padded(ratio: Double = DEFAULT_PADDING): ValueRange {
        if (low.isNaN() || high.isNaN()) return ValueRange(0.0, 1.0)
        if (low == high) {
            val pad = max(kotlin.math.abs(low) * ratio, EPSILON)
            return ValueRange(low - pad, high + pad)
        }
        val span = high - low
        return ValueRange(low - span * ratio, high + span * ratio)
    }

    /** 中位值，纵向缩放以此为不动点（否则一缩放图就整体跑掉）。 */
    val center: Double get() = (low + high) / 2.0

    /**
     * 纵向缩放：以 [center] 为不动点，把量程按 [factor] 拉伸/压缩。
     *
     * - `factor > 1` = 量程变大（价格被压扁，看全局形态）；
     * - `factor < 1` = 量程变小（价格被放大，看细节波动）。
     *
     * 量程下限钳到原量程的 [MIN_SPAN_RATIO]，避免一路捏到 0 之后
     * `toFraction` 的除法退化成「所有 K 线挤在同一条线上」。
     * 上限钳到 [MAX_SPAN_RATIO]，避免把 K 线缩成一个点。
     *
     * @param base 未缩放前的原始量程，用来算钳制边界（不要传缩放后的自己）
     */
    fun scaled(factor: Float, base: ValueRange): ValueRange {
        val baseSpan = base.high - base.low
        if (baseSpan <= EPSILON || factor <= 0f || !factor.isFinite()) return this
        val target = (high - low) * factor
        val minSpan = baseSpan * MIN_SPAN_RATIO
        val maxSpan = baseSpan * MAX_SPAN_RATIO
        val span = target.coerceIn(minSpan, maxSpan)
        val c = center
        return ValueRange(c - span / 2.0, c + span / 2.0)
    }

    /**
     * 纵向平移：整段量程上下移动（手指下滑 = 看更低价区）。
     *
     * 位移量按 [base]（**未缩放**的原始量程）计算 —— `pricePan` 存的始终是相对基准量程的
     * 比例，与缩放倍数解耦，所以缩放后、换周期、重开详情都能原样套用。
     *
     * 手势侧必须把**屏幕像素**按当前缩放倍数折算成这个比例
     * （见 `ChartGesture.pricePanFraction`）：手指走的是缩放后的量程，漏乘 zoom 的话，
     * 纵向放大两倍后同样拖 100px，画面会跑 200px。
     *
     * @param deltaFraction 手指位移占主图高度的比例（已按当前缩放折算）
     */
    fun panned(deltaFraction: Float, base: ValueRange = this): ValueRange {
        val baseSpan = base.high - base.low
        if (baseSpan <= EPSILON || deltaFraction == 0f) return this
        val shift = baseSpan * deltaFraction
        return ValueRange(low + shift, high + shift)
    }

    /**
     * 允许的纵向平移比例区间（相对 [base] 的跨度），闭区间。
     *
     * 与 [clampedTo] 是同一条规则的两种用法：
     * - 绘制时用 [clampedTo] 兜底（防止任何路径漏钳）；
     * - 手势时用本函数钳**累积量本身**。
     *
     * 后者不可省：若只钳渲染结果，`pricePan` 会一路累加到很离谱的值，
     * 而画面早就不动了 —— 此时反向拖动要先把这段「空行程」走完才见效，手感像坏了。
     */
    fun panLimit(base: ValueRange, currentSpan: Double): ClosedFloatingPointRange<Float> {
        val baseSpan = base.high - base.low
        if (baseSpan <= EPSILON || currentSpan <= EPSILON) return 0f..0f
        val minOverlap = min(currentSpan, baseSpan) * MIN_VISIBLE_SHARE.toDouble()
        if (minOverlap >= baseSpan) return 0f..0f
        // 位移 s 后：可视区 [base.low + s, base.high + s]（以 base 为参照的对称展开）
        // 需要与 [base.low, base.high] 重叠 >= minOverlap。
        // 上移（s < 0）时可视底边 = base.low + s，要求 <= base.high - minOverlap
        //   => s <= baseSpan - minOverlap
        // 下移（s > 0）时可视顶边 = base.high + s，要求 >= base.low + minOverlap
        //   => s >= -(baseSpan - minOverlap)
        val limit = ((baseSpan - minOverlap) / baseSpan).toFloat()
        return -limit..limit
    }

    /**
     * 重定视角时「把纵向中心对到 [value]（换周期后的现价居中）」所需的平移比例。
     *
     * 与 [panLimit] 的分工：那个是**手势**能拖多远，这个是**重定**时该停在哪。
     * 口径（2026-10-22 用户拍板：记住缩放、位置仍居中最新价）：
     * - 缩放倍数 [zoom] 是用户意图，**原样保留**（越界仍按 [MIN_SPAN_RATIO] / [MAX_SPAN_RATIO]
     *   收口，与 [scaled] 同一条边界）—— 换周期不再重算倍数，否则「记住缩放」等于没记；
     * - 中心尽量落在 [value] 上，但**不许把整段数据裁出画面**：量程不比数据窄时
     *   （`span >= baseSpan`）可挪余量只有 `(span - baseSpan) / 2`；量程比数据窄时
     *   退回 [panLimit]（保留 [MIN_VISIBLE_SHARE] 的重叠）。
     *
     * 两条合起来自然满足一个不变量：`zoom = 1f`（自动量程、用户没缩放过）**必然返回 0**。
     * 自动量程本来就把现价裹在里面，这时候再居中只会裁掉半屏蜡烛 —— 那是换周期后
     * 「看着像少了半张图」的来源。
     */
    fun panCenteringOn(value: Double, zoom: Float): Float {
        val baseSpan = high - low
        if (baseSpan <= EPSILON || !value.isFinite() || !zoom.isFinite() || zoom <= 0f) return 0f
        val span = baseSpan * zoom.coerceIn(MIN_SPAN_RATIO.toFloat(), MAX_SPAN_RATIO.toFloat())
        val wanted = ((value - center) / baseSpan).toFloat()
        if (!wanted.isFinite()) return 0f
        val limit = if (span >= baseSpan) {
            // 整段数据仍在画面里，可挪余量 = 两侧各自多出来的那半个跨度
            ((span - baseSpan) / 2.0 / baseSpan).toFloat()
        } else {
            val range = panLimit(this, span)
            max(abs(range.start), abs(range.endInclusive))
        }
        return wanted.coerceIn(-limit, limit)
    }

    /**
     * 把一段**绝对量程** [target] 换算成相对本量程（当前的自动量程）的意图，
     * 使 `this.scaled(zoom, this).panned(pan, this)` 仍落在 [target] 上。
     *
     * 用在**横向平移松手**的那一刻：手势期间量程被冻结（见 KlineChart 的 `priceBase`），
     * 松手若直接交回自动量程，它会按新窗口重算，K 线整块上下跳一下 ——
     * 用户报的「拖到历史 K 线时自动把 K 线摆到画布中间」。把这个冻结量程落成意图，
     * 取景就原地不动；之后是否回到自动适配，交给「复位」小标。
     *
     * 量程退化（跨度非正 / 非有限）返回 null：调用方保持原意图即可。
     */
    fun intentFor(target: ValueRange): PriceIntent? {
        val baseSpan = high - low
        val targetSpan = target.high - target.low
        if (!baseSpan.isFinite() || !targetSpan.isFinite()) return null
        if (baseSpan <= EPSILON || targetSpan <= EPSILON) return null
        val zoom = (targetSpan / baseSpan).toFloat()
            .coerceIn(MIN_SPAN_RATIO.toFloat(), MAX_SPAN_RATIO.toFloat())
        // [scaled] 以本量程的中心为不动点，[panned] 再按本量程跨度平移 —— 与回放式一一对应
        val pan = ((target.center - center) / baseSpan).toFloat()
        if (!pan.isFinite()) return null
        return PriceIntent(zoom, pan)
    }

    /**
     * 本量程与 [other] 的重叠占本量程跨度的比例（0..1）。
     *
     * 用来判「还要不要把取景钉在原地」：横向平移后新窗口的数据若基本落在冻结量程之外，
     * 硬留就会得到一张空图 —— 这时宁可按自动量程重排一次。
     * 跨度退化时返回 1（无从判断，按「看得见」处理，不去打断）。
     */
    fun overlapShare(other: ValueRange): Float {
        val span = high - low
        if (span <= EPSILON || !span.isFinite()) return 1f
        val overlap = min(high, other.high) - max(low, other.low)
        if (!overlap.isFinite()) return 1f
        return (overlap / span).toFloat().coerceIn(0f, 1f)
    }

    /** 归一化纵向位置：0 为顶部、1 为底部（像素轴向下），未定义值原样返回 NaN。 */
    fun toFraction(value: Double): Float = fractionRaw(value).coerceIn(-0.5f, 1.5f)

    /**
     * 归一化纵向位置，**不夹取**：出量程就是负数 / 大于 1。
     *
     * 只给「两点直线」这类**斜率必须保真**的画法用（[KlineChart][DrawGuideLine] 的锚点）。
     * 夹取对**单点**无害（蜡烛、网格、读数夹一下只是挪到视野外，本来也要被裁掉），
     * 但对一条直线是灾难：斜率由两端像素共同决定，任一端被按在 -0.5 / 1.5 上就改了斜率
     * —— 纵轴一缩放，锚点跑到量程外，线就绕着另一端转
     * （2026-11-23 用户「缩放纵坐标，直线穿过的点还是会变」）。
     * 越界的锚点交给 `clipLineToRect` 裁可见段，不需要在换算这一步提前夹。
     */
    fun fractionRaw(value: Double): Float {
        if (value.isNaN()) return Float.NaN
        val span = high - low
        if (span <= EPSILON) return 0.5f
        return ((high - value) / span).toFloat()
    }

    fun fromFraction(fraction: Float): Double {
        val span = high - low
        return high - fraction.toDouble() * span
    }

    /**
     * 纵轴刻度的步长（1-2-5 阶梯，随量程自动换档）。
     *
     * 单独暴露是因为刻度文字的**小数位要跟着 step 走**：step ≥ 1 时写整数
     * （8000、9000 这种），step 小于 1 才带小数。此前小数位跟着 tickSize 走，
     * BTC 的 0.1 会把刻度渲染成「8000.0 / 8500.0」，读起来不像刻度
     * （2026-11-22 用户「纵坐标不显示 8000，9000 这种间隔」）。
     */
    fun gridStep(count: Int = 5): Double {
        if (low.isNaN() || high.isNaN() || high <= low) return Double.NaN
        val rough = (high - low) / max(1, count)
        if (!rough.isFinite() || rough <= 0) return Double.NaN
        val magnitude = Math.pow(10.0, floor(Math.log10(rough)))
        val normalized = rough / magnitude
        val step = when {
            normalized < 1.5 -> 1.0
            normalized < 3.5 -> 2.0
            normalized < 7.5 -> 5.0
            else -> 10.0
        } * magnitude
        return if (step <= 0 || step.isInfinite() || step.isNaN()) Double.NaN else step
    }

    /** 纵轴刻度：取 1-2-5 阶梯，保证任何量级下都是 4~6 条网格线。 */
    fun gridLines(count: Int = 5): List<Double> {
        if (low.isNaN() || high.isNaN() || high <= low) return emptyList()
        val step = gridStep(count)
        if (step.isNaN()) return listOf(low, high)
        val first = ceil(low / step) * step
        val lines = mutableListOf<Double>()
        var value = first
        while (value <= high + step * 1e-6 && lines.size <= MAX_GRID_LINES) {
            lines.add(value)
            value += step
        }
        return lines
    }

    companion object {
        const val DEFAULT_PADDING = 0.06
        const val EPSILON = 1e-12
        const val MAX_GRID_LINES = 12

        /** 纵向缩放的量程下/上限（相对原始量程），防止捏到退化成一条线或一个点。 */
        const val MIN_SPAN_RATIO = 0.08
        const val MAX_SPAN_RATIO = 12.0

        /** 纵向平移后可视区与数据区至少要保留的重叠比例。全图表共用，见 [ChartViewport.MIN_VISIBLE_SHARE]。 */
        const val MIN_VISIBLE_SHARE = ChartViewport.MIN_VISIBLE_SHARE

        fun of(values: DoubleArray, from: Int = 0, to: Int = values.lastIndex): ValueRange? {
            val start = max(0, min(from, values.size))
            val end = min(to, values.size - 1)
            if (start > end) return null
            var low = Double.NaN
            var high = Double.NaN
            for (i in start..end) {
                val v = values[i]
                if (v.isNaN()) continue
                if (low.isNaN() || v < low) low = v
                if (high.isNaN() || v > high) high = v
            }
            return if (low.isNaN()) null else ValueRange(low, high)
        }

        fun of(values: Collection<Double>): ValueRange? =
            of(values.filterNot { it.isNaN() }.toDoubleArray())
    }
}

/** 实体宽度占槽宽的比例（与桌面 `chartMath.BODY_SHARE` 同口径）。 */
const val CANDLE_BODY_SHARE = 0.58f

/**
 * 一根蜡烛的实体宽度（px）—— 与桌面 `chartMath.candleBodyRect(...).w` 同口径。
 *
 * 两条规则，按优先级：
 *
 * 1. **槽里必须留出看得见的缝**：上限是 `floor(slot) - 2`。旧写法 `max(1f, slot * 0.66f)`
 *    在槽宽 3~7px 时实体占去大半，相邻两根糊成一条连续色带
 *    （2026-11-21 用户报「缩放时 K 线贴在一起」）。名义留 2px 是有原因的 —— 绘制边缘
 *    有抗锯齿，实测（桌面 `verify-candle-gap-cdp.mjs`）2px 的缝屏幕上只剩约 1px。
 * 2. 其余情况随槽宽等比（[CANDLE_BODY_SHARE]）。
 *
 * 不做像素取整：Compose 的矩形是浮点绘制，`x - width / 2` 已让柱体与影线同轴居中；
 * 桌面 canvas 那边要奇数宽 + 整数左缘，是因为 fillRect 只在整数坐标下才锐利。
 */
internal fun candleBodyWidth(slot: Float, share: Float = CANDLE_BODY_SHARE): Float {
    val cap = max(1f, floor(slot) - 2f)
    return max(1f, min(slot * share, cap))
}
