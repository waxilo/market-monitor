import { useEffect, useMemo, useRef } from 'react';
import { createPortal } from 'react-dom';
import { MARKET_LABEL } from '../lib/api';
import { watchKey, type WatchItem } from '../hooks/useWatchlist';
import type { TickerCell } from '../hooks/useTickers';
import { useDragSort } from '../hooks/useDragSort';
import { changeClass, displaySymbol, formatChange, formatPrice } from '../lib/format';
import { LockIcon } from './icons';

interface Props {
  tabs: WatchItem[];
  activeKey: string | null;
  /** 被锁住的标签页（关不掉，包括「关闭全部」）。 */
  locked: ReadonlySet<string>;
  /** 各标签页的 24h 行情（现价 / 涨幅），来自 App 的 `useTickers(tabs)`。 */
  cells: Record<string, TickerCell>;
  /** 现价小数位跟 tickSize 走（App 的 instrumentMap 里取）。 */
  tickSizeOf: (tab: WatchItem) => string | null | undefined;
  onActivate: (key: string) => void;
  /** 拖拽排序：拖完的整表顺序交回 useTabs（谁存顺序谁负责持久化）。 */
  onReorder: (next: WatchItem[]) => void;
  onClose: (key: string) => void;
  onCloseAll: () => void;
  onToggleLock: (key: string) => void;
}

/** 一张标签卡片的**纯展示**内容（本体与拖拽幽灵共用；锁/× 按钮不进幽灵）。 */
function TabCard({
  tab,
  cell,
  tickSize,
}: {
  tab: WatchItem;
  cell?: TickerCell;
  tickSize?: string | null;
}) {
  const ticker = cell?.data ?? null;
  const cls = changeClass(ticker?.priceChangePercent);
  return (
    <>
      <div className="tab-top">
        <span className="tab-market">{tab.market === 'FUTURES' ? '永' : '现'}</span>
        <span className="tab-name">{displaySymbol(tab.symbol)}</span>
      </div>
      <div className="tab-quote">
        <span className={`tab-price num ${cls}`}>{formatPrice(ticker?.lastPrice, tickSize)}</span>
        <span className={`tab-chg num ${cls}`}>{formatChange(ticker?.priceChangePercent)}</span>
      </div>
    </>
  );
}

/**
 * 标签条：一个标签 = 一个「市场 + 标的」的图，按打开顺序排。
 *
 * **独立大卡片**（2026-12-05 用户）：上排 = 市场记号 + 名称，下排 = 现价 + 24h 涨幅
 * （涨红跌绿，与图表头部同一口径 `changeClass`；行情没到显示 `--`）；卡片四角圆角、
 * 之间留缝，**不再与图表面板连体** —— 试过压边 1px 的钳形接缝，圆角拼出来的效果很差，
 * 同日废弃；激活卡片靠卡面色 + 发丝边 + 抬升阴影强调。锁/× 挂卡片右上角、悬停显形。
 * 像浏览器那样：点标签切过去、× 关掉、鼠标中键也能关、锁住的那枚不出 ×（点了也没反应）；
 * 右边一枚「关闭全部」把没锁的一次收掉。标签条本身不决定「看哪个」（那是 `active`），
 * 也不存任何东西 —— 列表、当前项、锁都归 `hooks/useTabs` 管，行情归 `useTickers`。
 *
 * **拖拽排序**（2026-12-05）：复用 `useDragSort`（阈值 + 幽灵 + FLIP 挤动，与侧栏自选 /
 * 周期条同一套手感），一行卡片的落点判定走 `flow: 'grid'`；拖完的顺序整表交回
 * `useTabs.reorder` 落盘。锁/× 是 button，hook 里 `closest('button')` 天然不把按钮点击吃成拖拽。
 */
export function TabStrip({
  tabs,
  activeKey,
  locked,
  cells,
  tickSizeOf,
  onActivate,
  onReorder,
  onClose,
  onCloseAll,
  onToggleLock,
}: Props) {
  const activeRef = useRef<HTMLDivElement | null>(null);

  // 从搜索里打开一个很靠后的标签页时，把它滚进可视区（否则高亮在屏幕外，像没打开）
  useEffect(() => {
    activeRef.current?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  }, [activeKey]);

  const keys = useMemo(() => tabs.map(watchKey), [tabs]);
  const byKey = useMemo(() => new Map(tabs.map((t) => [watchKey(t), t] as const)), [tabs]);
  const { dragId, ghost, ghostRef, rowProps, justDragged } = useDragSort({
    list: keys,
    onChange: (nextKeys) => {
      const next = nextKeys.map((k) => byKey.get(k)).filter((t): t is WatchItem => t != null);
      if (next.length === tabs.length) onReorder(next);
    },
  });

  return (
    <div className="tabstrip">
      <div className="tabstrip-scroll">
        {tabs.map((tab) => {
          const key = watchKey(tab);
          const isLocked = locked.has(key);
          const on = key === activeKey;
          // ref 单独拆出来跟 activeRef 合并成一条回调，剩下的（指针事件四件套）再摊上去
          const { ref: setRowEl, ...gesture } = rowProps(key);
          return (
            <div
              key={key}
              ref={(el) => {
                setRowEl(el);
                if (on) activeRef.current = el;
              }}
              className={`tab drag-row${on ? ' on' : ''}${isLocked ? ' locked' : ''}${
                dragId === key ? ' slot' : ''
              }`}
              title={`${displaySymbol(tab.symbol)} · ${MARKET_LABEL[tab.market]} · 按住拖动排序${
                isLocked ? ' · 已锁定（不能关闭）' : ''
              }`}
              onClick={() => {
                // 拖完松手浏览器还会补一下 click：justDragged 认出来吃掉，别当成「切换标签」
                if (justDragged()) return;
                onActivate(key);
              }}
              // 浏览器肌肉记忆：鼠标中键 = 关掉这个标签（锁住的由 useTabs 挡回去）
              onAuxClick={(e) => {
                if (e.button !== 1) return;
                e.preventDefault();
                onClose(key);
              }}
              {...gesture}
            >
              <TabCard tab={tab} cell={cells[key]} tickSize={tickSizeOf(tab)} />
              <button
                type="button"
                className={`tab-btn tab-lock${isLocked ? ' on' : ''}`}
                aria-pressed={isLocked}
                title={isLocked ? '解锁：允许关闭这个标签页' : '锁定：不会被关掉（含「关闭全部」）'}
                onClick={(e) => {
                  e.stopPropagation();
                  onToggleLock(key);
                }}
              >
                <LockIcon open={!isLocked} />
              </button>
              {/* 锁住就没有 ×：不给一个点了没反应的按钮，锁图标自己就是「要关先解锁」 */}
              {!isLocked && (
                <button
                  type="button"
                  className="tab-btn tab-close"
                  title={`关闭 ${displaySymbol(tab.symbol)}（中键同效）`}
                  onClick={(e) => {
                    e.stopPropagation();
                    onClose(key);
                  }}
                >
                  ✕
                </button>
              )}
            </div>
          );
        })}

        {/* 空标签条什么都不写：下面那张卡片的空态已经把「怎么打开」说完了，
            这里再写一句只会重复。留一条空行，版面不跳。 */}
      </div>

      {tabs.length > 0 && (
        <button
          type="button"
          className="chip tab-all"
          disabled={tabs.every((t) => locked.has(watchKey(t)))}
          title="关闭所有未锁定的标签页（锁住的不动）"
          onClick={onCloseAll}
        >
          关闭全部
        </button>
      )}

      {ghost &&
        createPortal(
          <div
            className="tab drag-row dragging drag-ghost"
            ref={ghostRef}
            style={{ width: ghost.w, height: ghost.h }}
          >
            <TabCard
              tab={byKey.get(ghost.id)!}
              cell={cells[ghost.id]}
              tickSize={tickSizeOf(byKey.get(ghost.id)!)}
            />
          </div>,
          document.body,
        )}
    </div>
  );
}
