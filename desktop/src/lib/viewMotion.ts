import { BODY_SHARE, clampNum } from './chartMath';

/**
 * 缩放输入换算与绘制辅助（纯函数，零 DOM 依赖）—— 与绘制层解耦，供 Node 单测直跑。
 *
 * 口径（2026-12-28 二稿）：滚轮走**余量衰减微过渡**（一阶指数消费剩余量，非二阶位置弹簧），
 * 时间轴按住拖动仍纯直出 1:1。与旧弹簧的区别：无零初速慢启动（首帧即走大头）、余量严格守恒不吞格、
 * 剩余量小于阈值即一次性精确截停（无无限趋近、无超调），统一覆盖离散滚轮与高频小步长。
 */

/** 滚轮一格（Windows 标准 delta=±120）折算的可见根数倍率（缩小 8% = 根数 ×1.08）。 */
export const ZOOM_WHEEL_NOTCH = 1.08;

/** 每像素对数增量：`ln(1.08) / 120`，使 ±120 恰好给出 ±ln(1.08)。 */
export const ZOOM_WHEEL_SENS = Math.log(ZOOM_WHEEL_NOTCH) / 120;

/** `deltaMode=1`（按行上报）：每行 40px，系统默认 3 行/格 ⇒ 恰好 120px = 一格。 */
export const LINE_DELTA_PX = 40;

/** 单次滚轮事件的最大像素位移（防个别驱动/远程桌面一次性报几千像素导致瞬跳）。 */
export const WHEEL_MAX_DELTA_PX = 240;

/** 余量衰减时间常数 τ（ms）：τ=30ms 时 60Hz 首帧（16.7ms）即走出 ~42.6% 行程。 */
export const ZOOM_RESIDUAL_TAU_MS = 30;

/** 剩余对数行程小于此阈值（0.0008 ≈ 0.08%，约 0.05 根 K 线）时一次性并入视口精确截停。 */
export const ZOOM_RESIDUAL_EPS_LOG = 0.0008;

/** 单帧推进最大 dt（ms）：防切后台/主线程卡顿回来后一帧跳完全部余量。 */
export const ZOOM_RESIDUAL_MAX_DT_MS = 64;

export interface ResidualStep {
  /** 本帧应当应用到视口的对数增量（正值放大根数、负值缩小根数，符号与输入一致）。 */
  stepLog: number;
  /** 本帧播完后剩下的余量（done=true 时恒为 0）。 */
  remaining: number;
  done: boolean;
}

/**
 * 一阶余量衰减推进一步：`alpha = 1 - exp(-dt/τ)`，`next = remaining*(1-alpha)`。
 * 对数增量在序列上的无限和严格等于初始余量（守恒），而越接近目标步长越小；
 * 当 `|next| < EPS` 时把最后一点余量全给出去并令 `remaining = 0`，精确对齐目标且不拖尾。
 */
export function stepZoomResidual(remaining: number, dtMs: number): ResidualStep {
  if (!Number.isFinite(remaining) || remaining === 0) return { stepLog: 0, remaining: 0, done: true };
  const dt = clampNum(dtMs, 0, ZOOM_RESIDUAL_MAX_DT_MS);
  const alpha = 1 - Math.exp(-dt / ZOOM_RESIDUAL_TAU_MS);
  const next = remaining * (1 - alpha);
  if (Math.abs(next) < ZOOM_RESIDUAL_EPS_LOG) {
    return { stepLog: remaining, remaining: 0, done: true };
  }
  return { stepLog: remaining - next, remaining: next, done: false };
}

/** 时间轴按住拖动时，指针距右缘的最小距离（px），防贴近/越过右缘时除零发散。 */
export const TIME_AXIS_DRAG_MIN_DIST_PX = 12;

/**
 * 滚轮事件 → 对数位移增量（正值 = 滚轮向下 = `visibleBars` 变大 = 缩小看更多根）。
 *
 * 同一事件内的像素 `deltaY` 直接成正比转成对数增量：小 delta（平滑滚轮/触控板双指滑）
 * 给微小连续步长，±120 标准格给 8% 倍率；`ctrlKey` 不再额外放大（Ctrl+滚轮与触控板捏合
 * 若一次报 ±120 也不会出现 2.3 倍猛窜）。
 * `deltaY===0` 时兜底取 `deltaX`（Blink 在 Shift+滚轮下可能把纵轴 delta 换到 `deltaX`）。
 */
export function wheelDeltaLog(
  input: { deltaY: number; deltaX: number; deltaMode: number; ctrlKey?: boolean },
  plotH: number,
): number {
  const raw = input.deltaY !== 0 ? input.deltaY : input.deltaX;
  const scale =
    input.deltaMode === 1 ? LINE_DELTA_PX : input.deltaMode === 2 ? Math.max(1, plotH) : 1;
  const px = clampNum(raw * scale, -WHEEL_MAX_DELTA_PX, WHEEL_MAX_DELTA_PX);
  return px * ZOOM_WHEEL_SENS;
}

/**
 * 时间刻度按住左右拖动 → 传给 `zoomViewport` 的 `barFactor`（可见根数乘数）。
 *
 * 与 lightweight-charts `TimeScale.scaleTo` 同口径：按「指针距绘图区右缘的距离」比例缩放，
 * 并始终相对按下时的视窗（`scaleStartVp`）计算：
 * - 向左拉（远离右缘，`curX < startX`）→ 右缘距离比变大 → `barFactor < 1` → 可见根数变少 = 放大；
 * - 向右推（靠近右缘）→ `barFactor > 1` → 可见根数变多 = 缩小。
 * 锚点用 `anchorRatio = 1`（右端不动），配合 `zoomViewport` 数学上等价 LWC 固定 `rightOffset`。
 */
export function timeAxisBarFactor(startX: number, curX: number, plotW: number): number {
  const w = Math.max(1, plotW);
  const startDist = clampNum(w - startX, TIME_AXIS_DRAG_MIN_DIST_PX, w);
  const curDist = clampNum(w - curX, TIME_AXIS_DRAG_MIN_DIST_PX, w * 4);
  return startDist / curDist;
}

/**
 * 浮点实体矩形（缩放/拖拽活跃期用，不做奇数宽与整数中心吸附 —— 连续缩放时宽度平滑变化，柱心严格居中）。
 * 宽 = `clamp(slot * BODY_SHARE, 1, max(1, slot - 1))`：窄槽至少留 1px 缝，极窄槽保底宽 1。
 */
export function floatBodyRect(centerX: number, slot: number): { left: number; w: number } {
  const w = clampNum(slot * BODY_SHARE, 1, Math.max(1, slot - 1));
  return { left: centerX - w / 2, w };
}

/**
 * 缩放进行中是否暂缓发起新的补历史请求：提前量 `margin` 是一屏（24~120 根），
 * 停手后几百毫秒再补完全来得及；但一旦左缘跌破 `margin/3` 硬保底边距就立即放行，防撞空白墙。
 */
export function shouldDeferOlder(zoomActive: boolean, plotStartValue: number, margin: number): boolean {
  if (!zoomActive) return false;
  return plotStartValue >= margin / 3;
}
