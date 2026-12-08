/** 图表几何纯函数：与 App ui/chart/ChartViewport.kt（ChartViewport + ValueRange）同一套规则。 */

export interface Range {
  low: number;
  high: number;
}

export function clampNum(v: number, lo: number, hi: number): number {
  return Math.min(hi, Math.max(lo, v));
}

const EPSILON = 1e-12;
/**
 * 自动量程的上下留白。0.06 时最长影线几乎顶到边框，蜡烛占满主图，
 * 每次换标的都得手动 Shift+滚轮把刻度缩下来 —— 直接把这个默认值调松，
 * 蜡烛占主图高约 71%（`1 / (1 + 2 * 0.20)`），一上来就是那个看着舒服的形。
 */
const DEFAULT_PADDING = 0.20;

/** 可见区间（闭区间，含 NaN 则跳过）的极值。 */
export function rangeOf(values: number[], from = 0, to = values.length - 1): Range | null {
  const start = Math.max(0, Math.min(from, values.length));
  const end = Math.min(to, values.length - 1);
  if (start > end) return null;
  let low = NaN;
  let high = NaN;
  for (let i = start; i <= end; i++) {
    const v = values[i];
    if (Number.isNaN(v)) continue;
    if (Number.isNaN(low) || v < low) low = v;
    if (Number.isNaN(high) || v > high) high = v;
  }
  return Number.isNaN(low) ? null : { low, high };
}

/** 上下各留 ratio 余量，否则最长影线会贴着边框。 */
export function padded(range: Range, ratio = DEFAULT_PADDING): Range {
  if (Number.isNaN(range.low) || Number.isNaN(range.high)) return { low: 0, high: 1 };
  if (range.low === range.high) {
    const pad = Math.max(Math.abs(range.low) * ratio, EPSILON);
    return { low: range.low - pad, high: range.high + pad };
  }
  const span = range.high - range.low;
  return { low: range.low - span * ratio, high: range.high + span * ratio };
}

/**
 * 归一化纵向位置（**不夹取**）：0 顶部、1 底部，出量程就是负数 / 大于 1。
 *
 * 只给「两点直线」这类**斜率必须保真**的画法用。夹取对**单点**无害（蜡烛、网格、读数
 * 夹一下只是挪到视野外，本来也会被裁掉），但对一条线是灾难：斜率由两端的像素共同决定，
 * 任一端被按在边界上都会改变斜率 —— 纵轴一缩放，锚点跑到量程外，线就绕着另一端转
 * （2026-11-23 用户「缩放纵坐标，直线穿过的点还是会变」）。
 * 越界的锚点交给 `clipLineToRect` 去裁可见段，不需要在换算这一步提前夹。
 */
export function rawFraction(range: Range, value: number): number {
  if (Number.isNaN(value)) return NaN;
  const span = range.high - range.low;
  if (span <= EPSILON) return 0.5;
  return (range.high - value) / span;
}

/**
 * 归一化纵向位置：0 顶部、1 底部；结果只夹到 [-0.5, 1.5]，超出的交给裁剪。
 * 单点用（蜡烛 / 网格 / 读数 / 水平线）；**两点直线一律走 [rawFraction]**。
 */
export function toFraction(range: Range, value: number): number {
  return clampNum(rawFraction(range, value), -0.5, 1.5);
}

export function fromFraction(range: Range, fraction: number): number {
  return range.high - fraction * (range.high - range.low);
}

/** 纵轴刻度：1-2-5 阶梯，任何量级下都是 4~6 条网格线。 */
export function gridLines(range: Range, count = 5): number[] {
  if (Number.isNaN(range.low) || Number.isNaN(range.high) || range.high <= range.low) return [];
  const rough = (range.high - range.low) / Math.max(1, count);
  const magnitude = Math.pow(10, Math.floor(Math.log10(rough)));
  const normalized = rough / magnitude;
  const step =
    (normalized < 1.5 ? 1 : normalized < 3.5 ? 2 : normalized < 7.5 ? 5 : 10) * magnitude;
  if (!(step > 0) || !Number.isFinite(step)) return [range.low, range.high];
  const lines: number[] = [];
  for (let v = Math.ceil(range.low / step) * step; v <= range.high + step * 1e-6; v += step) {
    lines.push(v);
    if (lines.length > 12) break;
  }
  return lines;
}

/* ── 价格量程（与 App ChartViewport.ValueRange + ChartGesture 同规则） ──
   纵向拖拽 = **平移画布**（把 K 线整体上下搬），纵向缩放只留给 Shift 滚轮。 */

/** 量程缩放的边界（相对自动量程的倍数），与 App ValueRange.MIN/MAX_SPAN_RATIO 同值。 */
export const MIN_SPAN_RATIO = 0.08;
export const MAX_SPAN_RATIO = 12;
/** 可视区与数据区的最小重叠比例（等于 App ValueRange.MIN_VISIBLE_SHARE）。 */
export const PRICE_MIN_VISIBLE_SHARE = 0.25;

/**
 * 价格量程上的「用户意图」：只存这两个量，实际量程由它们和当帧自动量程（base）算出。
 *
 * 都是**相对未缩放量程**的比值，所以自动量程随可见 K 线每帧变化时，
 * 用户的缩放/平移不会被自动量程带着漂 —— 与 App 的 priceZoom/pricePan 同语义。
 */
export interface PriceView {
  /** 累积缩放因子，1 = 自动量程。 */
  zoom: number;
  /** 中心相对自动量程中心的位移，单位为「未缩放量程跨度」（+ = 看到更高的价）。 */
  pan: number;
}

export function initialPriceView(): PriceView {
  return { zoom: 1, pan: 0 };
}

/** 是否已偏离自动量程（决定要不要显示「复位」小标）。 */
export function priceAdjusted(view: PriceView): boolean {
  return view.zoom !== 1 || view.pan !== 0;
}

function baseSpanOf(base: Range): number {
  return base.high - base.low;
}

function viewSpan(base: Range, zoom: number): number {
  return baseSpanOf(base) * clampNum(zoom, MIN_SPAN_RATIO, MAX_SPAN_RATIO);
}

/**
 * 平移上限（价格为单位的「中心可偏移量」）。
 *
 * 收口条件是**几何重叠**而不是位移比例：可视区与数据区的重叠必须 >=
 * `min(可视跨度, 数据跨度) * PRICE_MIN_VISIBLE_SHARE`。按位移比例钳（比如「最多移半屏」）
 * 在放大到 12 倍时会退化成「位移上限远小于可视跨度」而几乎拖不动，
 * 反过来缩小时又能把 K 线整屏拖出去。
 *
 * 令 spanB = 数据跨度、s = 可视跨度，重叠恰好等于 `min(s, spanB) * share` 时中心偏移量为
 * `(s + spanB) / 2 - min(s, spanB) * share`（两种情况合并后的闭式解）。
 */
export function pricePanLimit(base: Range, zoom: number): number {
  const baseSpan = baseSpanOf(base);
  const span = viewSpan(base, zoom);
  if (!(baseSpan > 0)) return 0;
  return Math.max(0, (span + baseSpan) / 2 - Math.min(span, baseSpan) * PRICE_MIN_VISIBLE_SHARE);
}

/** 把意图量夹进合法区间（缩放夹倍数、平移夹重叠）；非有限值一律退回自动量程。 */
export function clampPriceView(view: PriceView, base: Range): PriceView {
  const zoom = Number.isFinite(view.zoom)
    ? clampNum(view.zoom, MIN_SPAN_RATIO, MAX_SPAN_RATIO)
    : 1;
  const baseSpan = baseSpanOf(base);
  if (!(baseSpan > 0) || !Number.isFinite(view.pan)) return { zoom, pan: 0 };
  const limit = pricePanLimit(base, zoom) / baseSpan;
  return { zoom, pan: clampNum(view.pan, -limit, limit) };
}

/**
 * 重定视角时「把纵向中心对到 [value]（换周期 / 换标的后的现价）」所需的平移量。
 *
 * 缩放倍数 [zoom] 是用户意图，**原样保留** —— 换周期不重算倍数，否则「记住缩放」等于没记。
 * 中心尽量落在 [value] 上，但不许把整段数据裁出画面：量程不比数据窄时可挪余量只有
 * `(span - baseSpan) / 2`；量程比数据窄时退回 [pricePanLimit]（与手势同一条收口）。
 * 推论：`zoom = 1`（自动量程）必然返回 0 —— 自动量程本来就把现价裹在里面。
 * 与 App `ValueRange.panCenteringOn` 同口径。
 */
export function pricePanCenteringOn(base: Range, value: number, zoom: number): number {
  const baseSpan = baseSpanOf(base);
  if (!(baseSpan > EPSILON) || !Number.isFinite(value) || !Number.isFinite(zoom) || zoom <= 0) return 0;
  const span = viewSpan(base, zoom);
  const wanted = (value - rangeCenter(base)) / baseSpan;
  if (!Number.isFinite(wanted)) return 0;
  const limit = span >= baseSpan
    ? (span - baseSpan) / 2 / baseSpan
    : pricePanLimit(base, zoom) / baseSpan;
  return clampNum(wanted, -limit, limit);
}

/** 由自动量程 + 用户意图算出真正要画的量程。 */
export function priceRange(base: Range, view: PriceView): Range {
  const baseSpan = baseSpanOf(base);
  if (!(baseSpan > 0)) return base;
  const v = clampPriceView(view, base);
  const span = baseSpan * v.zoom;
  const center = rangeCenter(base) + v.pan * baseSpan;
  return { low: center - span / 2, high: center + span / 2 };
}

function rangeCenter(range: Range): number {
  return (range.low + range.high) / 2;
}

/**
 * 把一段**绝对量程** [target] 换算成相对 [base]（当前窗口的自动量程）的意图，
 * 使 `priceRange(base, 意图)` 仍落在 [target] 上。
 *
 * 用在**横向平移松手**的那一刻：手势期间量程被冻结（见 KlineCanvas 的 `panBaseRef`），
 * 松手若直接交回自动量程，它会按新窗口重算，K 线整块上下跳一下 ——
 * 用户报的「拖到历史时自动把 K 线摆到画布中间」。把这个冻结量程落成意图，
 * 取景就原地不动；之后是否回到自动适配，交给「复位」小标。
 *
 * 量程退化（跨度非正 / 非有限）返回 null：调用方保持原意图即可。
 * 与 App `ValueRange.intentFor` 同口径。
 */
export function priceIntentFor(target: Range, base: Range): PriceView | null {
  const baseSpan = baseSpanOf(base);
  const targetSpan = baseSpanOf(target);
  if (!Number.isFinite(baseSpan) || !Number.isFinite(targetSpan)) return null;
  if (baseSpan <= EPSILON || targetSpan <= EPSILON) return null;
  const zoom = clampNum(targetSpan / baseSpan, MIN_SPAN_RATIO, MAX_SPAN_RATIO);
  const pan = (rangeCenter(target) - rangeCenter(base)) / baseSpan;
  if (!Number.isFinite(pan)) return null;
  return { zoom, pan };
}

/**
 * [a] 与 [b] 的重叠占 [a] 跨度的比例（0..1）。
 *
 * 用来判「还要不要把取景钉在原地」：横向平移后新窗口的数据若基本落在冻结量程之外，
 * 硬留就会得到一张空图 —— 这时宁可按自动量程重排一次。跨度退化时返回 1。
 * 与 App `ValueRange.overlapShare` 同口径。
 */
export function overlapShare(a: Range, b: Range): number {
  const span = baseSpanOf(a);
  if (!Number.isFinite(span) || span <= EPSILON) return 1;
  const overlap = Math.min(a.high, b.high) - Math.max(a.low, b.low);
  if (!Number.isFinite(overlap)) return 1;
  return clampNum(overlap / span, 0, 1);
}

/**
 * 纵向拖拽 → 平移量程：**向下拖（deltaY > 0）= 内容下移 = 可视区上移 = 看到更高的价**。
 *
 * 位移换算成量程单位是 `deltaY / 绘图区高度 * 当前可视跨度`；再除以 base 跨度归一化
 * （pan 的单位是 base 跨度），两者相消后正好是 `zoom`。
 */
export function panPriceView(
  view: PriceView,
  deltaY: number,
  plotHeightPx: number,
  base: Range,
): PriceView {
  if (!(plotHeightPx > 0) || !Number.isFinite(deltaY)) return clampPriceView(view, base);
  const v = clampPriceView(view, base);
  return clampPriceView({ zoom: v.zoom, pan: v.pan + (deltaY / plotHeightPx) * v.zoom }, base);
}

/** 纵向缩放（Shift 滚轮）：以当前可视中心为不动点，只改倍数。 */
export function zoomPriceView(view: PriceView, factor: number, base: Range): PriceView {
  if (!Number.isFinite(factor) || factor <= 0) return clampPriceView(view, base);
  const v = clampPriceView(view, base);
  return clampPriceView({ zoom: v.zoom * factor, pan: v.pan }, base);
}

export type DragAxis = 'H' | 'V';

/**
 * 拖拽的方向锁：累积位移够 threshold 才定性，两个方向都不到时返回 null（还没定）。
 *
 * 定性的那一轴整场不再改 —— 上下与左右不允许叠加：否则斜着拖时两个轴一起动，
 * 用户根本控制不住。到阈值后用**绝对值较大的那个方向**定性，打平判横向
 * （横向平移是更高频的操作）。
 */
export function axisLock(accumX: number, accumY: number, threshold: number): DragAxis | null {
  if (threshold <= 0) return null;
  const ax = Math.abs(accumX);
  const ay = Math.abs(accumY);
  if (ax < threshold && ay < threshold) return null;
  return ax >= ay ? 'H' : 'V';
}

/* ── 时间轴视窗（只看「看多宽 + 右端停哪」两个用户意图量） ────────────── */

export interface Viewport {
  visibleBars: number;
  rightOffset: number;
}

export const MIN_BARS = 15;
export const MAX_BARS = 600;
export const DEFAULT_VISIBLE = 60;
export const DEFAULT_RIGHT_BLANK = 3;
const MIN_VISIBLE_SHARE = 0.25;

/**
 * 翻页提前量的下限/上限（根）。取「一屏」（= 可见根数）夹在这两个数之间：
 * 窗口很窄时至少留 24 根余量，很宽时也不必超过 120 —— 再早请求只是把网络提前量拉长，
 * 肉眼看到的仍然是「撞墙才来」。
 *
 * 与 App `ChartViewport.MIN_OLDER_MARGIN/MAX_OLDER_MARGIN` 同口径。
 */
export const OLDER_MARGIN_MIN = 24;
export const OLDER_MARGIN_MAX = 120;

export function initialViewport(): Viewport {
  return { visibleBars: DEFAULT_VISIBLE, rightOffset: DEFAULT_RIGHT_BLANK };
}

/** 判「偏离默认取景」的容差（根）：浮点缩放/平移回不到精确整数，差这点肉眼看不出。 */
const VIEWPORT_EPS = 1e-3;

/**
 * 横向视窗是否已偏离默认取景（缩放过宽度，或右端不在最新价的默认留白上）。
 * 与 [priceAdjusted] 合起来决定「复位」小标亮不亮。与 App `ChartViewport.isInitial` 同口径。
 */
export function viewportAdjusted(v: Viewport): boolean {
  return Math.abs(v.visibleBars - DEFAULT_VISIBLE) > VIEWPORT_EPS
    || Math.abs(v.rightOffset - DEFAULT_RIGHT_BLANK) > VIEWPORT_EPS;
}

function minVisible(barCount: number): number {
  return Math.min(MIN_BARS, Math.max(1, barCount));
}

/**
 * 窗口宽度上限，**与序列长短无关**：窗口允许比数据宽，多出来的部分落在左侧 ——
 * 序列保持原宽停在右端、左端留空（对齐 TradingView/币安，2026-10-03 用户拍板）。
 *
 * 旧行为写作 `min(barCount, MAX_BARS)`：短序列（如 6 月周期只有 13 根）窗口被收窄成
 * 「整段撑满一屏」，槽宽 = 绘图宽 / 根数，而实体宽另有固定上限 ⇒ 看起来是一张
 * 「实体窄、间距巨大」的散图，且 min=max 连缩放都锁死了。
 */
function maxVisible(): number {
  return MAX_BARS;
}

function maxRightBlank(visible: number): number {
  return Math.max(0, visible * (1 - MIN_VISIBLE_SHARE));
}

export function clampViewport(v: Viewport, barCount: number): Viewport {
  const visible = clampNum(v.visibleBars, minVisible(barCount), maxVisible());
  // 下限 = 「视窗与数据仍有交集」（`≥ -(barCount-1)`，永远至少露一根 K，不会整屏空白）。
  // 旧口径分两档：长序列钉死 `start ≥ 0`（左端不许出现数据前空白），短序列钉死
  // `rightOffset ≥ 0`（数据右贴边）—— 两档都会把缩放锚点焊死：周线缩到最小
  // （整段一屏放下）后，锚点算出的落点一进钳制就被顶回去，缩放只能围着数据
  // 被钉住的位置转（2026-12-05 用户报）。
  // 放宽后锚点优先，数据可以在缩放/平移中滑出一屏；历史起点处露出的空白由
  // needsOlder 触发补页（无更早数据时留白，与缩小路径同口径）。
  const minOffset = -(barCount - 1);
  // 右界**恒为** maxRightBlank（数据区至少占 MIN_VISIBLE_SHARE），与序列长短无关。
  // 旧口径在序列比窗口窄时收紧成 `visible - barCount`，代价是缩到整段刚好铺满那一刻
  // 上限恰好等于 0：画布一点拖不动（2026-11-06 用户报）。整段可见时同样要留出
  // 拖进右侧空白的行程，才和放大后一样随手可拖。
  const maxOffset = maxRightBlank(visible);
  return { visibleBars: visible, rightOffset: clampNum(v.rightOffset, minOffset, maxOffset) };
}

/** 绘图区左端（浮点，可为负、可越出序列末尾）：位置按它算，取数不能。 */
export function plotStart(v: Viewport, barCount: number): number {
  if (barCount <= 0) return 0;
  const c = clampViewport(v, barCount);
  return barCount + c.rightOffset - c.visibleBars;
}

/**
 * 「现在该请上层补一页更早的历史了吗」—— 翻页触发的**唯一判据**，与手势方向无关。
 *
 * 判据必须由视窗自己回答，而不是由某条手势路径回答：缩小（可见根数变大）时
 * `clampViewport` 会把 `rightOffset` 往小处夹，窗口左端一路越过序列起点，
 * 画面上左侧数据“用完”、露出空白 —— 手指既没拖动、也没发生 pan。若这个判断只写在
 * 拖动分支里，「一直缩小」整段都不会补页。
 *
 * 取**提前量**而不是「贴到第 0 根」：真到 0 才请求，数据回来前的那几帧左端就是空白，
 * 一屏一屏地“撞墙”。提前量 = 一屏，夹在 [OLDER_MARGIN_MIN, OLDER_MARGIN_MAX]。
 *
 * 只回答「需不需要」，不负责去重 / 在飞 / 失败退避 —— 那些在 ChartView 侧收口。
 */
export function needsOlder(v: Viewport, barCount: number): boolean {
  if (barCount <= 0) return false;
  const margin = clampNum(
    clampViewport(v, barCount).visibleBars,
    OLDER_MARGIN_MIN,
    OLDER_MARGIN_MAX,
  );
  return plotStart(v, barCount) < margin;
}

/** 真实数据的可见区间（夹在 0..barCount-1 内），只用于算量程。 */
export function dataWindow(v: Viewport, barCount: number): [number, number] {
  if (barCount <= 0) return [0, -1];
  const c = clampViewport(v, barCount);
  const end = clampNum(Math.floor(barCount - 1 + c.rightOffset), 0, barCount - 1);
  const start = clampNum(Math.floor(barCount + c.rightOffset - c.visibleBars), 0, end);
  return [start, end];
}

/** 完整绘图区区间（含右侧留白，可能越界）：纯几何用，索引一律 getOrNull。 */
export function plotRange(v: Viewport, barCount: number): [number, number] {
  if (barCount <= 0) return [0, -1];
  const c = clampViewport(v, barCount);
  return [
    Math.floor(barCount + c.rightOffset - c.visibleBars),
    Math.floor(barCount - 1 + c.rightOffset),
  ];
}

/** 平移：deltaBars > 0（手指右移）= 看更早的数据。 */
export function panViewport(v: Viewport, deltaBars: number, barCount: number): Viewport {
  return clampViewport({ visibleBars: v.visibleBars, rightOffset: v.rightOffset - deltaBars }, barCount);
}

/**
 * 缩放：anchorRatio 处的蜡烛保持不动（0 左端、1 右端）。
 *
 * 钳制口径（2026-12-05 重定）：**锚点优先**，唯一硬约束是「视窗与数据仍有交集」
 * （见 [clampViewport]）。旧口径的两堵墙 —— 长序列 `start ≥ 0`（左端不许出现
 * 数据前空白）、短序列 `rightOffset ≥ 0` 与 `visible - barCount` 上限（数据右贴边）
 * —— 都会把锚点落点顶回去：周线缩到最小（整段一屏放下）后，缩放只能围着数据
 * 被钉住的位置转，鼠标位置完全失效。
 * 上限恒为 [maxRightBlank]（数据区至少占 MIN_VISIBLE_SHARE）。
 */
export function zoomViewport(
  v: Viewport,
  barFactor: number,
  anchorRatio: number,
  barCount: number,
): Viewport {
  const c = clampViewport(v, barCount);
  if (barCount <= 0 || !Number.isFinite(barFactor) || barFactor <= 0) return c;
  const target = clampNum(
    c.visibleBars * clampNum(barFactor, 0.05, 20),
    minVisible(barCount),
    maxVisible(),
  );
  const start = barCount + c.rightOffset - c.visibleBars;
  const ratio = clampNum(anchorRatio, 0, 1);
  const anchor = start + c.visibleBars * ratio;
  const newStart = anchor - target * ratio;
  const rightOffset = clampNum(
    newStart + target - barCount,
    -(barCount - 1),
    maxRightBlank(target),
  );
  return clampViewport({ visibleBars: target, rightOffset }, barCount);
}

/* ── 滚轮缩放动画（2026-12-08 连续化重定参） ────────────────── */

/**
 * 滚轮一格（Windows 标准 delta=±120）折算的倍率系数。
 * 旧值 0.0015 = 每格 ±16%，慢滚时一次一跳、肉眼明显分段；
 * 降到 0.0009 = 每格 ±11.4%，单跳幅度减半，配合 [ZOOM_EASE] 拉长的动画尾把格与格接上。
 */
export const ZOOM_WHEEL_SENS = 0.0009;

/**
 * 缩放动画的对数行程**每帧消耗比例**：剩余行程按 `exp(log(remaining) * ease)` 指数趋近。
 * 旧值 0.35 每格 9 帧就收尾（~150ms），慢滚（间隔 >150ms）时格与格之间出现静止段；
 * 0.18 单格行程摊成 12 帧（~200ms，配合 [ZOOM_EASE_EPS] 提前收口），5 格/秒的中速
 * 滚动动画恰好首尾相接。
 */
export const ZOOM_EASE = 0.18;

/**
 * 行程残量低于这个对数差就一步到位。0.012 = 终帧残量 ≤1.2% 倍率 —— 肉眼不可辨，
 * 但把单格尾程从 18 帧收短到 12 帧：缩放动画每帧都是一次全量重画，长尾 × 持续滚动
 * 就是掉帧（2026-12-08 用户报，同日基准与修法见 `.workbuddy/tmp/2026-12-08-zoom/`）。
 */
export const ZOOM_EASE_EPS = 0.012;

/**
 * 缩放动画的一帧步进（纯函数，供 [KlineCanvas] 的 rAF 循环与校验脚本共用）：
 * 返回本帧应应用的倍率 —— 正常按对数行程的 ease 比例趋近；残量小于阈值时一次归一。
 */
export function zoomAnimStep(pending: number, ease: number = ZOOM_EASE): number {
  const logLeft = Math.log(pending);
  return Math.abs(logLeft) < ZOOM_EASE_EPS ? pending : Math.exp(logLeft * ease);
}

/** 归一化横坐标（0..1）反查蜡烛下标，结果夹回序列内。 */
export function indexAt(v: Viewport, fraction: number, barCount: number): number {
  const [first, last] = plotRange(v, barCount);
  if (first > last || barCount <= 0) return -1;
  const span = clampViewport(v, barCount).visibleBars - 1;
  if (span <= 0) return clampNum(first, 0, barCount - 1);
  const raw = plotStart(v, barCount) + clampNum(fraction, 0, 1) * span;
  return clampNum(Math.round(raw), 0, barCount - 1);
}

/**
 * 归一化横坐标（0..1）→ **浮点槽位下标**，是画布里 `xOf(i) = (i - start + 0.5) * slot`
 * 的严格反式，**两端都不夹回序列**（可为负、可越出末根）。
 *
 * 与 [indexAt] 的分工：那个取整并夹回 `0..barCount-1`，供顶部读数与空开命中（必须落在真实
 * K 线上）；本函数给十字光标定位 —— 视窗右侧那段没有蜡烛的留白同样是「未来的槽」，
 * 光标要能停在上面、读外推出来的时间与价位（2026-12-02 用户「看不到预测的日期和点位」）。
 *
 * 空序列返回 NaN：没有序列就没有任何槽位可言。
 */
export function barIndexAt(v: Viewport, fraction: number, barCount: number): number {
  if (barCount <= 0) return NaN;
  const visible = clampViewport(v, barCount).visibleBars;
  return plotStart(v, barCount) - 0.5 + clampNum(fraction, 0, 1) * visible;
}

/**
 * 归一化横坐标（0..1）是否真的压在**某根蜡烛的格子里**。
 *
 * 为什么需要它：视窗右侧有一段留白（`Viewport.rightOffset`，默认 3 根），那段位置上
 * 没有蜡烛，但 `indexAt` 会把结果**夹回最后一根** —— 于是「鼠标停在最新 K 线右边」
 * 时，十字光标的竖线会画在最新那根上，看上去像选中了它（或者像一根莫名其妙的竖线）。
 *
 * 判据与画法同源：一根蜡烛占 `[中心 - 半格, 中心 + 半格]`，折算成浮点下标就是
 * `[i - 0.5, i + 0.5]`，所以「压在蜡烛上」⇔ 浮点下标落在 `[-0.5, barCount - 1 + 0.5]` 内。
 * 夹 `fraction` 到 [0,1] 与 `indexAt` 一致 ⇒ 落到右侧价格刻度列上时同样判 false。
 */
export function overDataAt(v: Viewport, fraction: number, barCount: number): boolean {
  if (barCount <= 0) return false;
  const span = Math.max(0, clampViewport(v, barCount).visibleBars - 1);
  const raw = plotStart(v, barCount) + clampNum(fraction, 0, 1) * span;
  return raw >= -0.5 && raw <= barCount - 1 + 0.5;
}

/* ── 时间锚点（两点直线用）：时间戳 ⇄ 浮点下标 ────────────── */

/**
 * 时间戳 → **浮点下标**。
 *
 * 与它严格互逆的是 `timeAtIndex`，而画布里的 `xOf(i) = (i - start + 0.5) * slot`
 * 用同一套下标 ⇒「点击落点 → 锚点 → 回放位置」是封闭的，线不会因来回换算漂移。
 * 不用 `indexAt`：那个带末端的半格取整（给读数与命中用），拿它反换算会漂。
 *
 * 数据内按相邻两根插值（1M 的相邻间隔是 28~31 天，不是固定 30 天；缺根的洞同理）；
 * 首尾之外按 `intervalMs` 外推 —— 线画到未来/过去都是合法的。
 */
export function timeIndexOf(
  candles: readonly { timestamp: number }[],
  t: number,
  intervalMs: number,
): number {
  const n = candles.length;
  if (n === 0 || !Number.isFinite(t) || !(intervalMs > 0)) return NaN;
  const first = candles[0].timestamp;
  if (n === 1) return (t - first) / intervalMs;
  const last = candles[n - 1].timestamp;
  if (t <= first) return (t - first) / intervalMs;
  if (t >= last) return n - 1 + (t - last) / intervalMs;
  let lo = 0;
  let hi = n - 1;
  while (hi - lo > 1) {
    const mid = (lo + hi) >> 1;
    if (candles[mid].timestamp <= t) lo = mid;
    else hi = mid;
  }
  const span = candles[hi].timestamp - candles[lo].timestamp;
  return span > 0 ? lo + (t - candles[lo].timestamp) / span : lo;
}

/** 浮点下标 → 时间戳（`timeIndexOf` 的反函数；数据窗口外同样按 `intervalMs` 外推）。 */
export function timeAtIndex(
  candles: readonly { timestamp: number }[],
  index: number,
  intervalMs: number,
): number {
  const n = candles.length;
  if (n === 0 || !Number.isFinite(index)) return NaN;
  const first = candles[0].timestamp;
  if (n === 1) return first + index * intervalMs;
  const last = candles[n - 1].timestamp;
  if (index <= 0) return first + index * intervalMs;
  if (index >= n - 1) return last + (index - (n - 1)) * intervalMs;
  const i = Math.floor(index);
  return candles[i].timestamp + (index - i) * (candles[i + 1].timestamp - candles[i].timestamp);
}

/* ── 时间轴标签落点 ───────────────────────────────────── */

export interface TimeLabelPlacement {
  index: number;
  leftPx: number;
}

/**
 * 三条规则缺一不可：按标签宽度折半得到左边缘；左边缘夹进 [0, plotWidth-labelWidth]；
 * 夹完后仍要与上一条已画标签保持 minGap，不够就整条丢掉（否则夹回来的首条会与第二条糊住）。
 */
export function timeLabelPlacements(
  centersPx: number[],
  labelWidthPx: number,
  plotWidthPx: number,
  minGapPx: number,
  step: number,
): TimeLabelPlacement[] {
  if (centersPx.length === 0 || plotWidthPx <= 0) return [];
  const stride = Math.max(1, step);
  const rightLimit = Math.max(0, plotWidthPx - labelWidthPx);
  const placed: TimeLabelPlacement[] = [];
  let lastLeft = -Infinity;
  for (let i = 0; i < centersPx.length; i += stride) {
    const left = clampNum(centersPx[i] - labelWidthPx / 2, 0, rightLimit);
    if (left - lastLeft >= minGapPx) {
      lastLeft = left;
      placed.push({ index: i, leftPx: left });
    }
  }
  return placed;
}

/* ── K 线实体（主图蜡烛 / 副图量柱共用一份落位规则）────────────────── */

/** 实体宽度占槽宽的比例（与 App `ChartViewport.BODY_SHARE` 同口径）。 */
export const BODY_SHARE = 0.58;

export interface BodyRect {
  /** 左缘（整数像素列：奇数宽才能让柱心落在像素列正中的 `round(centerX) + 0.5`）。 */
  left: number;
  /** 宽度，**恒为奇数**、>= 1 —— 见下面「柱心与影线共线」。 */
  w: number;
}

/**
 * 一根柱体在槽里的落位。`centerX` 是这一根的中心（浮点，通常就是 `xOf(i)`），
 * `slot` 是槽宽（绘图宽 / 可见根数），`dpr` 是画布的 devicePixelRatio。
 *
 * **全程在设备像素里计算**（2026-12-08 重定）：旧版在 CSS 像素粒度上要求
 * 「实体 ≤ 槽宽 − 2px 缝」，槽宽降到 4px 时上限只剩 2、取奇数后 = 1px ——
 * 实体塌成和影线一样粗的细线（用户报「明明还有很多，突然就切成细的了」）。
 * 而高 DPI 屏（Windows 125%/150%）上 4css px 的槽在设备像素里有 5~6dpx，
 * 放得下「实体 + 缝」。缝只保证 ≥ 1 个**设备像素**：缝列与实体边缘都落在设备像素
 * 网格上（整列留空、零抗锯齿侵蚀）。旧规则的「名义 2px 缝」正是在防抗锯齿吃缝 ——
 * CSS 粒度下边缘半遮半露，1px 名义缝肉眼就没了；设备粒度对齐后这个敌人不存在了，
 * 恒 1 设备像素的缝在屏幕上就是一条清晰的背景色列，2026-11-21 的「糊成色带」不会复发。
 *
 * 三条约束，按优先级排：
 *
 * 1. **柱心与影线近似共线**。柱心压在 `round(centerX * dpr) + 0.5` 个设备像素上；
 *    影线仍吸在 CSS 网格（`vline`），偏差 ≤ 0.5/dpr 个 CSS 像素、始终被实体盖住，
 *    肉眼不可辨（旧版 1px 整档错位的病灶在设备粒度下天然消失）。
 * 2. **槽里必须留缝**（见上），宽度按 0.58 槽宽起算（BODY_SHARE）。
 * 3. 两条打架时**让宽度、不让对齐**：向上取的那一档奇数放不进上限就往下取一档。
 *
 * 返回值仍是 **CSS 单位**（fillRect 直接用）：`w = wD / dpr`、`left` 落在 1/dpr 网格。
 */
export function candleBodyRect(centerX: number, slot: number, dpr = 1): BodyRect {
  const d = Math.max(1, dpr);
  const slotD = Math.max(1, slot * d);
  const cap = Math.max(1, Math.floor(slotD) - 1);
  const wanted = Math.max(1, Math.round(slotD * BODY_SHARE));
  // 向上取一档奇数（奇数宽才有「整数设备左缘 + 柱心压半设备像素」的解）
  let w = wanted | 1;
  if (w > cap) w = Math.max(1, (wanted - 1) | 1);
  const centerD = Math.round(centerX * d);
  return { left: (centerD - (w - 1) / 2) / d, w: w / d };
}
