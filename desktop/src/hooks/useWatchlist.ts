import type { MarketType } from '../lib/api';

/** 一条标的 = 市场 + 交易对（Gate 形态的 `BTC_USDT`，带不带下划线由市场决定）。 */
export interface WatchItem {
  market: MarketType;
  symbol: string;
}

export function watchKey(item: WatchItem): string {
  return `${item.market}:${item.symbol}`;
}

/** 单条目解析：兼容旧版纯字符串形态（BTCUSDT → { FUTURES, BTC_USDT }）。 */
function migrate(value: unknown): WatchItem | null {
  if (typeof value === 'string') {
    const s = value.trim().toUpperCase();
    if (!s) return null;
    return { market: 'FUTURES', symbol: s.endsWith('USDT') && !s.includes('_') ? `${s.slice(0, -4)}_USDT` : s };
  }
  if (value && typeof value === 'object') {
    const o = value as { market?: unknown; symbol?: unknown };
    if (typeof o.symbol !== 'string' || !o.symbol) return null;
    if (o.market !== 'SPOT' && o.market !== 'FUTURES') return null;
    return { market: o.market, symbol: o.symbol };
  }
  return null;
}

/** 解析存下来的条目表；`null` = 没存过或坏数据（与「存了个空列表」是两回事）。 */
export function parseItems(raw: string | null): WatchItem[] | null {
  if (raw == null) return null;
  try {
    const parsed = JSON.parse(raw) as unknown;
    if (Array.isArray(parsed)) {
      return dedupe(parsed.map(migrate).filter((x): x is WatchItem => x != null));
    }
  } catch {
    /* 坏数据 → 当成没存过 */
  }
  return null;
}

function dedupe(items: WatchItem[]): WatchItem[] {
  const seen = new Set<string>();
  return items.filter((i) => {
    const key = watchKey(i);
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });
}
