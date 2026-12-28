/** 技术指标纯函数：与 App domain/indicator/Indicators.kt 同一套公式（本地计算）。
 *  约定：输出与输入等长，窗口不足处为 NaN，绘图时跳过。 */

export function sma(input: number[], period: number): number[] {
  const out = new Array<number>(input.length).fill(NaN);
  if (input.length < period || period <= 0) return out;
  let sum = 0;
  for (let i = 0; i < input.length; i++) {
    sum += input[i];
    if (i >= period) sum -= input[i - period];
    if (i >= period - 1) out[i] = sum / period;
  }
  return out;
}

/** 以第 period 根的 SMA 作为种子，之后按 alpha 递推。 */
export function ema(input: number[], period: number): number[] {
  const out = new Array<number>(input.length).fill(NaN);
  if (input.length < period || period <= 0) return out;
  let seed = 0;
  for (let i = 0; i < period; i++) seed += input[i];
  let prev = seed / period;
  out[period - 1] = prev;
  const alpha = 2 / (period + 1);
  for (let i = period; i < input.length; i++) {
    prev = alpha * input[i] + (1 - alpha) * prev;
    out[i] = prev;
  }
  return out;
}

export interface Macd {
  dif: number[];
  signal: number[];
  histogram: number[];
}

export function macd(close: number[], fast = 12, slow = 26, signalPeriod = 9): Macd {
  const emaFast = ema(close, fast);
  const emaSlow = ema(close, slow);
  const dif = close.map((_, i) =>
    Number.isNaN(emaFast[i]) || Number.isNaN(emaSlow[i]) ? NaN : emaFast[i] - emaSlow[i],
  );
  const signal = new Array<number>(close.length).fill(NaN);
  const histogram = new Array<number>(close.length).fill(NaN);

  const firstValid = dif.findIndex((v) => !Number.isNaN(v));
  if (firstValid >= 0) {
    const smoothed = ema(dif.slice(firstValid), signalPeriod);
    for (let i = 0; i < smoothed.length; i++) {
      if (Number.isNaN(smoothed[i])) continue;
      signal[firstValid + i] = smoothed[i];
      histogram[firstValid + i] = dif[firstValid + i] - smoothed[i];
    }
  }
  return { dif, signal, histogram };
}

/** Wilder 平滑（等价于 alpha = 1/period）。 */
export function rsi(close: number[], period = 14): number[] {
  const out = new Array<number>(close.length).fill(NaN);
  if (close.length <= period || period <= 0) return out;

  let gainSum = 0;
  let lossSum = 0;
  for (let i = 1; i <= period; i++) {
    const change = close[i] - close[i - 1];
    if (change >= 0) gainSum += change;
    else lossSum -= change;
  }
  let avgGain = gainSum / period;
  let avgLoss = lossSum / period;
  out[period] = rsiOf(avgGain, avgLoss);

  for (let i = period + 1; i < close.length; i++) {
    const change = close[i] - close[i - 1];
    const gain = change > 0 ? change : 0;
    const loss = change < 0 ? -change : 0;
    avgGain = (avgGain * (period - 1) + gain) / period;
    avgLoss = (avgLoss * (period - 1) + loss) / period;
    out[i] = rsiOf(avgGain, avgLoss);
  }
  return out;
}

function rsiOf(avgGain: number, avgLoss: number): number {
  if (avgLoss === 0 && avgGain === 0) return 50;
  if (avgLoss === 0) return 100;
  return 100 - 100 / (1 + avgGain / avgLoss);
}

export interface Bollinger {
  middle: number[];
  upper: number[];
  lower: number[];
}

/**
 * 布林带：中轨是 SMA，上下轨为中轨 ± multiplier × 总体标准差。
 * 除数是 period 而非 period-1（与 App Indicators.boll 同式，也与主流行情软件一致）。
 */
export function boll(close: number[], period = 20, multiplier = 2): Bollinger {
  const middle = sma(close, period);
  const upper = new Array<number>(close.length).fill(NaN);
  const lower = new Array<number>(close.length).fill(NaN);
  if (close.length < period || period <= 0) return { middle, upper, lower };

  for (let i = period - 1; i < close.length; i++) {
    const mean = middle[i];
    let variance = 0;
    for (let j = i - period + 1; j <= i; j++) {
      const diff = close[j] - mean;
      variance += diff * diff;
    }
    const deviation = Math.sqrt(variance / period);
    upper[i] = mean + multiplier * deviation;
    lower[i] = mean - multiplier * deviation;
  }
  return { middle, upper, lower };
}

export interface Kdj {
  k: number[];
  d: number[];
  j: number[];
}

/** 经典 KDJ：RSV 以 2/3 前值 + 1/3 当期平滑，初值 50。 */
export function kdj(
  high: number[],
  low: number[],
  close: number[],
  period = 9,
  kSmooth = 3,
  dSmooth = 3,
): Kdj {
  const size = Math.min(high.length, low.length, close.length);
  const k = new Array<number>(size).fill(NaN);
  const d = new Array<number>(size).fill(NaN);
  const j = new Array<number>(size).fill(NaN);
  if (size < period || kSmooth <= 0 || dSmooth <= 0) return { k, d, j };

  let prevK = 50;
  let prevD = 50;
  for (let i = period - 1; i < size; i++) {
    let highest = high[i];
    let lowest = low[i];
    for (let m = i - period + 1; m <= i; m++) {
      highest = Math.max(highest, high[m]);
      lowest = Math.min(lowest, low[m]);
    }
    const rsv = highest === lowest ? 50 : ((close[i] - lowest) / (highest - lowest)) * 100;
    const curK = ((kSmooth - 1) * prevK + rsv) / kSmooth;
    const curD = ((dSmooth - 1) * prevD + curK) / dSmooth;
    prevK = curK;
    prevD = curD;
    k[i] = curK;
    d[i] = curD;
    j[i] = 3 * curK - 2 * curD;
  }
  return { k, d, j };
}

/* ── 末根增量递推（实时 tick 只改最后一根 K 线时，免全量重算）─────────────────
 * 公式与上面的全量函数逐字同源：递推项从 index-1 的已算状态推一根，窗口项只取末尾 period 根。
 * 历史下标 0..index-1 的输入未变 ⇒ 它们的指标值严格不变，只需更新 index 一项。
 */

/** 单个下标的 SMA（窗口求和，与 `sma` 种子同口径）。 */
export function smaAt(input: number[], index: number, period: number): number {
  if (period <= 0 || index < period - 1 || index >= input.length) return NaN;
  let sum = 0;
  for (let j = index - period + 1; j <= index; j++) sum += input[j];
  return sum / period;
}

/** 单步 EMA（与 `ema` 主循环表达式顺序一致，保证浮点位级一致）。 */
export function emaNext(prev: number, value: number, period: number): number {
  const alpha = 2 / (period + 1);
  return alpha * value + (1 - alpha) * prev;
}

/** 单个下标的布林三轨（与 `boll` 同公式）。 */
export function bollAt(
  input: number[],
  index: number,
  period = 20,
  multiplier = 2,
): { middle: number; upper: number; lower: number } {
  const mean = smaAt(input, index, period);
  if (Number.isNaN(mean)) return { middle: NaN, upper: NaN, lower: NaN };
  let variance = 0;
  for (let j = index - period + 1; j <= index; j++) {
    const diff = input[j] - mean;
    variance += diff * diff;
  }
  const deviation = Math.sqrt(variance / period);
  return { middle: mean, upper: mean + multiplier * deviation, lower: mean - multiplier * deviation };
}

export interface MacdState {
  fast: number;
  slow: number;
  signal: number;
}

/** 计算最后一根处的 MACD 内部递推状态（无大数组分配；序列太短时返回 null 由调用方走全量）。 */
export function macdStateAt(
  close: number[],
  fast = 12,
  slow = 26,
  signalPeriod = 9,
  endIndex = close.length - 1,
): MacdState | null {
  if (fast <= 0 || slow <= 0 || signalPeriod <= 0 || endIndex < 0 || endIndex >= close.length) return null;
  const n = endIndex + 1;
  const firstValid = Math.max(fast, slow) - 1;
  const sigSeedEnd = firstValid + signalPeriod - 1;
  if (n <= sigSeedEnd || n <= fast || n <= slow) return null;
  let sumF = 0;
  let sumS = 0;
  for (let i = 0; i < fast; i++) sumF += close[i];
  for (let i = 0; i < slow; i++) sumS += close[i];
  let fState = sumF / fast;
  let sState = sumS / slow;
  const alphaF = 2 / (fast + 1);
  const alphaS = 2 / (slow + 1);
  const alphaSig = 2 / (signalPeriod + 1);
  let sigState = NaN;
  let sigSeedSum = 0;
  for (let i = 0; i < n; i++) {
    if (i >= fast) fState = alphaF * close[i] + (1 - alphaF) * fState;
    if (i >= slow) sState = alphaS * close[i] + (1 - alphaS) * sState;
    if (i >= firstValid) {
      const dif = fState - sState;
      if (i < sigSeedEnd) {
        sigSeedSum += dif;
      } else if (i === sigSeedEnd) {
        sigState = (sigSeedSum + dif) / signalPeriod;
      } else {
        sigState = alphaSig * dif + (1 - alphaSig) * sigState;
      }
    }
  }
  return { fast: fState, slow: sState, signal: sigState };
}

export function macdNext(
  prev: MacdState,
  closeVal: number,
  fast = 12,
  slow = 26,
  signalPeriod = 9,
): { state: MacdState; dif: number; signal: number; histogram: number } {
  const nextFast = emaNext(prev.fast, closeVal, fast);
  const nextSlow = emaNext(prev.slow, closeVal, slow);
  const dif = nextFast - nextSlow;
  const signal = emaNext(prev.signal, dif, signalPeriod);
  return { state: { fast: nextFast, slow: nextSlow, signal }, dif, signal, histogram: dif - signal };
}

export interface RsiState {
  avgGain: number;
  avgLoss: number;
}

export function rsiStateAt(close: number[], period = 14, endIndex = close.length - 1): RsiState | null {
  if (endIndex < 0 || endIndex >= close.length || endIndex < period || period <= 0) return null;
  let gainSum = 0;
  let lossSum = 0;
  for (let i = 1; i <= period; i++) {
    const change = close[i] - close[i - 1];
    if (change >= 0) gainSum += change;
    else lossSum -= change;
  }
  let avgGain = gainSum / period;
  let avgLoss = lossSum / period;
  for (let i = period + 1; i <= endIndex; i++) {
    const change = close[i] - close[i - 1];
    const gain = change > 0 ? change : 0;
    const loss = change < 0 ? -change : 0;
    avgGain = (avgGain * (period - 1) + gain) / period;
    avgLoss = (avgLoss * (period - 1) + loss) / period;
  }
  return { avgGain, avgLoss };
}

export function rsiNext(
  prev: RsiState,
  prevClose: number,
  closeVal: number,
  period = 14,
): { state: RsiState; value: number } {
  const change = closeVal - prevClose;
  const gain = change > 0 ? change : 0;
  const loss = change < 0 ? -change : 0;
  const avgGain = (prev.avgGain * (period - 1) + gain) / period;
  const avgLoss = (prev.avgLoss * (period - 1) + loss) / period;
  return { state: { avgGain, avgLoss }, value: rsiOf(avgGain, avgLoss) };
}

export function kdjNext(
  prevK: number,
  prevD: number,
  candles: { high: number; low: number; close: number }[],
  index: number,
  period = 9,
  kSmooth = 3,
  dSmooth = 3,
): { k: number; d: number; j: number } {
  if (index < period - 1 || index >= candles.length) return { k: NaN, d: NaN, j: NaN };
  let highest = candles[index].high;
  let lowest = candles[index].low;
  for (let m = index - period + 1; m <= index; m++) {
    highest = Math.max(highest, candles[m].high);
    lowest = Math.min(lowest, candles[m].low);
  }
  const c = candles[index].close;
  const rsv = highest === lowest ? 50 : ((c - lowest) / (highest - lowest)) * 100;
  const curK = ((kSmooth - 1) * prevK + rsv) / kSmooth;
  const curD = ((dSmooth - 1) * prevD + curK) / dSmooth;
  return { k: curK, d: curD, j: 3 * curK - 2 * curD };
}
