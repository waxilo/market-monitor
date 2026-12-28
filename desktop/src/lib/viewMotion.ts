import { BODY_SHARE, clampNum, type Range } from './chartMath';

/**
 * 缩放 / 滚轮运动模型（纯函数，零 DOM 依赖）—— 与绘制层解耦，供 Node 单测直跑。
 *
 * 替代旧的「pending 倍率累加 + 每帧固定吃剩余 18% + 残量 <1.2% 一次吞尾」方案：
 * 旧方案在慢滚一格一停时会出现「末帧 0.22%→1.00% 突跳 → 连续 5 帧 0% 死区 → 下一格猛起」，
 * 且按帧比例步进在高刷屏上快 2 倍以上。这里改为**对数空间临界阻尼弹簧（ζ=1）+ 真实 dt 子步积分**：
 * 速度连续归零、无超调、无死区，60Hz 与 144Hz 收敛轨迹一致。
 */

/** 滚轮一格（Windows 标准 delta=±120）折算的倍率系数（沿用每格 ±11.4% 的幅度）。 */
export const ZOOM_WHEEL_SENS = 0.0009;

/** `deltaMode=1`（按行上报的鼠标/驱动）折算像素：每行 16px。 */
export const LINE_DELTA_PX = 16;

/** 单次滚轮事件的最大像素位移（防个别驱动/远程桌面一次性报几千像素导致瞬跳到底）。 */
export const WHEEL_MAX_DELTA_PX = 240;

/** 触控板双指捏合（Chrome/Windows 上报 `ctrlKey=true` 的 wheel）相对普通滚轮的灵敏度倍率。 */
export const PINCH_SENS_MULT = 8;

/** 临界阻尼弹簧自然频率 ω（rad/s）：ω=20 时单格 t90≈195ms、t95≈238ms，均衡跟手与丝滑。 */
export const ZOOM_SPRING_OMEGA = 20;

/** 停稳阈值：对数位移残量 <1e-4（0.01% 倍率，约万分之一槽宽）且速度 <1e-3 log/s。 */
export const ZOOM_SPRING_EPS_LOG = 1e-4;
export const ZOOM_SPRING_EPS_VEL = 1e-3;

/** 单帧最大积分步长（切后台再回来不一次跳完全程），内部再切 ≤8ms 子步保证数值稳定。 */
const MAX_FRAME_DT_MS = 100;
const SUBSTEP_MS = 8;

export interface SpringState {
  /** 已应用的累计对数位移（`exp(x)` = 相对起点的倍率）。 */
  x: number;
  /** 对数空间速度（log 单位 / 秒）。 */
  v: number;
  /** 目标对数位移（滚轮只累加它，不直接改 x/v）。 */
  target: number;
}

export interface SpringStepResult extends SpringState {
  /** 本帧实际应用的对数位移增量（调用方用 `Math.exp(logDelta)` 作为当帧倍率）。 */
  logDelta: number;
  /** 是否仍有行程（false = 已精确停在 target 且速度为 0，rAF 循环可退出）。 */
  active: boolean;
}

/**
 * 滚轮事件 → 目标对数位移增量（正值 = 滚轮向下/缩小放大视口）。
 *
 * 与旧口径同向：`deltaY > 0` 得到正增量（`visibleBars` 变大 = 缩小看更多根）。
 * - Blink 在 Shift+滚轮下已把纵轴 delta 换到 `deltaX`，故 `deltaY===0` 时兜底取 `deltaX`；
 * - `deltaMode`：0 像素原样、1 按行 ×16px、2 按页 ×plotH；
 * - `ctrlKey`（触控板捏合）单独放大灵敏度。
 */
export function wheelDeltaLog(
  input: { deltaY: number; deltaX: number; deltaMode: number; ctrlKey?: boolean },
  plotH: number,
): number {
  const raw = input.deltaY !== 0 ? input.deltaY : input.deltaX;
  const scale =
    input.deltaMode === 1 ? LINE_DELTA_PX : input.deltaMode === 2 ? Math.max(1, plotH) : 1;
  const px = clampNum(raw * scale, -WHEEL_MAX_DELTA_PX, WHEEL_MAX_DELTA_PX);
  const sens = input.ctrlKey ? ZOOM_WHEEL_SENS * PINCH_SENS_MULT : ZOOM_WHEEL_SENS;
  return px * sens;
}

/** 临界阻尼弹簧单帧推进（半隐式欧拉 + ≤8ms 子步；dt 单位毫秒）。 */
export function stepZoomSpring(
  prev: SpringState,
  dtMs: number,
  omega: number = ZOOM_SPRING_OMEGA,
): SpringStepResult {
  if (Math.abs(prev.target - prev.x) < ZOOM_SPRING_EPS_LOG && Math.abs(prev.v) < ZOOM_SPRING_EPS_VEL) {
    return {
      x: prev.target,
      v: 0,
      target: prev.target,
      logDelta: prev.target - prev.x,
      active: false,
    };
  }
  const dt = clampNum(Number.isFinite(dtMs) ? dtMs : 0, 0, MAX_FRAME_DT_MS);
  if (dt <= 0) {
    return { ...prev, logDelta: 0, active: true };
  }
  const steps = Math.max(1, Math.ceil(dt / SUBSTEP_MS));
  const h = dt / steps / 1000;
  const k = omega * omega;
  const c = 2 * omega;
  let { x, v } = prev;
  const { target } = prev;
  for (let i = 0; i < steps; i++) {
    const a = -k * (x - target) - c * v;
    v += a * h;
    x += v * h;
  }
  if (Math.abs(target - x) < ZOOM_SPRING_EPS_LOG && Math.abs(v) < ZOOM_SPRING_EPS_VEL) {
    return { x: target, v: 0, target, logDelta: target - prev.x, active: false };
  }
  return { x, v, target, logDelta: x - prev.x, active: true };
}

/** 目标值是否已对齐当前值（对齐后 step 不再产生行程）。 */
export function snapSpringTarget(prev: SpringState, target = prev.x): SpringState {
  return { x: prev.x, v: 0, target };
}

/**
 * 量程平滑：按时间常数 `tauMs` 对 `low/high` 做 dt 指数逼近（`alpha = 1 - exp(-dt/tau)`）。
 * `current` 为 null 或非有限时直接取 `target`；`target` 非有限时保持 `current`。
 */
export function approachRange(
  current: Range | null,
  target: Range,
  dtMs: number,
  tauMs = 80,
): Range {
  const targetOk = Number.isFinite(target.low) && Number.isFinite(target.high) && target.high > target.low;
  if (!targetOk) return current && Number.isFinite(current.low) && Number.isFinite(current.high) ? { ...current } : { low: 0, high: 1 };
  if (!current || !Number.isFinite(current.low) || !Number.isFinite(current.high) || !(current.high > current.low)) {
    return { low: target.low, high: target.high };
  }
  if (!(dtMs > 0)) return { low: current.low, high: current.high };
  const alpha = 1 - Math.exp(-dtMs / Math.max(1, tauMs));
  return {
    low: current.low + (target.low - current.low) * alpha,
    high: current.high + (target.high - current.high) * alpha,
  };
}

/** 量程是否已收敛到目标（误差按跨度比例判定，默认 0.02%）。 */
export function rangeSettled(current: Range, target: Range, relEps = 0.0002): boolean {
  const span = Math.max(1e-12, target.high - target.low);
  return (
    Math.abs(current.low - target.low) / span < relEps &&
    Math.abs(current.high - target.high) / span < relEps
  );
}

/**
 * 浮点实体矩形（动画帧用，不做奇数宽与整数中心吸附 —— 连续缩放时宽度平滑变化，柱心严格居中）。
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
