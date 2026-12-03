/**
 * 两点直线（趋势线）的领域模型：**纯函数 + 零依赖**。
 *
 * 一条线 = 两个**数据空间**锚点（时间戳 ms + 价格）。屏幕坐标由「当前视窗 + 价格量程」
 * 实时算出来，所以平移/缩放时线跟着数据走，而不是钉在屏幕上。
 * 锚点用时间戳而不是蜡烛下标：下标会随新 K 线追加之类的事漂移（序列是滚动的 300 根窗口），
 * 时间戳是绝对量 —— 重开应用后锚点仍指在同一分钟，且换周期也还落在同一段行情上。
 *
 * 顺序就是**添加顺序**，不排序（与 priceLines.ts 同一条规矩）：拖拽期间下标必须稳定。
 *
 * 零依赖是硬要求：`.mts` 单测靠 Node 直接跑（Node 的 ESM 解析不接受无扩展名相对导入）。
 * 唯一的例外是 `lineNote.ts` —— 它本身也是零依赖、只做文本归一化。
 */

import { normalizeLineNote } from './lineNote';

/** 直线的一个锚点：时间戳（ms）+ 价格。 */
export interface TrendAnchor {
  t: number;
  p: number;
}

/** 端点标识。 */
export type TrendEnd = 'a' | 'b';

export interface TrendLine {
  a: TrendAnchor;
  b: TrendAnchor;
  /**
   * 备注（图上线旁那几个字）。与水平线的 `note` 同一口径：空 = 没有这个字段。
   *
   * ⚠️ 所有「产出一条新线」的函数都必须**展开原对象**（`{ ...line, a, b }`）而不是
   * 重新拼 `{ a, b }` —— 后者会把备注连同以后加的其它字段一起吞掉。
   */
  note?: string;
  /**
   * 线型覆盖。与水平线 `PriceLine.dashed` 同一口径：**字段缺失 = 虚线**（划线出生即虚线，
   * 2026-12-03 用户），显式 `false` = 用户改回了实线，判断一律 `line.dashed !== false`。
   * 纯样式开关，不参与身份、不影响手势命中（命中按几何算，与线型无关）。
   */
  dashed?: boolean;
}

/** 按标的索引的直线表（键 = `市场:标的`，与水平线同一套键）。 */
export type TrendStore = Record<string, TrendLine[]>;

/**
 * 端点把手的命中半径（像素）。比线身的容差大：把手是「改角度」的唯一入口，
 * 难点中就等于没法编辑（线身抓错了只是平移，把手抓错了会改斜率）。
 */
export const TREND_HANDLE_HIT_PX = 6;
/** 线身命中容差（像素），与水平线的 LINE_HIT_PX 同值。 */
export const TREND_BODY_HIT_PX = 4;
/**
 * 「按住线身整根平移」的命中带宽（像素，2026-11-23 起）。
 *
 * 比选中用的 [TREND_BODY_HIT_PX] 宽一些（按住要准头，4px 鼠标很难压住），
 * 但仍是窄带：这条带子与线同向、横切整个绘图区，宽了就是「拖纵轴量程顺手把线拖走」。
 * 只对**已选中**那条生效（2026-11-25）：未选中时这条带只负责「按到就选中」。
 */
export const TREND_BODY_GRAB_PX = 8;

const EPSILON = 1e-9;

function finiteAnchor(v: unknown): TrendAnchor | null {
  if (!v || typeof v !== 'object') return null;
  const { t, p } = v as { t?: unknown; p?: unknown };
  if (typeof t !== 'number' || typeof p !== 'number') return null;
  if (!Number.isFinite(t) || !Number.isFinite(p)) return null;
  return { t, p };
}

function finiteLine(v: unknown): TrendLine | null {
  if (!v || typeof v !== 'object') return null;
  const { a, b, note, dashed } = v as {
    a?: unknown;
    b?: unknown;
    note?: unknown;
    dashed?: unknown;
  };
  const fa = finiteAnchor(a);
  const fb = finiteAnchor(b);
  if (!fa || !fb) return null;
  const line: TrendLine = { a: fa, b: fb };
  const text = normalizeLineNote(note);
  if (text) line.note = text;
  // 线型：缺失 = 虚线，只有显式 false（用户改回实线）才落字段（与 PriceLine 的解析同一口径）
  if (dashed === true || dashed === false) line.dashed = dashed;
  return line;
}

/** 读一份直线表：坏数据一律丢弃而不是抛错 —— 它是用户点出来的，重建成本极低。 */
export function parseTrendStore(raw: string | null): TrendStore {
  if (!raw) return {};
  let parsed: unknown;
  try {
    parsed = JSON.parse(raw);
  } catch {
    return {};
  }
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return {};
  const out: TrendStore = {};
  for (const [key, value] of Object.entries(parsed as Record<string, unknown>)) {
    if (!Array.isArray(value)) continue;
    const lines = value
      .map(finiteLine)
      .filter((l): l is TrendLine => l !== null);
    if (lines.length > 0) out[key] = lines;
  }
  return out;
}

/** 加一条直线。三点共线不判、自交不判 —— 只挡「两个锚点完全重合」这种画不出来的输入。 */
export function addTrendLine(
  lines: readonly TrendLine[],
  a: TrendAnchor,
  b: TrendAnchor,
): TrendLine[] {
  const fa = finiteAnchor(a);
  const fb = finiteAnchor(b);
  if (!fa || !fb) return [...lines];
  if (fa.t === fb.t && fa.p === fb.p) return [...lines];
  return [...lines, { a: fa, b: fb }];
}

/** 删第 index 条。越界返回原样（调用方可能拿着上一帧的下标）。 */
export function removeTrendLine(lines: readonly TrendLine[], index: number): TrendLine[] {
  if (index < 0 || index >= lines.length) return [...lines];
  return lines.filter((_, i) => i !== index);
}

/**
 * 线身整体平移（拖拽用；两个锚点同加一个位移）。
 * 拖拽期间下标不变（见文件头），位移由画布层按**当前映射**换算成数据空间的两个增量。
 */
export function moveTrendLineBy(
  lines: readonly TrendLine[],
  index: number,
  deltaTime: number,
  deltaPrice: number,
): TrendLine[] {
  if (index < 0 || index >= lines.length) return [...lines];
  if (!Number.isFinite(deltaTime) || !Number.isFinite(deltaPrice)) return [...lines];
  return lines.map((l, i) =>
    i === index
      ? {
          ...l,
          a: { t: l.a.t + deltaTime, p: l.a.p + deltaPrice },
          b: { t: l.b.t + deltaTime, p: l.b.p + deltaPrice },
        }
      : l,
  );
}

/** 拖某一端改角度（另一端不动，直线绕另一端转）。 */
export function moveTrendAnchor(
  lines: readonly TrendLine[],
  index: number,
  end: TrendEnd,
  anchor: TrendAnchor,
): TrendLine[] {
  const fa = finiteAnchor(anchor);
  if (index < 0 || index >= lines.length || !fa) return [...lines];
  return lines.map((l, i) =>
    i === index ? (end === 'a' ? { ...l, a: fa } : { ...l, b: fa }) : l,
  );
}

/**
 * 改第 index 条的备注。空（或全是空白）等于删掉备注（删字段，不存空串 —— 与 `setLineNote` 同口径）。
 */
export function setTrendNote(
  lines: readonly TrendLine[],
  index: number,
  note: string,
): TrendLine[] {
  if (index < 0 || index >= lines.length) return [...lines];
  const next = normalizeLineNote(note);
  return lines.map((l, i) => {
    if (i !== index) return l;
    if (!next) {
      const copy = { ...l };
      delete copy.note;
      return copy;
    }
    return { ...l, note: next };
  });
}

/**
 * 改第 index 条的**线型**（虚线 / 实线）。缺省即虚线：改回虚线就把字段删掉，
 * 改实线才落 `dashed: false` —— 存档只留「用户确实动过这一档」的信息。
 */
export function setTrendDashed(
  lines: readonly TrendLine[],
  index: number,
  dashed: boolean,
): TrendLine[] {
  if (index < 0 || index >= lines.length) return [...lines];
  return lines.map((l, i) => {
    if (i !== index) return l;
    if (!dashed) return { ...l, dashed: false };
    const copy = { ...l };
    delete copy.dashed;
    return copy;
  });
}

/** 主图内的像素矩形（裁剪与命中都用它，左/上含、右/下含）。 */
export interface PixelRect {
  left: number;
  top: number;
  right: number;
  bottom: number;
}

export interface PixelSegment {
  x1: number;
  y1: number;
  x2: number;
  y2: number;
}

function clipAxis(
  d: number,
  a: number,
  lo: number,
  hi: number,
): [number, number] | null {
  if (Math.abs(d) < EPSILON) return a < lo || a > hi ? null : [-Infinity, Infinity];
  let u0 = (lo - a) / d;
  let u1 = (hi - a) / d;
  if (u0 > u1) [u0, u1] = [u1, u0];
  return [u0, u1];
}

/**
 * 无限直线裁剪到矩形：返回矩形内可画的那一段（Liang–Barsky 的两轴参数区间求交）。
 * 两点重合（方向无意义）或整条线在矩形外时返回 null。
 *
 * 直线是「两点定一条线」的语义 —— 画出来的不是 A、B 之间的线段，而是向两端延伸、
 * 到绘图区边界裁掉的那一段（同花顺「直线」工具的口径）。
 */
export function clipLineToRect(
  ax: number,
  ay: number,
  bx: number,
  by: number,
  rect: PixelRect,
): PixelSegment | null {
  const dx = bx - ax;
  const dy = by - ay;
  if (Math.abs(dx) < EPSILON && Math.abs(dy) < EPSILON) return null;
  const xr = clipAxis(dx, ax, rect.left, rect.right);
  if (!xr) return null;
  const yr = clipAxis(dy, ay, rect.top, rect.bottom);
  if (!yr) return null;
  const t0 = Math.max(xr[0], yr[0]);
  const t1 = Math.min(xr[1], yr[1]);
  if (t0 > t1) return null;
  return { x1: ax + t0 * dx, y1: ay + t0 * dy, x2: ax + t1 * dx, y2: ay + t1 * dy };
}

/**
 * 点到**无限直线**的距离（像素空间）。两点重合时退化为到该点的距离 ——
 * 这条线画不出来（`clipLineToRect` 返回 null），但还应该能被右键删掉。
 */
export function distanceToLinePx(
  ax: number,
  ay: number,
  bx: number,
  by: number,
  px: number,
  py: number,
): number {
  const dx = bx - ax;
  const dy = by - ay;
  const len2 = dx * dx + dy * dy;
  if (len2 < EPSILON) return Math.hypot(px - ax, py - ay);
  return Math.abs(dy * (px - ax) - dx * (py - ay)) / Math.sqrt(len2);
}

/**
 * 点到**线段** ab 的最短距离（像素）。垂足落在线段外时取较近的端点 ——
 * 与 [distanceToLinePx] 的差别只在「延长段上算不算」：拖动判命中的线身必须是**画出来的那一段**。
 */
export function distanceToSegmentPx(
  ax: number,
  ay: number,
  bx: number,
  by: number,
  px: number,
  py: number,
): number {
  const vx = bx - ax;
  const vy = by - ay;
  const len2 = vx * vx + vy * vy;
  if (len2 < EPSILON) return Math.hypot(px - ax, py - ay);
  const t = Math.max(0, Math.min(1, ((px - ax) * vx + (py - ay) * vy) / len2));
  return Math.hypot(px - (ax + vx * t), py - (ay + vy * t));
}

export interface TrendHandle {
  index: number;
  end: TrendEnd;
  x: number;
  y: number;
}

export interface TrendHit {
  index: number;
  end: TrendEnd;
}

/** 容差内最近的一个端点把手，没有则 null。入参是**已经算好的像素坐标**（画布层才知道映射）。 */
export function nearestTrendHandle(
  handles: readonly TrendHandle[],
  x: number,
  y: number,
  tolerance = TREND_HANDLE_HIT_PX,
): TrendHit | null {
  let best: TrendHit | null = null;
  let bestDistance = tolerance;
  for (const h of handles) {
    const distance = Math.hypot(h.x - x, h.y - y);
    if (distance <= bestDistance) {
      bestDistance = distance;
      best = { index: h.index, end: h.end };
    }
  }
  return best;
}

/** 容差内最近的一条线身（到无限直线的距离），返回下标，没有则 -1。 */
export function nearestTrendBody(
  lines: readonly PixelSegment[],
  x: number,
  y: number,
  tolerance = TREND_BODY_HIT_PX,
): number {
  let best = -1;
  let bestDistance = tolerance;
  for (let i = 0; i < lines.length; i++) {
    const distance = distanceToLinePx(lines[i].x1, lines[i].y1, lines[i].x2, lines[i].y2, x, y);
    if (distance <= bestDistance) {
      bestDistance = distance;
      best = i;
    }
  }
  return best;
}

/**
 * 线身命中的是哪一条（按下整根平移的入口，2026-11-23 起）。
 *
 * 中点那枚圆点已删：它落在两锚点的像素中点，常常正好是屏幕中央，既压读数视线，
 * 又抢走「主图中央上下拖 = 调价格量程」的起手位。整根平移改由线身接手，
 * 于是选中后看得见的两个圆点只剩「改角度」一种含义。
 *
 * 判的是**到画出来那一段**的距离（先 [clipLineToRect] 再 [distanceToSegmentPx]）：
 * 两个锚点可能早已被平移到绘图区外，延到屏幕外的那截线并没有画出来，
 * 认了就是「按在空白里线却动了」。
 *
 * 带宽（[TREND_BODY_GRAB_PX]）比端点把手的命中半径宽：按住需要准头。
 * 但仍是一条窄带 —— 它与线同向、横切整个绘图区，再宽就是「拖量程顺手把线拖走」。
 * 调用方必须先判端点把手（[nearestTrendHandle]）：按下端点仍是改角度，
 * 而端点区域本来就落在这条带子里。
 *
 * 调用方**只对「已选中」那条用它起拖**（2026-11-25 用户「先选中才能编辑」）；
 * 未选中时同一个判据只负责「按在这条线上就选中它」，不进入拖动。
 *
 * 返回最近的那一条下标；没有则 -1（-1 意味着这一下归「拖画布」）。
 */
export function findTrendBodyGrab(
  segments: readonly PixelSegment[],
  rect: PixelRect,
  x: number,
  y: number,
  tolerance = TREND_BODY_GRAB_PX,
): number {
  if (![x, y, tolerance].every(Number.isFinite) || tolerance <= 0) return -1;
  let best = -1;
  let bestDistance = tolerance;
  for (let i = 0; i < segments.length; i++) {
    const s = segments[i];
    if (!s) continue;
    if (![s.x1, s.y1, s.x2, s.y2].every(Number.isFinite)) continue;
    const span = clipLineToRect(s.x1, s.y1, s.x2, s.y2, rect);
    if (!span) continue;
    const distance = distanceToSegmentPx(span.x1, span.y1, span.x2, span.y2, x, y);
    if (distance <= bestDistance) {
      bestDistance = distance;
      best = i;
    }
  }
  return best;
}
