/**
 * 图表**纵向**几何：唯一出处。
 *
 * 高度分配曾经分叉成两份（常量在组件里、公式在组件里手写），结果漏掉「副图也占高度」
 * 这一项。所以这里把「参与分配的常量」和「分配函数」放在一起，由 `chartHeights` 统一出口。
 *
 * 与 App `ui/chart/KlineChart.kt` 的 ChartGeo 对齐（dp → px），但**高度分配规则桌面端不同**：
 * App 在手机上靠页面滚动；桌面端窗口高度固定、滚动条又被 `.chart-scroll` 隐掉了，
 * 所以「主图吃掉剩余空间」：有副图时让位给副图，没副图时自己吃满 —— 详见 `chartHeights` 的注释。
 */

/**
 * 右端价签的贴边留白。
 *
 * ❗**右轴不再单独占一列**（2026-11-21 用户：「右侧不再空出一块放价格签，将图表填充过来，
 * 价格签是悬浮在图表上」）：绘图宽 = 画布宽，价签整块浮在图表右边缘之上（`KlineCanvas.drawBadge`），
 * 线一直画到画布最右、由压在上面的牌子盖住末端。历史：`AXIS_W = 58` 那一列曾在 `plotW` 里扣掉。
 */
export const AXIS_GUTTER = 2;
/** 底部时间刻度带高度。 */
export const TIME_AXIS_H = 18;
/** 悬浮读数（画在主图左上角、叠在蜡烛之上）的每行行高（字号 11px 后从 12 提到 14）。 */
export const READOUT_LINE = 14;
/** 悬浮读数的上下内边距合计。 */
export const READOUT_PAD = 6;
/** 每块副图的总高（含它自己的读数行）。 */
/**
 * 副图单块高度的**首帧回退值**（容器还没量到尺寸时给一个稳定值），
 * 正常运行时副图高度走 `paneHeight` 的自适应公式 —— 这个数不再是版面常量。
 */
const PANE_H_FALLBACK = 110;

/**
 * 副图单块高度（含读数行）：**按可视区自适应**（2026-12-05 皮肤级改造）。
 *
 * 曾经是常量 `SUB_PANE_H = 110`：大屏上三块副图加起来才 330px，主图吃掉一整屏的
 * 三分之二，副图扁成一长条；小屏上又把主图挤到下限。改为 `clamp(90, availH×16%, 150)`
 * —— 大屏副图跟着长个、小屏保住 90px 下限，主图仍吃剩余空间（分配规则不变）。
 */
export function paneHeight(availH: number): number {
  if (availH <= 0) return PANE_H_FALLBACK;
  return Math.round(Math.min(150, Math.max(90, availH * 0.16)));
}
/** 副图读数行高度（与 `SUB_PANE_H` 的差就是真正画指标的高度）。 */
export const SUB_READOUT_H = 16;
/** 主图高度下限：再矮就数不清 K 线了。 */
export const MAIN_MIN = 240;

export interface ChartHeights {
  /** 主图顶端 = 画布顶端：读数悬浮在图上，不再单独占一条带。 */
  mainTop: number;
  mainH: number;
  mainBottom: number;
  /** 每块副图的实际高度（含读数行）：自适应值，`k × paneH` 定出每块的顶部。 */
  paneH: number;
  /** 主图以下的副图区总高（`paneCount × paneH`）。 */
  subPanesH: number;
  /** 画布总高（写进 canvas 的 style.height）。 */
  totalH: number;
  /** 总高超出可视区的像素数；0 = 刚好放下。 */
  overflow: number;
}

/**
 * 把可视区高度分给 主图 / 副图 / 时间轴。**读数不参与分配**：它悬浮在主图左上角，
 * 不占版面，主图因此从画布顶端开始画。
 *
 * 分配规则：**主图吃掉所有剩余空间**（只保留下限 `MAIN_MIN`），副图区每块
 * `paneHeight(availH)` 自适应。曾经的规则是主图在 [`MAIN_MIN`, 420] 内收放，两个坑：
 *
 *   ① 上限在没有副图时也生效 ⇒ 默认窗口（可视 652）画布只有 456px，图表区底下
 *      空掉 196px（大窗口空 376px）—— 「没选指标时主图不吃满」。
 *   ② 公式漏减副图占的高度 ⇒ 主图先吃满 420，副图再往下叠，选三块时总高 786px
 *      而可视区只有 652px，第三块整块落在滚动区外；偏偏 `.chart-scroll` 的滚动条
 *      是被刻意隐藏的，用户看到的就是「选了三个只显示两个」。
 *
 * 现在的式子对两种情形都给同一个答案：总高 == 可视区（填满，不滚动），只有
 * 「主图已到下限、副图仍放不下」时才如实溢出（溢出量见 `overflow`，界面靠滚动看）。
 *
 * `availH <= 0` 表示还没量到容器（首帧），按主图下限给一个稳定值。
 */
/**
 * 详情悬浮窗（K 线读数底板）的**落位规则**——唯一出处。
 *
 * 悬浮窗只在**按住 Tab** 时出现（2026-12-08 改版，判据见 `readoutSource`）：
 * 悬停在真实蜡烛列上读对应根、否则读最新 K。两条路共用同一套「右上为默认、贴边翻转、
 * 最后夹回绘图区」的手法，抽在这里免得长成两份。
 *
 * - 默认落在锚点（指针 / 最新 K）**右上**：右 14 / 上 ~10px；
 * - 快出右缘整体翻到锚点左侧，快出顶缘翻到下方；
 * - 最后整体夹回绘图区：不出画布、也不把锚点压在牌子底下。
 *
 * 锚点本身越出绘图区（比如最新 K 被平移出可视区，2026-12-05 用户拍板「贴右缘显示」）
 * 也不拒绝展示：翻转与夹回自然会把它钉在边界内侧。`top`/`bottom` 由调用方给
 * （悬停路给主图顶到副图区底，保证竖线读数不脱窗）。
 */
export function placeReadoutPlate(
  anchorX: number,
  anchorY: number,
  plateW: number,
  plateH: number,
  bounds: { plotW: number; top: number; bottom: number },
): { x: number; y: number } {
  const GAP = 14;
  const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v));
  let x = anchorX + GAP;
  let y = anchorY - plateH - GAP * 0.7;
  if (x + plateW > bounds.plotW - 2) x = anchorX - GAP - plateW; // 右缘翻左
  if (y < bounds.top + 2) y = anchorY + GAP * 0.7; // 顶缘翻下
  x = clamp(x, 2, Math.max(2, bounds.plotW - plateW - 2));
  y = clamp(y, bounds.top + 2, Math.max(bounds.top + 2, bounds.bottom - plateH - 2));
  return { x, y };
}

/**
 * 主图详情牌**显示哪一根**的唯一判据（2026-12-08 用户改版）。
 *
 * 此前（2026-12-05）两个入口并行：悬停即显示对应根、按住 Tab 反而强制最新 K。
 * 现在 **Tab 成了总闸**：不按 Tab 一律不显示；按住 Tab 时悬停在哪根真实蜡烛列上
 * 就读哪根，没悬停（含悬停在右侧留白 / 未来槽——那里没有开高低收）读最新 K。
 *
 * 返回值是**信息来源**而不是下标：悬停源的锚点跟着指针走（x 取指针所在列、
 * y 取指针位置），最新 K 源的锚点钉在末根槽位与最新价上 —— 两者落位不同，
 * 调用方各画各的锚。`null` = 不显示（Tab 没按 / 序列还是空的）。
 *
 * `rs..re` 是可视槽位范围（与悬停竖线的展示范围同口径）：悬停列被平移出可视区
 * 时不算「悬停」，退回最新 K。
 */
export type ReadoutSource = 'hover' | 'latest';

export function readoutSource(
  tabHeld: boolean,
  cross: { index: number; onBar: boolean } | null,
  rs: number,
  re: number,
  n: number,
): ReadoutSource | null {
  if (!tabHeld || n <= 0) return null;
  if (cross && cross.onBar && cross.index >= rs && cross.index <= re) return 'hover';
  return 'latest';
}

export function chartHeights(availH: number, subPaneCount: number): ChartHeights {
  const paneH = paneHeight(availH);
  const subPanesH = subPaneCount * paneH;
  const mainH = availH > 0 ? Math.max(MAIN_MIN, availH - subPanesH - TIME_AXIS_H) : MAIN_MIN;
  const mainTop = 0;
  const mainBottom = mainTop + mainH;
  const totalH = mainBottom + subPanesH + TIME_AXIS_H;
  return {
    mainTop,
    mainH,
    mainBottom,
    paneH,
    subPanesH,
    totalH,
    overflow: availH > 0 ? Math.max(0, totalH - availH) : 0,
  };
}
