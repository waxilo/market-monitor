/** 图表序列：与 App ui/chart/ChartSeries.kt 的 ChartModel.build 同一套规则。 */

import type { Bar, OpenInterestSeries } from './api';
import type { OpenInterestPoint } from './dialects';
import { formatCompact, formatLocaleNumber } from './format';
import {
  boll,
  bollAt,
  ema,
  emaNext,
  kdj,
  kdjNext,
  macd,
  macdNext,
  macdStateAt,
  rsi,
  rsiNext,
  rsiStateAt,
  sma,
  smaAt,
  type MacdState,
  type RsiState,
} from './indicators';
import { padded, rangeOf, type Range } from './chartMath';

/** 线条配色只给语义角色，具体颜色由绘制层解析。
 *  PRIMARY~UNDENARY 是十一个老色位：MA 取 `[0,1,2,3,4,8,9,10]`（8 色，见 `MA_ROLES`），
 *  BOLL 三条统一取 `[7]`（OCTONARY 的中性灰蓝，不属于 MA / EMA 任何一族的色位）；
 *  `EMA1~EMA8` 是 EMA 一族自己的八个色位（`[11..18]`，见 `EMA_ROLES`）——
 *  MA 与 EMA 各自八条、各占各的色位，同时画满也不会撞色。 */
export type LineRole =
  | 'PRIMARY'
  | 'SECONDARY'
  | 'TERTIARY'
  | 'ACCENT'
  | 'QUATERNARY'
  | 'QUINARY'
  | 'SENARY'
  | 'OCTONARY'
  | 'NONARY'
  | 'DENARY'
  | 'UNDENARY'
  | 'EMA1'
  | 'EMA2'
  | 'EMA3'
  | 'EMA4'
  | 'EMA5'
  | 'EMA6'
  | 'EMA7'
  | 'EMA8'
  | 'UP'
  | 'DOWN'
  | 'LABEL';

export interface ChartLine {
  label: string;
  role: LineRole;
  values: number[];
}

export interface ReadoutSegment {
  text: string;
  role: LineRole;
}

/** 可选副图：空数组本身就是「不显示」，用枚举值表达「无」会和「支持多选」互相打架。 */
export const SUB_PANE_KINDS = ['VOLUME', 'MACD', 'RSI', 'KDJ', 'OI'] as const;
export type SubPaneKind = (typeof SUB_PANE_KINDS)[number];

export const SUB_PANE_LABEL: Record<SubPaneKind, string> = {
  VOLUME: '成交量',
  MACD: 'MACD',
  RSI: 'RSI',
  KDJ: 'KDJ',
  OI: '持仓量',
};

/**
 * 均线族：MA（简单均线）与 EMA（指数均线）。
 *
 * 两族**结构完全对称** —— 各有自己的目录（取哪几档）、色板（八槽）与显隐开关，
 * 指标栏上各只占一枚 chip。所以凡是「一族」的代码都按 [MaKind] 泛化，不写两遍。
 */
export const MA_KINDS = ['MA', 'EMA'] as const;
export type MaKind = (typeof MA_KINDS)[number];

/** 界面短名：指标栏 chip 与读数带都拿它当前缀。 */
export const MA_KIND_LABEL: Record<MaKind, string> = { MA: 'MA', EMA: 'EMA' };

/** 面板里的全称（说明这两枚 chip 分别是什么）。 */
export const MA_KIND_NAME: Record<MaKind, string> = { MA: '简单均线', EMA: '指数均线' };

/** 内置档位 —— MA 是老的五档，EMA 取最常用的三条（面板「恢复默认」与坏值回落的目录）。 */
export const MA_CHOICES: number[] = [5, 10, 20, 30, 60];
export const EMA_CHOICES: number[] = [12, 26, 50];

/** 每族的出厂目录（「恢复默认」一键回到这里）。 */
export const DEFAULT_CATALOGS: Record<MaKind, number[]> = {
  MA: MA_CHOICES,
  EMA: EMA_CHOICES,
};

/** 均线期数的合法区间与**每族**条数上限（上限 = 该族色板给它的 8 个色位）。 */
export const MA_MIN = 1;
export const MA_MAX = 1000;
export const MA_LIMIT = 8;

/**
 * 十九色位对应的十六进制色值，与 App `ui/theme/Color.kt` 的 `ChartLineColors` 同源。
 * 绘制层按角色取色，配置面板直接拿它画色点/色板。
 */
export const LINE_COLORS = [
  // 0~10：老色位（MA 八位 + BOLL 一位）
  '#5C8AC6',
  '#F09A3E',
  '#E8C547',
  '#9D6FC0',
  '#5FBDB2',
  '#C9825E',
  '#D98CA6',
  '#9AA3AE',
  '#6FBF73',
  '#E0716B',
  '#B487E0',
  // 11~18：EMA 一族自己的八位（与上面十个刻意拉开色相，两族同屏也能一眼分开）
  '#2E9FC4',
  '#E6B84C',
  '#7FC77A',
  '#C0669B',
  '#59B7C9',
  '#A55F5F',
  '#8C8FD6',
  '#D3A17A',
];

/**
 * MA 一族可用的色位（8 个），与 BOLL 的 OCTONARY 不重叠。
 * 顺序即配置面板里色板的顺序，槽位号 0~7 就存在偏好里 —— 期数 → 槽位，
 * 因此拖动排序、增删别的均线都不会改已有均线的颜色。
 */
export const MA_ROLES: LineRole[] = [
  'PRIMARY',
  'SECONDARY',
  'TERTIARY',
  'ACCENT',
  'QUATERNARY',
  'NONARY',
  'DENARY',
  'UNDENARY',
];

/** EMA 一族的八色位（`LINE_COLORS` 的 11~18），与 MA / BOLL 都不撞色。 */
export const EMA_ROLES: LineRole[] = [
  'EMA1',
  'EMA2',
  'EMA3',
  'EMA4',
  'EMA5',
  'EMA6',
  'EMA7',
  'EMA8',
];

/** 族 → 该族的色位表（槽位号就是数组下标）。 */
const FAMILY_ROLES: Record<MaKind, LineRole[]> = { MA: MA_ROLES, EMA: EMA_ROLES };

/** 每族的色槽数量（= 色板长度 = `MA_LIMIT`）。 */
export const MA_SLOT_COUNT = MA_ROLES.length;

/** 调色板顺序：下标与 `LINE_COLORS` 一一对应（UP / DOWN / LABEL 不在其中）。 */
const PALETTE_ROLES: LineRole[] = [
  'PRIMARY',
  'SECONDARY',
  'TERTIARY',
  'ACCENT',
  'QUATERNARY',
  'QUINARY',
  'SENARY',
  'OCTONARY',
  'NONARY',
  'DENARY',
  'UNDENARY',
  ...EMA_ROLES,
];

/** 角色 → 调色板下标。 */
const ROLE_COLOR_INDEX = new Map<LineRole, number>(PALETTE_ROLES.map((role, i) => [role, i]));

/** 角色 → 十六进制色值；UP / DOWN / LABEL 这类语义色给 null（由绘制层按主题解析）。 */
export function roleColorHex(role: LineRole): string | null {
  const index = ROLE_COLOR_INDEX.get(role);
  return index == null ? null : (LINE_COLORS[index] ?? null);
}

/** 某族色槽 → 实际线色（配置面板的色点与色板用）。 */
export function maSlotColors(kind: MaKind): string[] {
  return FAMILY_ROLES[kind].map((role) => roleColorHex(role) ?? LINE_COLORS[0]);
}

/** 期数 → 颜色槽位。偏好里就存这个映射（`{5:0,10:1}`）。 */
export type MaColors = Record<number, number>;

/** 某族的色槽 → 线条角色；越界钳到 0（正常值已由 `normalizeMaColors` 校验过）。 */
export function maRoleForSlot(kind: MaKind, slot: number): LineRole {
  const roles = FAMILY_ROLES[kind];
  const i = Number.isInteger(slot) ? Math.max(0, Math.min(roles.length - 1, slot)) : 0;
  return roles[i] ?? roles[0];
}

export interface SubPaneData {
  kind: SubPaneKind;
  title: string;
  lines: ChartLine[];
  bars?: number[];
  /** 柱状指标（VOL）从 0 起画。 */
  fromZero?: boolean;
  fixedRange?: Range;
  readoutAt: (index: number, decimals: number) => ReadoutSegment[];
}

export interface ChartSeries {
  candles: Bar[];
  overlayLines: ChartLine[];
  subPanes: SubPaneData[];
}

export const MACD_PARAMS: [number, number, number] = [12, 26, 9];
export const RSI_PERIOD = 14;
/** 布林带默认参数，与 App Indicators.BOLL_PERIOD / BOLL_MULTIPLIER 同值。 */
export const BOLL_PERIOD = 20;
export const BOLL_MULTIPLIER = 2;

function localeNumber(value: number | undefined, decimals: number): string {
  return formatLocaleNumber(value, decimals);
}

/**
 * 持仓量对齐：每根 K 线取「时间 ≤ 它开盘时间」的最新一个点（前向填充）—— 持仓量的原生
 * 周期通常比图周期粗（5m 对 15m）或点数覆盖不满整屏，前向填充让两种情形都成立。
 * 早于第一个点的 K 线给 NaN（线从有数据的地方才开始画）；`baseCoin` 时按该根收盘价折美元。
 */
export function alignOpenInterest(
  candles: readonly Bar[],
  points: readonly OpenInterestPoint[],
  baseCoin = false,
): number[] {
  const values = new Array<number>(candles.length).fill(NaN);
  let j = 0;
  let current = NaN;
  for (let i = 0; i < candles.length; i++) {
    const t = candles[i].timestamp;
    while (j < points.length && points[j].time <= t) {
      current = points[j].value;
      j++;
    }
    if (!Number.isNaN(current)) values[i] = baseCoin ? current * candles[i].close : current;
  }
  return values;
}

/** 副图的计算结果（数值数组与递推状态），装配成带 `readoutAt` 闭包的 `SubPaneData` 由 assembleSubPane 完成。 */
interface PaneCompute {
  kind: SubPaneKind;
  lines: ChartLine[];
  bars?: number[];
  fromZero?: boolean;
  fixedRange?: Range;
  title: string;
  macdState?: MacdState | null;
  rsiState?: RsiState | null;
}

/** 二分找最后一个 `time <= t` 的点值（找不到返回 NaN），供 OI 末根增量取值。 */
function oiPointValueAt(points: readonly OpenInterestPoint[], t: number): number {
  let lo = 0;
  let hi = points.length - 1;
  let found = -1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    if (points[mid].time <= t) {
      found = mid;
      lo = mid + 1;
    } else {
      hi = mid - 1;
    }
  }
  return found >= 0 ? points[found].value : NaN;
}

function assembleSubPane(candles: Bar[], cp: PaneCompute): SubPaneData {
  const { kind, lines, bars, title } = cp;
  switch (kind) {
    case 'VOLUME':
      return {
        kind,
        title,
        lines: [],
        bars,
        fromZero: true,
        readoutAt: (i) => [
          { text: `成交量: ${formatCompact(candles[i]?.volume)}`, role: 'LABEL' },
        ],
      };
    case 'MACD': {
      const dif = lines[0].values;
      const signal = lines[1].values;
      const hist = bars ?? [];
      return {
        kind,
        title,
        lines,
        bars,
        readoutAt: (i, decimals) => {
          const h = hist[i];
          return [
            { text: title, role: 'LABEL' },
            { text: `DIF: ${localeNumber(dif[i], decimals)}`, role: 'PRIMARY' },
            { text: `DEA: ${localeNumber(signal[i], decimals)}`, role: 'SECONDARY' },
            {
              text: `MACD: ${localeNumber(h, decimals)}`,
              role: h !== undefined && !Number.isNaN(h) && h < 0 ? 'DOWN' : 'UP',
            },
          ];
        },
      };
    }
    case 'RSI': {
      const values = lines[0].values;
      return {
        kind,
        title,
        lines,
        fixedRange: cp.fixedRange,
        readoutAt: (i) => [
          { text: `RSI(${RSI_PERIOD})`, role: 'LABEL' },
          { text: `RSI: ${localeNumber(values[i], 2)}`, role: 'PRIMARY' },
        ],
      };
    }
    case 'KDJ': {
      const kVals = lines[0].values;
      const dVals = lines[1].values;
      const jVals = lines[2].values;
      return {
        kind,
        title,
        lines,
        readoutAt: (i) => [
          { text: 'KDJ(9,3,3)', role: 'LABEL' },
          { text: `K: ${localeNumber(kVals[i], 2)}`, role: 'PRIMARY' },
          { text: `D: ${localeNumber(dVals[i], 2)}`, role: 'SECONDARY' },
          { text: `J: ${localeNumber(jVals[i], 2)}`, role: 'TERTIARY' },
        ],
      };
    }
    case 'OI': {
      const values = lines[0].values;
      return {
        kind,
        title,
        lines,
        readoutAt: (i) => [{ text: `持仓量: ${formatCompact(values[i])}`, role: 'PRIMARY' }],
      };
    }
  }
}

function computeSubPaneFull(
  candles: Bar[],
  closes: number[],
  kind: SubPaneKind,
  oi: OpenInterestSeries | null,
): PaneCompute | null {
  switch (kind) {
    case 'VOLUME':
      return {
        kind,
        title: '成交量',
        lines: [],
        bars: candles.map((c) => c.volume),
        fromZero: true,
      };
    case 'MACD': {
      const [fast, slow, signalPeriod] = MACD_PARAMS;
      const m = macd(closes, fast, slow, signalPeriod);
      return {
        kind,
        title: `MACD(${fast},${slow},${signalPeriod})`,
        lines: [
          { label: 'DIF', role: 'PRIMARY', values: m.dif },
          { label: 'DEA', role: 'SECONDARY', values: m.signal },
        ],
        bars: m.histogram,
        // 缓存的是「第 n-2 根处的递推状态」：末根（n-1）每次被替换时都由它推一根得出，
        // 而第 n-2 根本身在末根更新中不变 ⇒ 整场实时推送该状态恒定，无需随 tick 滚动。
        macdState: macdStateAt(closes, fast, slow, signalPeriod, closes.length - 2),
      };
    }
    case 'RSI':
      return {
        kind,
        title: `RSI(${RSI_PERIOD})`,
        lines: [{ label: 'RSI', role: 'PRIMARY', values: rsi(closes, RSI_PERIOD) }],
        fixedRange: { low: 0, high: 100 },
        rsiState: rsiStateAt(closes, RSI_PERIOD, closes.length - 2),
      };
    case 'KDJ': {
      const high = candles.map((c) => c.high);
      const low = candles.map((c) => c.low);
      const k = kdj(high, low, closes);
      return {
        kind,
        title: 'KDJ(9,3,3)',
        lines: [
          { label: 'K', role: 'PRIMARY', values: k.k },
          { label: 'D', role: 'SECONDARY', values: k.d },
          { label: 'J', role: 'TERTIARY', values: k.j },
        ],
      };
    }
    case 'OI': {
      if (oi == null || oi.points.length === 0) return null;
      const values = alignOpenInterest(candles, oi.points, oi.baseCoin);
      return {
        kind,
        title: '持仓量',
        lines: [{ label: '持仓量', role: 'PRIMARY', values }],
      };
    }
  }
}

/**
 * 末根增量路径：调用方保证只有 `candles[n-1]` 变化（0..n-2 根 Bar 引用未变）。
 * 历史下标的指标值严格不变 ⇒ 数组 `slice()` 复用前缀、只重算 `n-1` 一项并返回新的数组引用。
 */
/**
 * 流式缓冲复用约定：`values` / `bars` 底层数值数组由 builder 持有并**原地只写 `last` 一项**
 * （数组拷贝 20 条 × 3 万根实测就要 ~2.3ms，原地写 20 个槽位是微秒级）；外层 `ChartLine` / `SubPaneData`
 * 与返回的 `ChartSeries` 仍每次新建，保证 `readoutAt` 闭包绑定最新 `candles`。下游（画布/mainRange）
 * 每帧现读数值，不按 `values` 引用做 memo。
 */
function computeSubPaneTail(
  prev: PaneCompute,
  candles: Bar[],
  closes: number[],
  oi: OpenInterestSeries | null,
): PaneCompute {
  const n = candles.length;
  const last = n - 1;
  switch (prev.kind) {
    case 'VOLUME':
      if (prev.bars) prev.bars[last] = candles[last].volume;
      return { ...prev };
    case 'MACD': {
      if (!prev.macdState || n < 3) return computeSubPaneFull(candles, closes, prev.kind, oi)!;
      const [fast, slow, signalPeriod] = MACD_PARAMS;
      const r = macdNext(prev.macdState, closes[last], fast, slow, signalPeriod);
      prev.lines[0].values[last] = r.dif;
      prev.lines[1].values[last] = r.signal;
      if (prev.bars) prev.bars[last] = r.histogram;
      return {
        ...prev,
        lines: [
          { ...prev.lines[0] },
          { ...prev.lines[1] },
        ],
      };
    }
    case 'RSI': {
      if (!prev.rsiState || n < 2) return computeSubPaneFull(candles, closes, prev.kind, oi)!;
      const r = rsiNext(prev.rsiState, closes[last - 1], closes[last], RSI_PERIOD);
      prev.lines[0].values[last] = r.value;
      return { ...prev, lines: [{ ...prev.lines[0] }] };
    }
    case 'KDJ': {
      const prevK = prev.lines[0].values[last - 1];
      const prevD = prev.lines[1].values[last - 1];
      if (!Number.isFinite(prevK) || !Number.isFinite(prevD)) {
        return computeSubPaneFull(candles, closes, prev.kind, oi)!;
      }
      const kj = kdjNext(prevK, prevD, candles, last);
      prev.lines[0].values[last] = kj.k;
      prev.lines[1].values[last] = kj.d;
      prev.lines[2].values[last] = kj.j;
      return {
        ...prev,
        lines: [{ ...prev.lines[0] }, { ...prev.lines[1] }, { ...prev.lines[2] }],
      };
    }
    case 'OI': {
      const raw = oi && oi.points.length > 0 ? oiPointValueAt(oi.points, candles[last].timestamp) : NaN;
      prev.lines[0].values[last] =
        Number.isNaN(raw) ? NaN : oi?.baseCoin ? raw * candles[last].close : raw;
      return { ...prev, lines: [{ ...prev.lines[0] }] };
    }
  }
}

/** 一族均线这一刻画什么：哪些期数、各自什么线色（「藏起来」已由调用方折算成空目录）。 */
export interface MaFamilySpec {
  kind: MaKind;
  periods: number[];
  colors: MaColors;
}

type OverlayMeta =
  | { kind: 'MA'; period: number }
  | { kind: 'EMA'; period: number }
  | { kind: 'BOLL'; track: 'UP' | 'MB' | 'DN' };

function buildOverlayFull(
  closes: number[],
  families: MaFamilySpec[],
  showBoll: boolean,
): { lines: ChartLine[]; meta: OverlayMeta[] } {
  const lines: ChartLine[] = [];
  const meta: OverlayMeta[] = [];
  // 族的顺序固定按 MA_KINDS（MA 在前、EMA 在后）：读数带的分行次序因此与「点了哪个 chip」无关
  for (const kind of MA_KINDS) {
    const family = families.find((f) => f.kind === kind);
    if (!family) continue;
    const compute = kind === 'EMA' ? ema : sma;
    [...family.periods]
      .sort((a, b) => a - b)
      // 颜色跟**期数**走（`colors` 里存的就是期数 → 槽位）；
      // 缺映射时按升序序号兜底，保证直接调用 buildSeries 也不会画成同色。
      .forEach((period, i) => {
        lines.push({
          label: `${MA_KIND_LABEL[kind]}${period}`,
          role: maRoleForSlot(kind, family.colors[period] ?? i),
          values: compute(closes, period),
        });
        meta.push({ kind, period });
      });
  }
  const bollData = showBoll ? boll(closes, BOLL_PERIOD, BOLL_MULTIPLIER) : null;
  if (bollData) {
    // 三条都要画：只加上下轨的话中轨（SMA）就没了。
    // 三线同色：BOLL 读作「一条通道」，不像 MA 那样按线分色；OCTONARY 是 MA / EMA 都不用的中性色。
    // 顺序即读数带里的显示顺序：上、中、下（2026-11-15 用户指定）。
    lines.push(
      { label: 'BOLL.UP', role: 'OCTONARY', values: bollData.upper },
      { label: 'BOLL.MB', role: 'OCTONARY', values: bollData.middle },
      { label: 'BOLL.DN', role: 'OCTONARY', values: bollData.lower },
    );
    meta.push({ kind: 'BOLL', track: 'UP' }, { kind: 'BOLL', track: 'MB' }, { kind: 'BOLL', track: 'DN' });
  }
  return { lines, meta };
}

/** 末根增量重算叠线：只动每条的 `n-1` 一项，0..n-2 直接沿用上一帧值。 */
function buildOverlayTail(prevLines: ChartLine[], meta: OverlayMeta[], closes: number[]): ChartLine[] {
  const n = closes.length;
  const last = n - 1;
  let bollTrack: { middle: number; upper: number; lower: number } | null = null;
  return prevLines.map((line, idx) => {
    const m = meta[idx];
    const values = line.values;
    if (m.kind === 'MA') {
      values[last] = smaAt(closes, last, m.period);
    } else if (m.kind === 'EMA') {
      const prevVal = values[last - 1];
      values[last] = Number.isFinite(prevVal) ? emaNext(prevVal, closes[last], m.period) : ema(closes, m.period)[last];
    } else {
      if (!bollTrack) bollTrack = bollAt(closes, last, BOLL_PERIOD, BOLL_MULTIPLIER);
      values[last] = m.track === 'UP' ? bollTrack.upper : m.track === 'MB' ? bollTrack.middle : bollTrack.lower;
    }
    return { ...line };
  });
}

function buildSeriesFull(
  candles: Bar[],
  families: MaFamilySpec[],
  showBoll: boolean,
  kinds: SubPaneKind[],
  oi: OpenInterestSeries | null,
): { series: ChartSeries; closes: number[]; overlayMeta: OverlayMeta[]; paneComputes: PaneCompute[] } {
  const closes = candles.map((c) => c.close);
  const { lines, meta } = buildOverlayFull(closes, families, showBoll);
  const paneComputes: PaneCompute[] = [];
  const subPanes: SubPaneData[] = [];
  for (const k of SUB_PANE_KINDS) {
    if (!kinds.includes(k)) continue;
    const cp = computeSubPaneFull(candles, closes, k, oi);
    if (!cp) continue;
    paneComputes.push(cp);
    subPanes.push(assembleSubPane(candles, cp));
  }
  return { series: { candles, overlayLines: lines, subPanes }, closes, overlayMeta: meta, paneComputes };
}

export function buildSeries(
  candles: Bar[],
  families: MaFamilySpec[],
  showBoll: boolean,
  kinds: SubPaneKind[],
  oi: OpenInterestSeries | null = null,
): ChartSeries {
  return buildSeriesFull(candles, families, showBoll, kinds, oi).series;
}

export interface SeriesBuilder {
  build: (
    candles: Bar[],
    families: MaFamilySpec[],
    showBoll: boolean,
    kinds: SubPaneKind[],
    oi?: OpenInterestSeries | null,
  ) => ChartSeries;
}

/**
 * 带实例级缓存的序列构建器（`KlineCanvas` 每个挂载实例持一个，避免多实例串缓存）。
 *
 * 实时 WS/轮询更新每 ~250ms 换一次末根 Bar（`ChartView.applyLive` 的 `prev.slice(0,-1)` 保留前缀引用）：
 * 纯 `useMemo` 会因此对整段历史全量重算 MA/EMA/BOLL/MACD/RSI/KDJ（n=1 万实测 ~3ms，翻页攒到几万根后 ~15ms），
 * 落在缩放帧里就是一次肉眼可见的卡顿。命中「仅末根变化」时走 `buildOverlayTail` / `computeSubPaneTail`
 * 只算最后一根，耗时降到 O(指标数)；其余（prepend、增删周期、参数变）自动回全量。
 */
export function createSeriesBuilder(): SeriesBuilder {
  let cache: {
    candles: Bar[];
    closes: number[];
    families: MaFamilySpec[];
    showBoll: boolean;
    kinds: SubPaneKind[];
    oi: OpenInterestSeries | null;
    result: ChartSeries;
    overlayMeta: OverlayMeta[];
    paneComputes: PaneCompute[];
  } | null = null;

  const onlyLastBarChanged = (next: Bar[], prev: Bar[]): boolean => {
    if (next.length !== prev.length || next.length < 2) return false;
    for (let i = 0; i < next.length - 1; i++) {
      if (next[i] !== prev[i]) return false;
    }
    return next[next.length - 1] !== prev[prev.length - 1];
  };

  return {
    build(candles, families, showBoll, kinds, oi = null) {
      if (
        cache &&
        cache.families === families &&
        cache.showBoll === showBoll &&
        cache.kinds === kinds &&
        cache.oi === oi &&
        onlyLastBarChanged(candles, cache.candles)
      ) {
        const n = candles.length;
        const closes = cache.closes;
        closes[n - 1] = candles[n - 1].close;
        const overlayLines = buildOverlayTail(cache.result.overlayLines, cache.overlayMeta, closes);
        const paneComputes = cache.paneComputes.map((cp) => computeSubPaneTail(cp, candles, closes, oi));
        const subPanes = paneComputes.map((cp) => assembleSubPane(candles, cp));
        const result: ChartSeries = { candles, overlayLines, subPanes };
        cache = { candles, closes, families, showBoll, kinds, oi, result, overlayMeta: cache.overlayMeta, paneComputes };
        return result;
      }
      const full = buildSeriesFull(candles, families, showBoll, kinds, oi);
      cache = {
        candles,
        closes: full.closes,
        families,
        showBoll,
        kinds,
        oi,
        result: full.series,
        overlayMeta: full.overlayMeta,
        paneComputes: full.paneComputes,
      };
      return full.series;
    },
  };
}

/**
 * 主图叠加线按「指标族」拆行：MA 一族一行、EMA 一族一行、BOLL 一族一行。
 *
 * 八条数值挤一行会右端溢出（画布不换行，超出的直接看不见），
 * 族内仍然一行到底 —— 与 App 读数带的 partition 规则同一套。
 */
export function overlayFamilies(series: ChartSeries): ChartLine[][] {
  const ma = series.overlayLines.filter((line) => !line.label.startsWith('BOLL') && !line.label.startsWith('EMA'));
  const ema = series.overlayLines.filter((line) => line.label.startsWith('EMA'));
  const bollLines = series.overlayLines.filter((line) => line.label.startsWith('BOLL'));
  return [ma, ema, bollLines].filter((family) => family.length > 0);
}

/**
 * 可见窗口内 K 线影线（low/high 两列）的极值，与 [rangeOf] 同语义但**按下标直扫**、
 * 零分配。旧写法 `candles.map(c => c.low)` 每帧对**整个序列**分配两个数组 ——
 * mainRange 在 draw 里逐帧被调，loadMore 攒到几万根后每帧白扔几毫秒，
 * 缩放长尾动画期间就是掉帧（2026-12-08 基准 `.workbuddy/tmp/2026-12-08-zoom/
 * verify-draw-perf.mjs`：n=5 万时 2.28ms/帧 → 修复后 <0.01ms）。
 */
export function candleRange(candles: Bar[], from: number, to: number): Range | null {
  const start = Math.max(0, Math.min(from, candles.length));
  const end = Math.min(to, candles.length - 1);
  if (start > end) return null;
  let low = NaN;
  let high = NaN;
  for (let i = start; i <= end; i++) {
    const c = candles[i];
    if (!Number.isFinite(c.low) || !Number.isFinite(c.high)) continue;
    if (Number.isNaN(low) || c.low < low) low = c.low;
    if (Number.isNaN(high) || c.high > high) high = c.high;
  }
  return Number.isNaN(low) ? null : { low, high };
}

/** 主图纵向范围：影线 + 可见的叠加线，否则均线会顶穿画布。 */
export function mainRange(series: ChartSeries, start: number, end: number): Range {
  const wick = candleRange(series.candles, start, end);
  const top = candleRange(series.candles, start, end);
  const parts: Range[] = [];
  if (wick && top) parts.push({ low: wick.low, high: top.high });
  for (const line of series.overlayLines) {
    const r = rangeOf(line.values, start, end);
    if (r) parts.push(r);
  }
  if (parts.length === 0) return { low: 0, high: 1 };
  return padded({
    low: Math.min(...parts.map((p) => p.low)),
    high: Math.max(...parts.map((p) => p.high)),
  });
}

/** 单块副图的纵向范围：固定刻度优先，其余按可见窗口取值，各算各的。 */
export function subRange(pane: SubPaneData, start: number, end: number): Range {
  if (pane.fixedRange) return pane.fixedRange;
  const parts: Range[] = [];
  if (pane.bars) {
    const r = rangeOf(pane.bars, start, end);
    if (r) parts.push(r);
  }
  for (const line of pane.lines) {
    const r = rangeOf(line.values, start, end);
    if (r) parts.push(r);
  }
  if (parts.length === 0) return { low: 0, high: 1 };
  const low = pane.fromZero ? 0 : Math.min(...parts.map((p) => p.low));
  const high = Math.max(...parts.map((p) => p.high));
  if (low >= high) return { low, high: high + 1 };
  return padded({ low, high }, pane.fromZero ? 0 : 0.08);
}

/** 日内周期显示到时分，日线及以上显示日期。 */
export function formatCandleTime(epochMs: number, intervalMinutes: number): string {
  const d = new Date(epochMs);
  const p2 = (n: number) => String(n).padStart(2, '0');
  const date = `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())}`;
  if (intervalMinutes >= 1440) return date;
  return `${p2(d.getMonth() + 1)}-${p2(d.getDate())} ${p2(d.getHours())}:${p2(d.getMinutes())}`;
}
