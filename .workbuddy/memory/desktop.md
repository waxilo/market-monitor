# 桌面端（desktop/，Tauri v2 + React + TS）

索引见 `MEMORY.md`。

## 结构
`src/App.tsx`（主窗）/ `src/MiniApp.tsx`（`#/mini`，同 bundle 双入口）/ `src-tauri/src/lib.rs`；两窗是**两套 React
实例**，靠轮询 localStorage 同步。图表自绘 Canvas（`KlineCanvas.tsx`、`lib/chart*.ts`、`indicators.ts`）。权限
`capabilities/default.json`（自定义命令免权限）。

## 顶栏与交互
- 顶栏右端：`数据源 设置 | ◫ – □ ×`（◫ = `.mini-entry`，在 `.winops-divider` 右边；CSS
  `margin-right: calc(2px - var(--sp-md))` 把顶栏 gap 抵成窗口组内的 2px）。别塞进 `WindowChrome`（只管窗口控件与拉伸热区）。
  ❗**2026-09-29 收敛：主题切换与「更新」不再是顶栏按钮，一起收进了「设置」**（新按钮 class 仍是
  `icon-btn up-entry` + `.up-badge` 圆点 —— 特意沿用旧类名，好让 `verify-desktop-auto-update.mjs` 不动）。
  **「数据源」留在顶栏**：它是「当前在用哪家」的选择器，不是设置项；`verify-desktop-settings.mjs` 有一条正面断言防它被顺手删掉。
- 顶栏左端（brand 之后）= 侧栏开合开关 `.list-toggle`（`icons.tsx::SidebarIcon open={listOpen}`，收起=竖线+填充小方块、
  展开=方框+竖分隔线），状态落盘 `mm.listOpen`。收起 = `<main>` 加 `.list-collapsed` ⇒ `--list-w: 0px`，
  **列表不卸载**（只列宽归零）⇒ 切回来不丢滚动位置。
- **顶栏「数据源」按钮在**（`.toolbar` 里 status 之后）：点开 = `SourcePanel.tsx`，打开即**并行探测**全部
  候选、按延迟排序、点一行即切换并关窗。别当成「下拉菜单」——它是居中弹窗。
  ❗**用户要的是「去掉弹窗里的滚动条」，不是去掉入口**（2026-09-29 明确纠正过一次：先把整个入口删了，是理解错）。
  ❗**0.1.89（2026-12-19）：网络代理开关从设置页「网络」分类挪到数据源弹窗标题栏**（`SourcePanel .src-net`，
  跟随系统 / 强制直连两枚 `.set-seg`；设置页删掉 network 分类，只留 外观/快捷键/告警通知/更新）。
  放标题栏是为**零正文高度**：正文 12 条候选卡在默认 1280×820 已贴上限（up-body 708/708，加一行就出滚动条）；
  落盘 `mm.directConnection` + `set_direct_connection` 口径未动。
- ❗**测速 5 秒不响应即判超时**（0.1.16，用户口径「数据源测速时 5 秒不响应就算超时」）：探测请求自带 5s
  时限 —— `sources.ts` 的 `PROBE_TIMEOUT_MS` 经 `httpRequest` 第四参传进宿主 `market_request` 的 `timeout_ms`
  （reqwest `RequestBuilder::timeout`，请求级覆盖）；浏览器回退走 `AbortSignal.timeout`，`TimeoutError`
  折成「连接超时」（与 `market.rs::short_error` 同一句）。**只掐探测**：数据请求不传该参数、仍 20s。
- ❗**现货测速是「首答即回填」不是「等齐取最小」**（2026-11-21，用户反馈「每次都是 Gate 先测完、币安最后测完，
  可延迟不高」）：`probeSpotEndpoint` 改用 `firstReachable`（竞速）取代 `Promise.all` 等齐取 min。一个现货源是
  一串主机，打不通的成员各跑满 5s 超时 ⇒ 等齐就等于「回填时刻 = 最慢那条（≈5.1s）、显示值 = 最快那条（1.6s）」，
  顺序因此**恒定**（实测：币安整行 5142ms/显示 1621ms，Gate 923ms）。全挂仍报**首选域（第 0 个）**那条原因。
  现货探针同时从 24h 行情换成 `SpotDialect.probe()`（币安 `/api/v3/ping`、Gate `/api/v4/spot/time`），
  与 App 的 `pingPath()` 对齐 —— 旧口径两端数字不可横比。桌面端 invoke 无法真中断，只是不再等（App 端是协程，能取消）。
- ⚠️ **弹窗别用纵向长列表**：候选有 **12 条**（币安一家 5 个镜像），两行式行高 ×12 + 两段说明 ≈ **685px**，而弹窗上限是
  `calc(100vh - 72px)`（默认窗 748px、**最小窗 1024×680 下只有 608px**）⇒ 125%/150% 缩放的笔记本上必然溢出，
  右侧挂一条常显的经典滚动条（占 15px 布局宽）。现在 `.src-grid` 是**两列卡片**、单卡 ~49px ⇒ 整个弹窗 **472px**，
  最小窗余量 136px。**同一条规则也适用于 `IntervalPanel`**（15 行曾顶到 608 上限、同样 15px 滚动条 ⇒ 现已两列、525px）。
- ⚠️ **顶栏是 `nowrap`，窗口窄下来总得有人让步**：让步落在搜索框身上：`.search-wrap { min-width: 120px }` +
  `.search-field .ef-box { min-width: 0 }`（`min-width: auto` = 内容宽 ≈180px，谁在收缩链上挡路就归谁 ——
  0.1.16 前是原生 input，现在是自绘盒，这条规则跟着搬了）。
  ❗**0.1.16：「已连接」状态与「数据源」按钮合并成一个 `.src-entry`**
  （用户点名「现在占了两个按钮的位置」；口径也是用户选的：**常态安静、异常报字** ——
  常态只写 `● 数据源`，连接中/断线才写 `● 连接中 · 数据源` / `● 断线 · 数据源`，红点 = `online === false`；
  悬停提示里两样信息都保留：合约数据源 + 当前 `市场：连接态`）。独立 `.status` span 与其 CSS 已删，
  老「已连接断行」问题随 span 一起消失（`.icon-btn` 的 nowrap 仍是硬要求）。
  （原先的退让候选 `.market-pill` 0.1.11 起已不在顶栏，见「侧栏与搜索」。）
- **0.1.11：搜索框落在整条顶栏的正中**（用户点名）。机制 = 顶栏分三块：`.tb-side`（brand + 侧栏开关）+
  `.search-wrap` + `.tb-side.right`（数据源〔含连接态〕/设置/窗口组），两组侧翼 `flex: 1 1 0` **等分余量**
  ⇒ 搜索框自然落在整条顶栏的中点（不是「剩下的空档里居中」）。搜索框 `flex: 0 1 380px` —— 380 是
  「1280 下右组（自然宽 ≈415）不被压 + 两侧仍严格等宽」的最大值（400 时右组差 8px ⇒ 偏 6px，实测过）。
  ❗**0.1.16 起右组里的「悬浮窗」文字按钮已撤**（列表挪进设置，见「悬浮窗显示列表独立」段落）——
  右组自然宽因此小了一截，380 这个上限只更宽松、居中算式没动。
  ⚠️ **`.icon-btn` 必须 `white-space: nowrap`**：分组后按钮被 flex 压到自然宽以下时，中文标签
  （「数据源/设置」）会**折成两行**把顶栏撑到 61px（1024 下 78px）—— 第一版就踩了。
  同理 `.winops-divider` 要 `flex: none`（否则被压到 0 宽）。
  实测：1280 中心 = 640、1600 中心 = 800（**精确相等**）；1024（最小窗）右组顶到自己的 min-content（≈415）
  ⇒ 搜索框左移 ~100px（中心 412），但不重叠、不折行、单行 44px 高 —— 接受。
- 拖拽用 `lib/windowDrag.ts`，**别用 `data-tauri-drag-region`**（会把子元素按钮一起变热区）。双窗**二选一**互切。
  ❗**「搬窗口」的判据是位移不是时长**（`lib/dragThreshold.ts`，死区 `DRAG_THRESHOLD_PX = 4`，取 4 是为了与
  Windows 的 `SM_CXDRAG` 同值）：按下只记起点，指针走出死区才 `startDragging()`；**按住再久、原地不动都不搬**，
  抬手照发 click（悬浮窗的行是按钮，点选语义必须完整）。移动/抬手监听挂在 **window 捕获阶段**（`setPointerCapture`
  会把 click 一起重定向、`pointerleave` 会在「往外拖」时误取消，两者都不能用）。
  `blankOnly: true`（主窗顶栏：按钮/输入框上按下永不拖；INTERACTIVE 选择器 0.1.16 起含
  `[role="textbox"]` —— 自绘搜索框不是 input，漏了它顶栏就能从搜索框里拖窗）vs `false`（悬浮窗整块都能拖）。
  - **顶栏双击最大化**（`dblClickMaximize: true`，只主窗开）认的是浏览器 `dblclick` 事件，不是第二次按下上的
    `e.detail === 2`。❗0.1.8 前者的坑：`detail===2` 要求两次按下落在**同一元素**，顶栏是十几个并排 span/button，
    两下偏一两个像素就换了元素、计数从头开始 ⇒「双击毫无反应」。`dblclick` 由浏览器按时间窗+位移配对好再投给
    共同祖先，没这毛病。配套 `draggedPair`：搬窗手势（按下-拖走 ×2）常被配成一次双击，靠它把随之的 `dblclick`
    一起放过，否则拖完窗口顺手就最大化；复位点只有一个 = 新一轮那下没被吞的 `click`（`detail===1`），
    所以「拖过一次」不会把之后的正常双击一起堵死。`onClickCapture` 现在两件事：吞拖拽补发的 click + 复位 `draggedPair`。
  - ⚠️ **窗口句柄 `winRef` 两条路径都得懒建**（0.1.9 修的回归，`6c37fad`）：0.1.8 把双击改成认 `dblclick` 时，
    `getCurrentWindow()` 的赋值只剩在 `onDoubleClick` 里（未开 `dblClickMaximize` 的窗口还在那句开头就 `return`），
    而拖动那条写的是 `winRef.current?.startDragging()` ⇒ 悬浮窗（只传 `blankOnly:false`，永远走不到双击）句柄恒 `null`，
    **可选链把整次拖动静默吞掉 = 彻底拖不动**；主窗也要先双击最大化过一次，之后拖动才「神秘恢复」。
    现在两处统一 `(winRef.current ??= getCurrentWindow())`。
    ❗**发版验收口径要跟着改**：0.1.8 那次只重验双击、没重跑 `verify-mini-drag.mjs`（42 条），回归就这么发出去了。
    本次改用内嵌浏览器挂假宿主（`__TAURI_INTERNALS__.invoke` 收命令名）断言 `plugin:window|start_dragging`：
    8 条正向（含 4px 死区边界、死区内 click 仍送达、拖过的双下不最大化）**＋ A/B 反向** —— 把那一行退回旧写法后
    悬浮窗 0 次调用，才证明探针真抓得住这个缺陷（只跑正向见绿就发，等于没验）。
  ⚠️ **别用「按住 N 百 ms 才拖」**：定时器与指针动没动无关，等于想拖必须先原地干等，且按下即移时前段位移被整段丢掉
  （先愣一下再跳着跟）；反向还会「快速拖一下被当成点击把窗口切走」。教训：`verify-mini-interaction.mjs` 里
  断言「按住 300ms → 拖窗口」的两条**是过期断言**，按新语义按住不动本来就该是点击 —— 改测试而不是改回产品。
- 悬浮窗：**→主窗整块面板就是入口**（根节点 `onClick`，必须 `e.target.closest('button')` 给行让位；点行走
  `show_main_window` 带标的）；**关窗 = 右键原生菜单**（`lib.rs::open_mini_menu` 弹 `mini_hide`，id 交回 `run()` 的
  `on_menu_event`）—— 菜单只能宿主弹，webview 里画的会被窗口边界裁掉。
- ⚠️ **`readWatchlist()` 里 `[]` 不能当「没存过」**（`hooks/useWatchlist.ts`）：只有 `getItem` 返回 `null` 才算首次启动，
  否则删空自选后主窗又冒出默认 8 条，且两个窗口口径不一致。
- **0.1.11：出厂自选收成「现货 / 永续 各 BTC、ETH」四条**（`DEFAULT_WATCHLIST`）。光改默认值对老装机没用
  （「存过就是真相」，旧列表原样留着）⇒ `seedOnce()` 用新 key `mm.watchlistSeeded` 做**一次性替换**：没有记号
  就无条件把 `mm.watchlist` 覆写成出厂名单、再落上记号，之后永不再动 ⇒ 用户自己加回来的标的不会被二次清掉。
  `readWatchlist` 入口调用（两窗同口径）；storage 拿不到时什么都不写、读的那头走默认值。
- ⚠️ **悬浮窗行高亮不能用 `:hover`**（`hooks/usePointerInside.ts` 的 `.inside`）：窗口会自己移动/隐藏，鼠标离开后
  Chromium 收不到 `mouseleave` ⇒ **永久卡亮**。只有 `pointermove` 能点亮，离开/失焦/页面不可见/被移动/被改尺寸一律熄灭。
- **删 CSS 前先 `git grep` 类名的全部调用点**（`.mini-x` 曾是跨面板共用的关闭「×」，已改名 `.panel-close`）。

## 设置面板与快捷键（2026-09-29 新增）
- 弹窗外壳仍复用 `.up-backdrop` / `.up-panel` / `.up-head` / `.up-body` / `.panel-close`（Esc 关）：
  `components/SettingsPanel.tsx` 是容器，**内容按块拆开**（`.set-block` + `.set-block-body`）——
  「更新」那坨被提成 `components/UpdateSection.tsx`（**只出内容、不含 backdrop/标题/Esc**，面板壳由外层负责）。
  旧 `UpdatePanel.tsx` **已删**，别再去 import 它。
- ❗**0.1.16（2026-10-07）改成 90% 固定画布 + 左栏分类 / 右栏内容**（用户拍板「固定大小、铺满 90%、
  左右分栏」；形态问过一次，选的「左栏分类 + 右栏内容」）：`.up-panel.up-settings` = `90vw × 90vh`
  （`max-height: none` **盖掉** `.up-panel` 的 `calc(100vh - 72px)`，否则再压一道会矮一截）；
  内部 `.set-split` = `.set-nav`（184px 分类列，选中 = wash 底 + 左侧主色竖条，与数据源卡片同语法）+
  `.set-pane`（右栏独立滚动）。分栏的来由 = **类别只会越挂越多**、一列竖着摆摆不下；固定尺寸顺带
  保证换分类时框不跳大小（各页内容多少不一）。
- 五个类别：**外观**（主题 segmented，`theme.css` 的 `.set-seg` 与 `.iv-units` 同款）/ **悬浮窗**
  （`<MiniListSection/>`，见「悬浮窗显示列表独立」）/ **快捷键** / **告警通知**（`<WebhookSection/>`，
  见「价格告警」最末条）/ **更新**（`<UpdateSection/>`；更新包已下好时面板默认落在这一页 ——
  顶栏那枚圆点写着「点这里进去安装」）。主题落盘仍是 `mm.theme`（`App.tsx`），`setTheme` 同时调
  `getCurrentWindow().setTheme(theme)` 把原生窗口主题对齐。
- **0.1.11 出厂浅色**：`mm.theme` 的解析口径 = 「只有存过 `'dark'` 才是深色，其余（没存过 / 坏值）一律浅色」。
  ❗**首帧主题必须由 `desktop/index.html` 里的一段内联脚本在样式生效前定 `data-theme`** —— `:root` 的深色底
  是默认值，等 React 的 effect 才翻会先闪一帧深色（出厂浅色后这一闪看得见）。两处判据必须一致
  （都是 `=== 'dark' ? 'dark' : 'light'`），`vite build` 会原样保留这段内联脚本（dist 里已核过）。
  `tauri.conf.json` 的 `"theme": "Dark"` 不动也行：主窗 `decorations:false` 看不到原生外框，JS 挂载后 `setTheme` 会纠。
- **快捷键模块是零依赖纯函数 + 一个 hook**，改快捷键时只动这两处：
  - `lib/shortcuts.ts`：`Chord {ctrl,alt,shift,meta,key}`；注册表 `SHORTCUTS`（目前只有
    `toggleWindow` = 「主窗 ⇄ 悬浮窗」，**默认 `alt+d`**（2026-10-02 由 `alt+m` 改，用户点名））；
    `serializeChord`/`parseChord`（认不出的返回 null）/
    `usableChord`（**必须带 ctrl/alt/meta**）/`chordRejection`（只有 Shift 要给出「会打不出大写」的理由）/
    `formatChord`（`Alt + D`）/`keyNameOf`（从 `KeyboardEvent.code` 归一：`KeyD`→`d`、`Digit1`→`1`、`F5`→`f5`）/
    `chordOfEvent`/`matchesChord`（**修饰键精确相等**，多按一个 Shift 就不算命中）/`readChord`/`writeChord`/
    `resetChord`/`isDefaultChord`。落盘键 `mm.shortcut.<id>`（`resetChord` 是**删键**，不是写回默认值）。
  - `hooks/useShortcut.ts`：`useShortcut(id, handler, enabled)`。**和弦在按下那一刻才从 localStorage 现读**
    —— 主窗刚改完，悬浮窗下一次按键就是新键，不必等 4s 的自选同步轮询。`e.repeat`/`e.defaultPrevented` 直接放行。
- 录制态：`SettingsPanel` 用**捕获阶段**的 window `keydown`（`stopPropagation` + `preventDefault`），
  Esc 取消、纯修饰键忽略、被拒的键**不结束录制**；面板自身的 Esc 关窗要 `if (!recording)` 让路。
- **两个窗口都要挂**：`App.tsx` 挂 `switchToMiniWindow`，`MiniApp.tsx` 挂 `switchToMainWindow` —— 所以「在哪个窗口里按都行」。
- 验收 `verify-desktop-settings.mjs`（47 条）：含「旧键已死 / 新键生效 / 恢复默认后按钮自己置灰」与
  **精确修饰键匹配**（`Alt+M` 命中 ≠ `Alt+Shift+M` 命中）。⚠️ 该套件的桩必须给
  `get_update_download_state → {state:'idle'}`、`check_update → null`、`plugin:window|is_maximized → false`，
  否则主窗启动期就崩（见「本地校验」里那条「桩不能一律返回 null」）。
- ❗**2026-10-02 默认值 `alt+m` → `alt+d`（用户点名）**：上面「精确修饰键匹配」的 Alt+M 例子随之作废
  （判定逻辑没动，还是修饰键精确相等）；只改默认值、不做迁移 —— 存过自定义和弦的照旧，没存过的吃到新默认。
  改后复核 `.workbuddy/tmp/verify-shortcut-default.mjs` **29 条**（**纯浏览器跑，无需 Tauri 桩**；见「本地校验」）。
- ❗**0.1.8 起这条键是系统级的**（`desktop-v0.1.8`，上面「两个窗口都要挂」的描述相应降级为**兜底层**）：
  - 宿主侧 `src-tauri/src/global_key.rs`（插件 `tauri-plugin-global-shortcut`）收键并切窗——判定必须在 Rust：
    主窗收进托盘时网页被隐藏、随时被 WebView2 节流。窗口显隐要 `run_on_main_thread` 回主线程（Windows 要求）。
  - **和弦权威仍在 localStorage**（`mm.shortcut.toggleWindow`）：Rust 读不到它，由**主窗**经
    `lib/globalKey.ts` → `set_global_shortcut(accelerator)` 推上去；`acceleratorOf` 负责「我们的和弦表示法 →
    宿主 accelerator」翻译（`meta→Super`，认不出的主键返回 null 退回窗口内监听）。悬浮窗只靠
    `global-shortcut-state` 事件跟状态。
  - **一次只保留一把键**（先 unregister 再 register）；⚠️ 同一把键重复下发必须空转——插件 `unregister_all`
    会先清账本再摘系统键，摘失败不回滚，下次注册直接撞 1409、键永久失效。注册失败时显式摘这一把再重试一次。
  - 注册失败**不静默**：状态（registered/accelerator/error）回给前端，两窗据此放开自己那条 `useShortcut`
    兜底，设置面板用 `.set-sub`（失败加 `.bad`）说清现在是「系统级已生效」还是「只在窗口里生效」。
  - **录制新键期间必须先摘掉系统级那把**（`clearGlobalShortcut`）：否则按键被系统吃掉、网页 keydown 收不到，
    不但录不上还会顺手切窗。退出录制（成功/取消/关面板）一律按 localStorage 现读那把重新挂回。
  - 验收注：「按下真的会切窗」这步**没法自动化**（合成按键被拦、不抢前台），只能用
    `RegisterHotKey` 探针（撞 1409 = 已被自家占住，配一把没人用的对照组合键证明探针本身有效）验注册生效，
    手感留给用户手按。

## 悬浮窗几何
前端只报**条数**（`set_mini_rows`），高度在 Rust 算。常量（行高 26 / 封顶 6 / 宽 **236**）权威定义在
`src/lib/layout.ts`，注入成内联 CSS 变量（theme.css 同名声明只是兜底）；Rust 的 `MINI_ROW_H`/`MINI_MAX_ROWS`/`MINI_W`
跨 FFI **手工对齐**。❗别改成「前端量高度上报」：窗口出生即隐藏，量不到排版 ⇒ 静默退化。调尺寸时**下边缘与 x 不动**。
宽度是**窗口**属性、CSS 无第二个旋钮 ⇒ 改宽度要同改 `layout.ts` + `lib.rs`，再用 `verify-mini-width.mjs` 按真实视口
（236×158）量。⚠️ 量文本宽度**必须用 `Range`**（克隆 `getComputedStyle().font` 偏大 20%）。`.mini-empty` 高度钉
`var(--mini-row-h)`（padding 撑是 43px ≠ Rust 算的 28px）。

## 侧栏与搜索
- **0.1.11：市场切换（现货 / 永续合约）从顶栏挪到侧栏顶部** —— `MarketList` 的 `.panel-head.list-head`
  竖排两行：`.market-switch`（两个 `.market-pill`、`flex:1` 等分、选中 `.on`）+ `自选 · N`。
  ❗用户点名「放到左侧菜单栏上面」；副作用是**侧栏收起（`.list-collapsed`）时胶囊跟着宽度归零一起消失**，
  想切市场得先展开侧栏（开合开关就在顶栏左端）。
侧栏 = 自选（名称 + 现价，取 `useTickers` 格子，零额外请求）；搜索结果走浮层（临时态塞进常驻容器会把自选冲掉）⇒
`components/SearchDropdown.tsx` 锚在 `.search-wrap`（**不是框体本身**：wrap 含「清空」按钮，量错对象会得出「错位 10px、
窄 42px」的假问题）。排序口径 = `lib/search.ts::rankInstruments` 纯函数。⚠️ 浮层键盘事件必须挂 `document`（焦点全程在
顶部搜索框里，事件不经过浮层 DOM）；⚠️ 浮层开着时 ↑↓ 归列表 —— EnglishField 会把 ↑↓ 当 Home/End，得由
`App` 的 onKeyDown 抢先 preventDefault（preventDefault 拦不住挂 document 的浮层导航，它俩各取所需）。
- ❗**两个搜索框都只收英文，且中文输入法下不弹候选词**（0.1.16）：用户先要求「大输入框和设置-悬浮窗
  的输入框，都仅输入英文」，随后追加「选中中文输入法，不出现候选词，能直接输入」。候选窗是系统层的、
  网页侧无标准可关，**唯一出路是不给输入法机会启动** ⇒ 两框（顶栏 `.search-field`、设置 → 悬浮窗
  `.ms-input`）都是自绘 `components/EnglishField.tsx`：**非编辑控件 `div[role="textbox"]`**，
  焦点在非编辑元素上时 Chromium / WebKit 不建输入法上下文，「不出候选词、字母直接进」两端同机制。
  ⚠️ 别再改回 `<input>` —— 改回去候选词就回来了。字符集 = `lib/search.ts::englishOnly`（`[A-Za-z0-9_]`，
  交易对名字母表；中文/全角/空格/标点被拒）。自绘面：1px 光标画在文字流里（inline span，key 变更
  重挂以重启闪烁）、选区（`--sel` 变量）、←→/Home End（↑↓ 也映射 Home/End）、Ctrl+A/C/X/V、
  双击选全、拖选、caretRangeFromPoint 点击定位。粘贴 = Ctrl+V **不** preventDefault、焦点先让给
  隐藏 `.ef-sink`，由它接原生 `paste` 事件读 clipboardData（400ms 没等到就收回焦点；不依赖
  navigator.clipboard 权限；CDP 注入的 Ctrl+V 不触发真实粘贴——连普通 input 都不触发，套件在
  DOM 边界上模拟）。场景键协议：`onKeyDown` prop 先过一手，preventDefault 了就轮到场景键
  （顶栏 Esc；悬浮窗 Esc/↑↓/Enter）。⚠️ 顶栏浮层开着时 App 得替 ↑↓ 抢先 preventDefault，
  否则 EnglishField 把 ↑↓ 当 Home/End（浮层导航挂 document，preventDefault 拦不住它）。
  几何：26px 高（content 14 + padding 5×2 + border 1×2）、`.ef-box` line-height 14px、
  `windowDrag.ts` 的 INTERACTIVE 已含 `[role="textbox"]`（否则顶栏能从搜索框里拖窗）。
- **0.1.11：自选三个入口的分工**（用户点名；口径改过一次：先要「行内常显 ×」，随即又要求撤掉 ×、
  改「右键移除自选」）：① **行右键菜单**「从自选移除」（`MarketList` 里的 `RowMenu`，复用 `.chart-menu`
  壳与行为 —— 贴边翻转、点外面/Esc/滚轮收起、做完即收；单条 danger、aside 显示标的）——
  行上**不再挂任何按钮**；② 详情页标题旁的 ☆/★（`.star-btn`，`watched` = 当前标的是否在自选里，
  `App::toggleWatch` 复用 add/remove）；③ 搜索结果行内的 ＋/✓（`.row-add`，判重按 symbol）。
  ❗**整行点击 = 只查看，不进自选**（0.1.11 起）：`SearchDropdown::pick` 不再调 `onAdd`。为此 `App` 的选中校验
  从「必须在自选里」放宽成**只要求 `selected.market === market`** ⇒ 「搜到直接看图、不入列表」成立，且正在看的
  条目被行内 × / ☆ 删掉时**图不动**（真正需要回落的只剩换市场：`marketItems[0]` 或 null）。
**窗口出生即隐藏**：builder 里 `.position()` + `.visible(false)`（`build()` 返回时窗口已可见且在系统默认位置）。

## 图表纵向几何（`src/lib/chartLayout.ts`）
纵向几何的**唯一出处**：各段常量（`AXIS_W`/`TIME_AXIS_H`/`READOUT_LINE`/`READOUT_PAD`/`SUB_PANE_H`/
`SUB_READOUT_H`/`MAIN_MIN`）+ `chartHeights(availH, readoutRows, subPaneCount)` 纯函数。
`KlineCanvas` 只消费它，**别再在组件里手写第二份**（曾经分叉过，见下）。

规则（2026-09-29 收敛为一条）：**主图吃掉所有剩余空间**（下限 240，**无上限**），副图区刚性（每块固定 110px）。
默认窗口 1280×820 ⇒ 可视 652px：裸 K 线 = 读数带 18 + 主图 **616** + 时间轴 18 = 652；
3 块副图 = 18 + **286** + 330 + 18 = **652（正好放下、不滚动）**；4 块副图（主图已到下限 240）溢出 64px；
最小窗口 1280×680（可视 512）+ 3 块副图溢出 94px。
本文件**零依赖**（clamp 已不再需要），这样 `.mts` 单测能用 Node 直接跑（Node 的 ESM 解析不接受无扩展名相对导入）。

> ❗**0.1.10**：默认纵向留白 `chartMath.ts::DEFAULT_PADDING` 从 `0.06` 调到 `0.20`
> （蜡烛占主图高约 `1/(1+2×0.20)` ≈ 71%）—— 0.06 时最长影线几乎顶到边框，每换一个标的都要手动 Shift+滚轮缩一次。

- ❗**坑一（同日修）：主图有个 420 的上限**，`mainH = clamp(…, 240, 420)`。上限会**抢走本该让给别人的空间**，
  也会在**没人跟它抢时留白**：裸 K 线（没选任何指标）画布只有 18+420+18 = **456px**，可视区 652 ⇒ 图表区底下
  空 **196px**（1600×1000 下空 376px）。⇒ 上限**删掉**，只留 `MAIN_MIN`；不变量改成
  「放得下就填满（`totalH == avail && overflow == 0`）、放不下才如实溢出」。
- ❗**坑二（同日修）：`mainH` 的公式漏减了副图高度** ——
  `clamp(availH - readoutH - TIME_AXIS_H, …)` ⇒ 主图先吃满 420，副图再往下叠 ⇒ 总高 786 > 可视 652。
  第三块副图（RSI）落在滚动区下方**可见 0%**，而 `.chart-scroll` 的滚动条是被**刻意隐藏**的
  （`scrollbar-width: none` + `::-webkit-scrollbar{width:0;display:none}`，还有一条「滚动条也是版面上的线」的理由）
  ⇒ 用户看到的是「选了三个副图只显示两个」，且没有任何可滚的提示。
  **窗口若够高（1600×1000，可视 832）就三块全可见** ⇒ 这不是「副图数量上限」。
  修法是把副图高度**作为参数**纳入分配（不是就地补一行）：`mainH = max(240, avail - readout - n×SUB_PANE_H - TIME_AXIS_H)`。
- ⚠️ `availH` 来自 `ResizeObserver` 观察 `.chart-scroll` 的 **clientHeight**（容器高度，不受画布内容影响）
  ⇒ 主图让位不会形成循环。若哪天改成观察内容高度就会自激。
- ⚠️ 别给 `.chart-scroll` 恢复滚动条来「解决」这类问题 —— 那是设计决定；正确做法是让内容适配可视区。
- 真机验证：`verify-chart-layout.mts`（11 条纯函数，含「渲染 == 公式」与 0~6 块×300~1200 的**填满/溢出**不变量）、
  `verify-sub-panes.mjs`（**真实渲染** 28 条，跑「裸 K 线 / 3 块 / 4 块 / 大窗口 / 最小窗口」五个场景，量
  canvas 的 style.height 与 `.chart-scroll` 的 clientHeight，逐块算可见比例 + 截图）。
  ⚠️ 周期条里加控件会改这条链上的可视高（新按钮按通用 `.icon-btn` 尺寸比 chip 高 5px ⇒ 可视区少 5px），
  所以 `.interval-bar .icon-btn` 单独收了字号与内边距。

## 图表加载态：骨架 + 遮罩（2026-10-12 新增）
- 需求是用户提的：**「切换周期加载时都需要遮罩层、空画布、加载中让用户感知」**。对齐 App 的
  `DetailScreen.ChartLoading`（空图表骨架 + `paper 50%` 遮罩 + 转圈），桌面端补齐同款。
- ❗**旧行为不是「空白」而是「上一张图留着不动」**：`KlineCanvas.draw()` 原本 `if (n === 0) return`
  是**提前返回、没有清画布**（clearRect 在它后面）⇒ 换周期后屏幕上仍是上一张图 + 新周期 chip 已高亮，
  看着完全像「没反应」。所以这次不是「加个转圈」，而是**让空数据真的落到一张空图上**。
- 实现（3 处）：
  - `KlineCanvas.tsx`：`SKELETON_RANGE = {low:0,high:1}` + `drawSkeleton(ctx, p, plotW, gh, paneCount)`
    —— 只画主图网格（`gridLines(SKELETON_RANGE)`）+ 每块副图的上边界分隔线；**不画**刻度数字 / 蜡烛 /
    均线 / 读数带 / 最新价 / 时间刻度（读数为空时全是 `--`，比留白更吵）。`draw()` 里把 `n === 0`
    的早返**移到 dpr 尺寸与 clearRect 之后**，改成「画骨架 + return」。
  - `KlineCanvas.tsx` 渲染：外层多一层 `.chart-stage`（`position: relative`）—— 遮罩要盖**可视区**，
    而 `.chart-scroll` 是滚动容器，遮罩塞进滚动内容里会跟着滚。`.chart-loading` 是它的绝对定位子元素。
  - `ChartView.tsx`：`load = {loading, failed}` + `reloadSeq`；换目标时 `setCandles([])` 的同时立
    `loading`，`.then` 落、`.catch` 落并置 `failed`。`loading` **初值给 `true`**（首帧还没跑取数 effect，
    否则会先闪一下「没有取到 K 线」—— App 的 `loadingCandles = true` 是同一个理由）。
- ⚠️ **骨架的网格色不能用 `--hairline`**：它上面还盖着一层遮罩，浅色主题实测对比度只剩 **3.5%**，
  截图里基本看不见（观感退回「一块空白 + 转圈」）。改用 `--hairline-strong`（代码里是 `p.edge`）
  且 `--scrim-chart` 定在 **0.5**，透过遮罩看浓淡与真实图的网格相当。
  新增 token `--scrim-chart` 两套主题各一份（`rgba(12,13,15,.5)` / `rgba(250,250,248,.5)`）。
- ⚠️ 遮罩**顺带挡住画布手势**（`position:absolute; inset:0`）—— 这是必需的，不是巧合：数据没到时拖拽 /
  缩放会把没有意义的视窗写进 `mm.chartView`，下一张图就被带歪（App 的骨架图也刻意不挂手势，同一个坑）。
- 取完了但仍没有数据（该周期真没数据 / 网络失败）**不留空白**：`ChartView` 改渲染 `.chart-empty`
  （提示语按 `failed` 分两句）+ 一枚「重新加载」（`reloadSeq++` 重跑取数）；此时 `KlineCanvas` 整个卸载。
  这是必要的收尾 —— 不做的话失败就是永久空白，用户没有出路（增量轮询 `prev.length === 0` 时也不落地，救不回来）。
- 实测：`.workbuddy/tmp/verify-chart-loading.mjs`（无头 Chrome + CDP，**真页面 + 真 Gate 行情**；
  用 `Network.emulateNetworkConditions` 的 latency 把「加载中」那一段留住再断言）。19 条全过，关键几条：
  加载中画布**正好 5 条**横贯绘图区的线（`ink == rows × plotW`，942px 宽 —— 6 个量程点里最下面那条被
  主图 clip 裁掉，真实图用的是同一个 clip）；骨架与真图 `cssSize`/`bitmap` 完全相同；
  真实图 435 行墨迹 vs 骨架 5 行。深色主题同款断言另走一遍（骨架色取自主题变量）。
- ⚠️ 无头 Chrome 里跑真页面可行（浏览器下 `lib/http.ts` 退回 `fetch`，Gate 带头 CORS）—— 周期 chip 的
  **文案是中文**（`1分/5分/…/1时/4时/1天/1周`，`intervalLabel()`），按 `'1h'` 找 chip 必然找不到，
  用「选中项 index ± 2」来挑下一个周期。
- ❗**失败提示必须带真实原因（2026-10-22）**：原失败态只写「网络或数据源不通」，而 Bitget 那次其实是
  `HTTP 200 + code 400171`（周期码大小写被拒）⇒ 病灶完全不可见，只能靠抓包定位。
  `ChartView` 改成把方言层抛出的 message 显示出来（**截断 64 字 + `title` 放全文**）。
  ⇒ 以后给方言抛错**写清参数与期望值**，别只抛 `Error('request failed')`，它会直接出现在用户眼前。

- ❗**历史补页（翻页）的判据与上报点（2026-10-24 收敛）**：判据只有一处 `src/lib/chartMath.ts::needsOlder(v, barCount)`（提前量 `OLDER_MARGIN_MIN / OLDER_MARGIN_MAX` = 24 / 120，与 Android 同口径）；**上报点收敛在 `KlineCanvas` 的 `draw()` 尾巴一处**（`draw` 的 `useCallback` 依赖 `[reportOlder]`），`useEffect([series], reportOlder)` 负责数据落地后的链式补页。**别再往 `onWheel` / `pointermove` 里各加一处** —— 所有改视窗的路径最终都会重画，挂 `draw` 才不漏入口。

- ❗**横向拖动不重排纵轴（2026-10-26，与 App 0.9.55 同一处修正）**：横向平移时可见窗口每帧都在变，
  旧实现每帧拿 `mainRange(ws, we)` 当纵向基准 ⇒ K 线一边横移一边上下缩放（用户报「拖到历史 K 线跳动」）。
  现在 `pointerdown` 进入拖拽那一刻把当帧自动量程冻结进 `panBaseRef`，`draw()` 用
  `panBaseRef.current ?? mainRange(...)` 当基准；松手时若 `axis === 'H'`，`repinPriceAfterPan(frozenBase)`
  把**手势期间显示的**量程（`priceRange(frozenBase, priceRef)` —— 不是冻结的基准，基准还要叠加 zoom/pan）
  反算成相对新窗口的意图并落盘，松手逐像素不跳。反算/重叠判据在 `chartMath.priceIntentFor` /
  `overlapShare`（同 App `ValueRange.intentFor` / `overlapShare`）；新窗口与冻结量程重叠 < 25% 时不钉、
  退回自动适配（宁可跳一下也不能空图）。复位入口（2026-10-26 第四次改）：小标「复位」与双击同一动作 = 横纵缩放全清 + 回最新价；`mm.chartView` 不再存 rightOffset，换标的回最新价、切周期纵向只重定 pan（`pricePanCenteringOn`）不动倍数。
  ⚠️ 别把冻结值当「显示量程」直接反算 —— App 端第一版就栽在这，松手会变成自动适配。
- 实测（`.workbuddy/tmp/verify-chart-pan-pin.mjs`，无头 Chrome + CDP 真拖动，**9/9**）：判据取**主图网格线行号**，
  不哈希右轴刻度文字（那枚「最新价」牌会随实时行情跳字，与纵轴无关，第一版就被它污染成假失败）。
  修复后拖动 13 帧行号恒定、松手同一哈希；`mm.chartView` 的 `rightOffset` 3 → -24、`visibleBars` 不变、
  `priceZoom/pan` 已钉住；点小标只清纵向、双击回默认。旧行为对照（临时去掉冻结再跑）：14 帧出现 3 种行号
  （`[76,193,310]` → `[75,195,314]` → `[68,135,202,269,336]`），证明用例有区分度。纯函数 30 条见
  `check-chart-pan-pin.mjs`。

## 悬浮窗断联遮罩（2026-10-14 新增）
- 用户需求原文：**「当 api 断联时，桌面端的悬浮窗的数字就卡住了，用户不知道，还以为价格没变；
  断联时遮罩层遮住整个悬浮窗，显示已断联」**。
- 成因：`useTickers` 的 `poll()` 全败时对某一格是**什么都不做**（`r.status !== 'fulfilled'` 直接 `return`），
  于是行里留着上一次成功的价 —— 轮询照跑、界面纹丝不动，看着就是「价格没变」。
- 实现（3 处）：
  - `hooks/useTickers.ts`：`online` 从「一拍定生死」（原 `setOnline(okCount > 0)`）改成
    **连续 `OFFLINE_MISSES = 2` 拍全败才翻 false**，任一拍有成功立刻回 `true`（**恢复不设门槛**）。
    单拍失败多半是丢包 / 限频的抖动，一拍就翻会让遮罩「闪一下又撤」。换数据源清空 miss 计数；
    自选为空仍保持 `online = null`（「没东西可轮询」不是断线）。主窗顶栏那枚「断线」圆点共用这个值，
    所以它也一起从「瞬时」变成了「确认后」（1.2s 一拍 ⇒ ≈2.4s，比原来更稳）。
  - `MiniApp.tsx`：`online === false` 时渲染 `.mini-offline`（`role="status"`，红点 + 「已断联」）。
  - `styles/theme.css`：`.mini` 加 `position: relative`（遮罩的定位上下文；它自己的 `overflow: hidden`
    顺手把遮罩四角裁成面板圆角）；新增 token `--scrim-mini` = `rgba(20,22,25,.96)` / `rgba(255,255,255,.96)`。
- ❗**这块遮罩必须「近乎实底 + blur」，不能沿用 `--scrim-chart` 那层 0.5 半透明**：图表底下是骨架（该透出来），
  悬浮窗底下是**冻住的旧价** —— 透出来就会被当成现价读，那正是这次要治的病。实测 0.94 时旧价仍有可辨鬼影
  （见 `mini-offline-2-offline.png` 那版），抬到 **0.96 + `backdrop-filter: blur(2px)`** 才彻底糊掉。
- ❗**遮罩 `pointer-events: none` 是刻意的**：面板级的点击 / 右键 / 拖窗口都挂在 `.mini` 上，事件照旧冒泡 ⇒
  断联期间点一下仍然是「换到主窗」（正好去看连接态 / 换数据源），右键仍是宿主那枚「隐藏悬浮窗」原生菜单，也还拖得动。
- ⚠️「盖满整块面板」的几何口径是**面板内框**：236×54 的面板 ⇒ 遮罩 `{x:1,y:1,w:234,h:52}`。
  绝对定位的 `inset: 0` 相对**内边距盒**解析，所以 1px 边框留在外面（面板轮廓仍看得见，这是想要的）——
  拿外框去比会差 2px，别据此以为「没盖满」。
- 实测：`.workbuddy/tmp/verify-mini-offline.mjs`（无头 Chrome + CDP，`#/mini` 真页面 + 真 Gate 现货价，
  `Network.setBlockedURLs(['*gateio*'])` 断网）。**28 条全过**，关键几条：遮罩出现时行内价格与在线时**逐字相同**
  （证明「数字确实冻住、遮罩盖的就是它」）；断网后 **5.7s** 出遮罩、放行网络 **2.8s** 撤（一拍即恢复，不要额外确认）；
  面板中心 `elementFromPoint` 命中的仍是 `.mini-row`（点击语义没被遮罩吃掉）；空列表 + 断网 12s 不误报；
  深浅两套主题各取各的底色。
- ⚠️ 写这类脚本的两个坑（已写进脚本注释）：
  - **`Page.navigate` 回同一个 URL 不会重载**（含 `#/mini` 属于同文档导航）⇒ 换场景只能 `Page.reload`。
    第一版深色那轮因此读到上一轮的 `data-theme`，表现为「深色断言失败」，其实代码没问题。
  - **vite 只绑 `localhost`**（本机 `localhost` 解析到 IPv6 `::1`）⇒ 探 `127.0.0.1:5198` 会 connection refused，
    看着像「dev server 没起来」。一律用 `localhost`。另外**冷启动首帧要 30s 上下**（依赖预打包），
    首次导航的预算给到 120s，后面的 reload 都命中缓存、几秒就绪。

## 指标与副图的选择（0.1.11 起持久化）
- `lib/indicatorPrefs.ts`：`mm.indicators` = `{ ma: number[]; boll: boolean; panes: SubPaneKind[] }`。
  `parseIndicatorPrefs` 按支持集过滤（`MA_CHOICES` / `SUB_PANE_KINDS`，去重排序）、认不出的静默丢 ——
  与 `lib/intervals.ts` 同一套「解析即过滤」。`ChartView` 里**一个** `prefs` state 管三样（挂载读一次 +
  effect 落盘），别再拆回三个 useState。
- 语义没变：MA chip 切 `prefs.ma`、BOLL 切 `prefs.boll`、副图组切 `prefs.panes`；panes 按 `SUB_PANE_KINDS`
  目录顺序存，不按点击顺序。出厂 = **裸 K 线**（一个都不叠）；这是「怎么看图」与标的无关 ⇒ 全局一份。
  0.1.16 起支持集多一枚 `OI`（见下节）—— 解析按支持集过滤 ⇒ 旧落盘零迁移、新值自动放行。

## 持仓量副图（OI，0.1.16，2026-10-07 新增）
- **永续专属、且只有四家源有历史**（用户拍板：有持仓量的源才亮这枚 chip，其余置灰并说明）：币安同构 /
  OKX / Bybit / Gate；其余五家方言 `openInterest = null`（Bitget / MEXC / Hyperliquid / HTX / Bitunix ——
  Hyperliquid 的 `metaAndAssetCtxs` 只有当前快照、没有历史序列，其余四家未核实）。规格
  `lib/dialects.ts::OpenInterestSpec` —— **与 K 线 period 表分开的两张表**
  （OI 支持面窄得多，别并进 `intervalLadder`）：
  - 币安同构：`/futures/data/openInterestHist`（与 fapi 同域、**不同前缀**），`sumOpenInterestValue`
    即美元名义值；5m…1d，上限 500、深度约 30 天。
  - OKX：rubik `open-interest-volume?ccy=BTC` —— **按币种聚合全站合约**（不是单合约）；行 `[ts, oi, vol]`；
    ⚠️ `limit`/`begin` 改不动条数，窗口固定 ~575 点（5m ≈ 2 天）；周期只有 5m/1H/1D。
  - Bybit：`/market/open-interest`，`openInterest` 是**基础币口径**（BTC ≈ 5.8 万，对照 tickers 的
    `openInterestValue` ≈ ×现价）⇒ `baseCoinValue: true`，对齐时乘该根收盘价折美元；上限 200。
  - Gate：`contract_stats` 的 `open_interest_usd`（时间**秒**，解析转毫秒）；周期含 1m，上限 1000。
- **取值统一折美元名义值**；取数周期 = **不超过图周期的最大原生周期**（`lib/api.ts::oiBaseFor`；全比图粗
  时取最细的，如 1m 图碰 OKX 的 5m 表）；点数按 `HISTORY_BARS`(300) 根图内 K 线倒推
  （`needed = ceil(300 × 图周期 / 原生周期)`）。现货与无 OI 的源直接拒绝（抛错，上层归 null）。
- **对齐 = 前向填充**（`lib/chartSeries.ts::alignOpenInterest`）：每根取「时间 ≤ 其开盘时间」的最新采样，
  采样之间的阶梯保持、不插值，序列开始前的根 NaN（不拿未来值回填）；Bybit 基础币口径在这步折美元。
- **副图**：`buildSeries` 出 `title: '持仓量'`、readout `持仓量: 4.15B`；纵轴刻度走 `formatCompact`
  （`KlineCanvas` 里 `pane.kind === 'VOLUME' || 'OI'` 共用 K/M/B 缩写分支）。
- **chip 门控**：`oiSupported = market === 'FUTURES' && dialect.openInterest != null`；不支持时 `disabled`
  + title 写原因（现货「现货没有持仓量（永续专属）」／其余源「<源名> 没有持仓量历史（Gate / 币安系 /
  OKX / Bybit 有）」）。桌面有 hover，置灰 = 点不动（App 的两端差异见 android.md）。
- **取数**：`oiSelected && oiSupported` 才起 **10s** 轮询（`OI_POLL_MS`）整段重拉；不满足 → `setOi(null)`；
  换标的/周期先清旧序列**再**取（上一段的持仓量画在新 K 线上是错线）。**取不到整块不画**（无空板、无弹错）。
- 验收：`verify-open-interest.mjs` **58**（node 真接口：四家 parse 喂 /tmp/oi-captures 真实响应逐点核 +
  URL 逐字符 + `oiBaseFor` + 对齐/折美元 + 出块与拒绝口径；不带代理 env 时三个需代理的源标 SKIP，
  Gate 直连照跑）· `verify-open-interest-ui.mjs` **28**（无头 Chrome 桩数据端到端：点亮 chip 恰发一次
  请求（URL 逐字）→ 读数带「持仓量: 4.15B」+ 右轴 B 级刻度 → 悬停中部读数随光标那根变（证明按 K 线
  逐根携带、不是只画末值）→ 再点关闭文字消失且 1.5s 零新请求；换 MEXC 置灰 + title 指名四家、
  切现货置灰，均零请求）。

## 界面文案（0.1.11 起全中文）
- 用户要求「页面上所有参数用中文」，但**通用技术指标名保留英文**（MA5/MA10/…、BOLL、MACD、RSI、KDJ、
  DIF/DEA —— 用户在示例文案里自己拍的「基本全中文」）。已改：K 线明细带 `开 / 高 / 低 / 收`
  （`KlineCanvas.tsx::drawCandleRow`，`较上根 ±x%` 不变）；概览四块 `24小时最高 / 24小时最低 /
  24小时成交额 / 24小时走势`；标的后缀 `永续 / 现货`；副图 `成交量` / `持仓量`（`SUB_PANE_LABEL`，读数
  `成交量: …` / `持仓量: 4.15B`）；周期用短单位（见「K 线周期」）。
- ⚠️ 改这些文案会牵动验收脚本的**文本断言**（画布上的字要靠 `fillText` 探针收，见「本地校验」）。

## K 线周期（`src/lib/intervals.ts` = 目录唯一出处）

- ❗**自定义周期只能「聚合」出来**：各家周期是一张固定白名单（实测 `45m`/`2m`/`7h`/`2M` 一律被拒），
  表外的值由**能整除它的最粗原生周期**拼（`aggregate.ts`），因子最小 ⇒ 请求根数最少。
  ⇒ 周期条上的 chip **不再置灰**（原先是「当前源不支持」就灰掉），只在 `title` 里说明怎么拼的。
- `IntervalPanel` **只有一组**（已选），也是**两列网格**，行数减半才装得进弹窗（见「顶栏与交互」里那条弹窗高度规则）。
  ❗**2026-09-29 用户要求去掉两样东西**：① 行上的**拖拽条/抓取把手**（`.iv-grip` 及其 hover/dragging 样式已从
  theme.css 删除，`RowInner` 里也不再渲染）；② 整个 **「未选」分类**（`rest` 列表与 `INTERVAL_CATALOG` 的 import 全删）。
  现在「添加周期」是**唯一**入口，且位置挪到已选列表**下方**。断言见 `verify-intervals-ui.mjs` 的
  `groupCount === 1` / 页面上不出现「未选」/ `gripCount === 0`。
- **已选是「整行直接拖」**（2026-09-29 改）：没有拖拽把手按钮，整行 `cursor: grab` + 画出来的点阵把手
  （`radial-gradient`，别用 `⠿` 这种盲文字符）。超过 4px 才算拖，否则纯点击会把顺序抖一下。
  行上有按钮时 `if (target.closest('button')) return`，别把点击吃成拖拽。
  - **幽灵要 portal 到 body + `position: fixed`**：行是整格宽、抓点常落在左半边 ⇒「贴在指针下」
    必然探出面板右边缘一大截；而 `.up-body` 是滚动容器（`overflow-y: auto` ⇒ 横轴也被算成 `auto`），
    留在里面就被裁掉三分之一**还多出一条横向滚动条**（截图为证）。原地留一个虚线空格
    （`.iv-row.slot`，内容 `visibility: hidden`）⇒ 网格不塌、落点判定与 FLIP 都不用特判。
  - **不要给幽灵加 `scale`**：缩放会挪走 transform 基准点，「抓点钉在指针下」是按左上角算的。
  - **挤动动效 = FLIP**：改列表前按**视觉** rect 拍快照 → 提交后（useLayoutEffect）先 `cancel()` 掉
    自己上一轮的动画再量新位置 → `el.animate` 200ms。先 cancel 才能「从半路接着走」；
    只 cancel 带 `anim.id === 'iv-shift'` 的，别连行上的 CSS 过渡一起掐。被拖那行（空格）**也要动画**。
  - 松手让幽灵 `transition: transform` 飞回格子，别凭空消失；清 state 前用 ref 比对兜住「组件已卸载/又拖了一次」。
- ⚠️ **两列网格里的拖拽落点不能只比 Y**：同一视觉行并排两格、纵向位置完全相同。
  基准取**每格中心**、按阅读顺序比（纵向中心差 < 半格高 ⇒ 比横坐标，否则比纵坐标），
  且**两侧都用「包含」** ⇒ 判据其实是**中点边界**：指针在某格右/下半 ⇒ 落在它后面，左/上半 ⇒ 落在它前面
  （所以「拖到第 2 格中心」= 落在索引 **2**，不是 1；写断言必须按这条来）。
  被拖的那行要排除在判定之外（列表是拖到哪就实时重排到哪，算进去会来回抖）。
  ⚠️ 判定一律用 **`offsetLeft/offsetTop`**，不要用 `getBoundingClientRect()` —— 其它行正在播挤动动画，
  rect 是**动画中途**的值，用它判会来回抖。
- **自定义周期 = 数值 + 单位（分/时/天/月/年）**，不再让用户手打 `45m` 这种字符串
  （`composeInterval(value, suffix)` 取代了旧的 `parseIntervalInput`）。单位表 `INTERVAL_UNITS`。
  口径写死：**月 = 30 天**（对齐各家最粗原生码 `30d`）、**年 = 12 月 = 360 天** ⇒
  `MAX_INTERVAL_MINUTES` 从 43200 抬到 **518400（1 年）**，`LADDER_UNITS` 顶部加 `y`/年。
  「12 月」与「1 年」必然合成同一个 `1y`（和「7 天」→ `1w` 同一条规范化）。`2y` 会被 `minutesOf` 拒掉（越界）。
目录 = **各数据源能力的并集** 15 个（1m 3m 5m 15m 30m 1h 2h 4h 6h 8h 12h 1d 3d 1w 1M），
由用户在「周期」弹窗里挑、排（`components/IntervalPanel.tsx`：已选整行拖排序/`×` 删、下方「添加周期」用数值+单位造、恢复默认），
存 `localStorage mm.intervals`（**有序数组**，`parseIntervals` 过滤认不出的 id ⇒ 老值不会弄崩界面）。

- **0.1.11 周期文案改短单位**：`intervalLabel`（`15m→15分`、`1h→1时`、`1w→1周`、`1M→1月`，`y→年`；认不出的
  原样返回，**不做大小写归一**），周期条 chip / `IntervalPanel` 行 / 聚合 tag（`聚合 15分 × 3`）全走它。
  `intervalNote` = 「短名没说清同一件事才给第二行」：`90分 → 1 小时 30 分钟`，单成分周期返回 `''`
  （`15分` 旁再写「15 分钟」= 说两遍，用户要求砍重复）。`minutesLabel` 保留（完整读数；`intervalNote` 与
  `composeInterval` 的报错文案在用）。

- 用户改的是**列表与顺序**，不是能力：`supportedIntervals(market)` 才是「这家能不能用」——
  永续看当前方言的 `intervalLadder`（不另立一份支持清单，两份必然分叉），现货（Gate）全支持。
  周期条上**不支持的 chip 置灰 `disabled`**；当前周期若变成「不在列表里或不被支持」，
  由一条 effect **回落到列表里第一个可用的**（不回落的后果：`fetchKlines` 直接抛 ⇒ 图是空的而 chip 还亮着）。
- ⚠️ **`1m` 与 `1M` 只差大小写** ⇒ 任何比较都不许做大小写归一化（`1M` = 月线）。
- ❗实测纠正：Gate 的 ladder 原本漏了 `12h`（代码不认 ⇒ 界面把它当「不支持」置灰，实际可用）。
  逐周期打过 `/futures/usdt/candlesticks` 补上 `3m/12h/3d/1M`（`30d` = 1M）；
  **对照**：`7h`/`2m`/`bogus` 一律 400 ⇒ 200 是真的支持，不是宽容取整。
  Gate 现货同理全支持 15 个，只有两个名字不同（`1w`→`7d`、`1M`→`30d`）。
- 验收：`verify-intervals.mts`（18 条纯函数：目录/坏存储值/增删排序/按 ladder 翻译/回落）、
  `verify-intervals-ui.mjs`（36 条真实渲染：默认 8 个 → 添加 2h → 上移 → 关弹窗周期条跟着变 → 刷新仍在 →
  点了 2h 后**拦 fetch 断言真的请求了 `interval=2h`** → 预置 MEXC 源断言 12h 置灰 + 当前周期回落 → 恢复默认）。

### ❗各家周期码是**大小写敏感的白名单**（2026-10-22 Bitget 实测）

**判据：周期码不是「参数」而是「枚举字面量」** —— 写成小写不会报参数错误，而是 **199/200 + 业务错误码**，
前端只看到「没数据」。Bitget v2 `/api/v2/mix/market/candles` 的 `granularity` 白名单原文：

```
[1m,3m,5m,15m,30m,1H,4H,6H,12H,1D,1W,1M,6Hutc,12Hutc,1Dutc,3Dutc,1Wutc,1Mutc]
```

原 ladder 写的小写 `1h/4h/6h/12h/1d/3d/1w` ⇒ 小时及以上**全被拒**
（`HTTP 200 + {"code":"400171","msg":"Parameter verification failed k-line time range should be [...]"}`）。
⇒ 症状极具欺骗性：`1m/3m/5m/15m/30m` 一直好、**小时档从来没成功过**，16 时这类聚合周期（4H 打底）必然失败。
⚠️ 排查口诀：**同一家源「分钟档正常、小时档全空」= 先怀疑周期码大小写**，不要去查网络 / 代理 / CORS。

- ✅ 修好后的 ladder（与 Android `FuturesDialects.kt::BitgetDialect` **两边必须同步**）：
  `1m/3m/5m/15m/30m` + `60:'1H' 240:'4H' 360:'6Hutc' 720:'12Hutc' 1440:'1Dutc' 4320:'3Dutc'
  10080:'1Wutc' 43200:'1Mutc'`。
- ⚠️ **`2h` / `3d` 在 Bitget 没有原生码**（白名单无 `2H`，3 天只有 `3Dutc`）⇒ 120 从 ladder 删掉
  （由 1H 聚合），4320 改指原生 `3Dutc`。别按「看起来该有」补码。
- ❗**粗档一律取 `utc` 变体**：Bitget 非 utc 档按 **UTC+8** 对齐（实测 `1D` 起点 `16:00Z`、`6H` 起点 `10:00Z`），
  而聚合是 `floor(ts/周期)` 分桶 ⇒ **只有 UTC 边界才是 epoch 整数倍**，用非 utc 档拼出来的桶会整体偏移 8h。
  `1H`/`4H` 例外（+8h 是它们的整数倍，边界重合），不必换 utc 变体。
- ⚠️ **Bitget 历史深度另有服务端上限（与 `limit` 无关）**：4H 最多 **540 根**、1D **90 根**、1W **13 根**、
  1M **4 根** ⇒ 约等于只有**最近 90 天**；1H 可 1000 根。粗周期「往更早翻页」会提前耗尽，
  上层按**空页停翻**是正常行为，别当 bug 修。`endTime` 实测有效（能翻旧页）。
- 回归：`desktop/.workbuddy/tmp/probe-dialects-live.mjs`（Node 22 strip-types 直接 import `dialects.ts`，
  **真接口**逐周期断言 URL/解析）。跑法
  `NODE_USE_ENV_PROXY=1 HTTPS_PROXY=http://127.0.0.1:7897 node --experimental-strip-types
  .workbuddy/tmp/probe-dialects-live.mjs`，`ONLY=BITGET,BYBIT` 可过滤；**POST 必须带 `content-type`**
  （否则 Hyperliquid 回 415）。⚠️ 本机 `api.bitget.com` 直连不通（curl exit 35），**必须走 7897 代理**。

## 价格告警（`src-tauri/src/alert.rs` + `hooks/usePriceAlerts.ts`，2026-09-30 新增）
宿主只出**节拍**与**通知通道**两样，其余（告警线、取价、穿越判定、文案）全在前端 —— 线存在 localStorage、
取价要过 `lib/dialects.ts` 那六家盘口的 URL 构造与解析，判定挪去 Rust 必然分叉。
- **节拍必须在宿主**：主窗点关闭是收进托盘，窗口一隐藏 WebView2 就把网页定时器当后台页节流 ⇒ 前端轮询会漏报。
  `alert::start()` 起线程每 **5s** `emit_to("main", "alert-tick", ())`；实测隐藏期间 13 拍间隔 `5000±1ms`。
- **只在主窗挂** `usePriceAlerts`（App.tsx）：悬浮窗是第二份 React 实例，两边都跑会一次穿越弹两条通知。
- `judgeTick` 是纯函数（`lib/priceAlerts.ts`）：首拍**静默建档**（不报开局就在线外的那些线），之后只在**真穿越**时报；
  线自带 `alert` 开关，未开的不参与判定。`busy` 重入锁：慢网里一拍没跑完就跳过下一拍，免得同一穿越报两遍。
- **通知走 notify-rust 直连**（不是 `tauri-plugin-notification`）：后者把 `show()` 的 Result 丢掉，
  Windows 上弹不出来也**静默不报错**；且不显式给 AUMID 时 dev 进程的通知会被系统收下、**横幅不弹**
  （Windows 比的是「进程 AUMID == 已注册 AUMID」）。现在显式 `app_id(identifier)` + `setup` 里
  `SetCurrentProcessExplicitAppUserModelID(bundle identifier)` ⇒ dev 与安装版同一条路径，错误如实回抛。
- ❗**macOS 首条通知弹「Where is use_default?」定位选框（2026-10-07 修）**：mac-notification-sys 0.6.15
  发**本进程第一条**通知前，拿字面量 `"use_default"` 当应用名跑 AppleScript（`get id of application "use_default"`）
  找 bundle id（`ensure_application_set`）——系统里没这个 app，macOS 26 就把应用定位选框弹到窗口上、
  **通知要等选框关掉才发**（AppleScript 在投递之前）。修：`setup` 里先 `notify_rust::set_application(identifier)`
  把库内 `Once` 占掉（`alert::claim_notification_identity`，原 `claim_app_user_model_id` 并入同名多平台分支），
  AppleScript 永不跑；横幅归属/图标才是 MarketMonitor（不认领时库的兜底是 Finder/Terminal）。
- 文案按方向分「上破/下破」（`usePriceAlerts.notify()`），宿主不参与措辞。
- ❗**0.1.16：穿越除系统通知外还推 webhook**（设置 → 告警通知页，`lib/webhooks.ts` + `components/WebhookSection.tsx`）：
  `notify()` 里同步调 `sendAlertWebhook(「标的 方向 价（现价 …）」)`，**fire-and-forget 不 await** ——
  对端慢/挂不许拖住 5s 的判定节拍（结果落 `last`，设置页看得见）；**不重试**（隔夜补发一串过时穿越比
  少一条更糟，系统通知已报过一次）。只发 https（宿主 `market_request` 也只放行 https）、只认
  `POST {"message": …}`（notify_hub 的 hook 约定，QQ 里的标题由那边 key 名定）；空着/不合规的地址行
  不是目的地、直接跳过。存储 = `mm.webhooks`（`WebhookEndpoint[]`，**默认空表** ⇒ 不配就与从前一样）；
  行底显示「测试 / 上次告警 14:32 已送达或失败：…」，**改地址顺手清 last**（换了一条路，旧结果不再
  代表它）、改名字保留；「测试」按钮同步等结果并把整条短句落 last。
- ⚠️ 右键**一律弹自绘菜单**（`ChartMenu.tsx`，见 0.1.10 更新），「加告警线」是菜单第一项。

## 悬浮窗显示列表独立（`mm.miniWatchlist`，2026-09-30 新增）
> ❗**0.1.16 更新**（2026-10-07，用户拍板「把悬浮窗列表也挪到设置里，且改成搜索添加，不再使用
> 当前的自选列表」）：列表与自选**完全脱钩**（下面「自选的一个子集」「删自选时同步剔掉」全部作废）——
> - 入口 = **设置 → 悬浮窗**（`MiniListSection.tsx`，拖拽排序复用 `hooks/useDragSort.ts`，ghost portal
>   到 body）；顶栏那个从自选里勾选的弹窗 `MiniListPanel.tsx` **已删**，别再去 import。
> - ❗**2026-10-07 二次改版（用户拍板）：页面左右两栏** —— 左「显示中」列表（顺序即面板顺序、
>   整行拖动/↑↓ 微调/× 摘掉），右「搜索添加」（输入框 + 结果）。两栏 `.mini-split`/`.mini-col` 等宽，
>   `.mw-scroll` 封顶 240px（列表与结果同高；旧 `.ms-results` 280px 覆盖已删）。
> - 搜索是**两市场混搜**（`lib/search.ts::rankAcrossMarkets`：匹配分层 → 计价币 → 字母序 → 给定市场
>   顺序、合约在前；**不置顶自选、不算成交额** —— 悬浮窗面板本就两市场混排，只搜一边还得先想
>   「它在哪个市场」；结果行带**永续/现货**胶囊区分同名标的）。**键盘**：↑↓ 循环高亮（`active` 下标，
>   与主窗搜索下拉同款无高亮规则：↓ 从第一项、↑ 跳末项；`scrollIntoView({block:'nearest'})`），
>   **Enter 加「高亮那条」**（没高亮时退回「加第一条未加入的」）；高亮 `.mw-row.pick.active`
>   （同 `.sr-row.active` 底色）、行 `onMouseEnter` 设高亮、结果区 `onMouseDown preventDefault`
>   保输入框焦点。点结果行仍按整行语义 添加/摘掉，已在列表的显示 ✓、再点摘掉；列表内 × 移除、
>   整行拖动排序（也可 ↑ ↓）。
> - `readMiniWatchlist()` **不再按自选过滤**：没存过 `mm.miniWatchlist` 的机器第一次读会**拷一份
>   当前自选**当出厂值（升级/首装面板内容不变，之后两边各自增删、互不影响）；**存过就是真相
>   （空列表也算）**、坏数据按「没存过」重拷（与 `useWatchlist` 落盘口径一致）。
> - 连带：迷你列表行可以不是自选标的 ⇒ 主窗轮询源从 `marketItems` 换成 **`tickItems`**（`App.tsx`，
>   选中项不在自选时并进 `useTickers`/`useSparks`），否则点行切过来标题价与迷你走势是空的。
> - 验收 `.workbuddy/tmp/verify-mini-list.mjs`（node **15**）/ `verify-mini-list-ui.mjs`（无头 Chrome
>   **40**：含两栏几何、↑↓ 高亮循环 + Enter 加高亮那条、顶栏合并按钮三态；截图 `mini-list-*.png`、
>   `n0/n3/n4/n6-*.png`）。
>
> 以下为 0.1.16 前的旧口径（均已作废）：
悬浮窗显示的是**自选的一个子集**，与自选列表同表混排但**单独一份存储 + 单独排序**（数据在 `useWatchlist`，
UI 在 `MiniListPanel.tsx`【已删】，拖拽排序抽成 `hooks/useDragSort.ts`）。
- 两条拖拽语义**不同**：侧栏（自选）只在本市场内动；悬浮窗弹窗里是**整行跨市场混排**排序。
- 进 `mm.miniWatchlist` 的键与自选同形（`市场:标的`），删自选时同步剔掉。

## 画线（`src/lib/priceLines.ts` + `src/lib/trendLines.ts` + `hooks/useDrawings.ts`）
> ❗**选中态没有 ✕ 按钮**（2026-11-21 用户：划线区尾巴上那枚 ✕ 多余）：退出选中只有两条路 ——
> ① 图上**空白处点一下**（`KlineCanvas.onPointerDown` 里，放在 `belowMain` 判断**之前**，所以主图空地 /
> 副图 / 时间轴 / 右侧价格轴留白都算空白 —— 旧版只认主图空地，点副图与时间轴是直接 return，就「点了没反应」）；
> ② 按 **Esc**（document 级监听，备注框用 capture 阶段 stopPropagation 优先吃掉自己的 Esc）。
> 划线区里「划线 59188.52」那枚 `draw-target` 标签的 title 是唯一的文字提示，别再往回加按钮。
> ❗**0.1.10 更新**：右键**一律弹 `ChartMenu`**（空白处「设成告警线 / 画一条水平线」、线上「取消这条告警 /
> 删掉这条线」、直线上「删掉这条直线」、纵向刻度被拖过再加「复位纵向刻度」），下面的「不弹自绘菜单」已作废。
> 菜单能自绘是因为**主窗有 1024×680 的底**、画布不是整个窗口，贴边翻得回来；悬浮窗那边仍只能走原生 popup
> （就一块面板，浮层必被窗口边界裁掉）。

> ❗**0.1.10 更新**：指标/副图/画图**另起一行**挪到周期行**下面**（`ChartView` 里第二个 `.interval-bar`，
> 两行都在 `.bar-stack` 内），仍然每行只展开当前一组；挪行是为了让「选周期」和「选指标」在视觉上分开。
> 图表纵向几何（上文的 `chartHeights`）因此多了一条工具条的高度 —— 改工具条高度等于改可视高。

> ❗**0.1.11 更新**（2026-09-30 用户拍板「移除画图和后面的选择，直接在右键菜单里做，右键菜单也添加清空」）：
> **工具条上的「画图」整组拿掉**（`直线` / `锁定` / `清空 N` 三个 chip + 手势提示全删），第二行只剩
> 指标 / 副图 / 条件性的 `告警 N` 读数（`.bar-label.alert`，只说「有几条告警线在盯着」）。
> 所有增删改一律走**右键菜单**（`ChartMenu.tsx` 是画线上唯一入口）：空白 = 设成告警线 / 画一条水平线 /
> **从这里画直线**；线身 = 设(取消)告警 / 删掉这条线；直线线身 = 删掉这条直线；一律附一条
> `清空全部画线`（右侧报总数，一条都没时不出现）。⇒ **画布对已有的线是只读的**：没有抓取、没有拖动，
> 光标不再有 grab/move/ns-resize（只剩「复位小标」给 pointer），`mode` 只剩 `'none' | 'pan'`。
> 起笔 = 菜单里「从这里画直线」把键点落成 `TrendSeed{anchor,seq}`（**seq 递增**才好重复触发同一点），
> 之后鼠标动 = 预览虚线、左键落第二点成线、Esc / 右键撤销这一笔（右键撤销排在「线身命中」之后 ——
> 落在线上时右键仍是操作那条线）。「从这里画直线」不再需要「画线开关」这个状态，`drawTool` / `trendArmed` 全删。
> 验收 `.workbuddy/tmp/verify-draw-menu.mjs`（**无头 Chrome，PASS 71/71**：工具条无「画图」字样、
> 空白菜单三条、单击/拖拽画布不落线、预览/Esc/两点成线、**按在线上拖 = 平移画布且落盘逐字节不变**、
> 刷新落盘、清空两种线一起清）。`movePriceLine` / `moveTrendLineBy` / `moveTrendAnchor` 三个写操作
> 从 `useDrawings` 摘掉（库里的纯函数留着，`.mts` 验收还在用）。
> ⚠️ 右键菜单是**自绘 HTML**（`createPortal` 到 body、`position: fixed`、z 62）：主窗有 1024×680 的底，
> 贴边能翻回来；悬浮窗那边才非得走原生 popup（那块面板一整块就是窗口）。

> ❗**行情线的粗细只有一个出处**（2026-11-21 用户「当前价格线和划线都太粗」）：`KlineCanvas.tsx` 顶部
> `W_LAST_PRICE = W_DRAW_LINE = 1.5` + `LAST_PRICE_DASH = [4, 3]`（2px 时代是 `[5, 4]`）。最新价虚线、水平线、
> 告警线、两点直线、直线预览、选中端刻度**全吃这两个常量**（它们必须同粗：对价靠的就是这一层参照）；
> 以后调粗细只动这两行、别在各绘制分支里塞魔数。历史：2026-11-15 从 1 → 2（「1px 压在 K 线上看丢」）→
> 2026-11-21 收回 1.5。对照：均线 1.5、十字光标 1.5、可见区间极值 1。
> ⚠️ 画布按 `devicePixelRatio` 缩放 —— 2 CSS px 在 150% 屏上是 3 个物理像素，别按屏幕像素直觉估这里的数。

> ❗**右轴不再单独占一列，价签浮在图上**（2026-11-21 用户两轮口径：
> ① 「这个线如果没有价格签，也应该是贯穿图表的」→ ② 「右侧不再空出一块放价格签，将图表填充过来，价格签是悬浮在图表上」）：
> 早先 `plotW = cssW - AXIS_W`（`AXIS_W` 已删，只剩 `chartLayout.AXIS_GUTTER = 2`），右轴 58px 那列是价签的地盘，
> 于是「把某条线的价签关掉」之后右侧空出一截、线像被剪断（第一轮就是这么报的）。
> 现在：**绘图宽 = 画布宽**（`KlineCanvas` 的 `plotW` 与 `geom()` 一起改），网格 / 蜡烛 / 划线 / 最新价线一律铺满；
> 价签改成**右对齐、贴画布右缘**（`drawBadge`：`left = max(0, cssW - AXIS_GUTTER - w)`），实底牌压在最右几根蜡烛之上，
> 线的末端被牌子盖住 ⇒ 看着仍是「接着的」。副图刻度同理改为 `textAlign='right'`、`cssW - AXIS_GUTTER - 2`
> （刻度没有底牌，淡字压在柱子上，币安 / TradingView 窄屏的取舍）。
> 附带收益：**没有价签的划线天然贯穿到底**，早先那段「裁剪之外再补一段 `plotW→cssW`」的补丁连同选中刻度的搬迁一起删了
> （`plotW` 就是 `cssW`，右端刻度 `plotW - 1` 本来就在边缘）。
> 验收 `desktop/.workbuddy/tmp/verify-float-badge-cdp.mjs`（17 条全过）：钩 `moveTo/lineTo` 取最后一帧的水平线段 ⇒
> 铺满整宽的横线 ≥ 2 条、`cssW-58` 附近没有任何收住的残留；`getImageData` 读像素 ⇒ 价签在最右 8px 处 y±4 都是牌子色
> （实底），关掉价签后 y±4 变透明、y 上仍是线色，再打开又回来。实测牌子 `left 1314.5 / right 1371.5`、
> 距画布右缘 **2px**、文字最右 1366.5（离牌边 5px）—— 曾经用 4 倍放大截图肉眼判断「文字被裁」，其实是错觉，**以像素为准**。
> ⚠️ 旧脚本 `verify-badgeless-line-cdp.mjs` 的断言（`plotW = cssW - 58`、补段存在）随这次改动一并作废，别照着它改；
> 现役的是上面的 `verify-float-badge-cdp.mjs`。
> ⚠️ 开关类 chip 的 `aria-pressed` 要等 React 重渲才更新 —— CDP 里 `el.click()` 的返回值是**点之前**的状态，
> 断言别写成 `=== 'true'`（会假失败）。
> Android 侧仍留着右侧价签列（源码里没有 `showBadge`，也没有「关掉价签」这个动作），要不要一起改成浮动牌另说。

> ❗**画线的编辑入口只有把手，线身一律只负责「选中」**（2026-11-21 用户「上下移动图表，直线穿过的位置变了」）：
> 根因是**水平线与趋势线在屏幕上都是贯穿全宽的**，`LINE_HIT_PX`(4px) 的线身命中带等于把画布横切成一条带子；
> 而当时的口径是「已选中 + 按在线身 = 拖动这条线」，于是上下平移图表时起手压到线就把线拖走了。
> 实测（CDP 1440×900）：线上按住往下拖 120px，线价 `57500 → 56288.84`，`pricePan` 一格没动（图表根本没动）；
> 未选中时同一手势只选中、图表同样不动 ⇒ 用户以为「拖了没反应」，再拖一次就出上面那一幕。
> 现在 `KlineCanvas.onPointerDown` 分四段：① 水平线两端把手（`PRICE_HANDLE_INSET=8` / 命中 7px，选中后才画）→ 改价；
> ② 趋势线端点把手 → 改角度（原有；未选中时这一下只选中）；③ 选中那条趋势线的**中点把手**（`trendMidHandles`）→ 整体平移；
> ④ 线身命中（含未选中）→ 只 `onSelect`，**落点继续走 pan**（`hitAnyLine` 标记保证「点线选中」不被紧跟的「空白即取消选中」抹掉）。
> 把手视觉：半径 3.5 + 1px 描边压在黄色画线上几乎看不见（6 倍放大截图实证），改 **4.5 + 2px 纸色描边**（`drawTrendHandle` 多一个 color 参数）。
> 验收 `verify-drag-safe.mjs`（8）+ `verify-handles.mjs`（6）全绿；回归 13+5+17+23。
> ⚠️ `verify-float-badge-cdp.mjs` 的探测点 `cssW-8` 正好是右把手中心，已改 `cssW-30`（否则「牌子已撤」假失败）。
> ❗Android 端**尚未同步**这套口径（`KlineChart.kt` 与全屏划线的「抓线拖动」仍是老路，触摸下同样会误拖）。
>
> ❗**2026-11-23 改口径：中点把手删掉，整根平移改「按住线身」**（用户「直线中间的点去掉，点其他两点之外就能平移」）。
> ③ 变成「选中那条直线的**线身**」：`clipLineToRect` 裁出可见段 → `onTrendBody(seg, x, y)`（`TREND_BODY_GRAB_PX = 8`）
> 命中即 `mode='trend-body'`；② 仍是两端把手改角度（先判，端点在带里）。`trendMidHandles` 与中点那枚
> `drawTrendHandle` 一并删除（它落在两锚点像素中点、常是屏幕正中，既挡读数又抢「中央上下拖=调量程」的起手位）。
> 未选中/别条的线身仍是「只选中 + pan」。Android 同步同口径（`onTrendBody`，`TREND_BODY_GRAB = 10dp`）。
>
> ❗**2026-11-25 再改一步：直线线身「按下即抓」，不再要求先选中**（用户「桌面端直线不能随便平移了，需要抓点」）。
> 前一天的口径是「先点一下选中 → 第二下才拖得动」，手势上就是抓不住 ⇒ 用户以为只剩两端把手能动。
> 现在 `onTrendBody` 换成 `findTrendBodyGrab(segments, rect, x, y)`（返回最近一条的下标，内部 `clipLineToRect` +
> `distanceToSegmentPx`，带宽仍 `TREND_BODY_GRAB_PX = 8`）：命中就在**同一个 pointerdown 里**既 `onSelect` 又进
> `mode='trend-body'` —— 按下去不动就是纯选中，一动就整根平移。步骤 3 从「只看已选中那条」放宽到**所有直线**
> （`nearestTrendBody` 现在只剩双击「点在选中线上」这一处判据用）；水平线仍是老口径（线身只选中、落点继续 pan）。
> 空闲光标也换成同一判据（`findTrendBodyGrab`），承诺「这里能抓」必须与真命中带一致。
> 验收：`.workbuddy/tmp/verify-trend-body-grab.mjs` 13/13（未选中按住线身横拖/竖拖 = 两端同位移、单击只选中、
> 离线 45px 横拖只平移画布、锁定后拖不动）；回归 `verify-draw-zone.mjs` 里水平线那几条仍按老口径通过。
> ⚠️ 该脚本 5 条 FAIL 是**陈旧断言**（✕「取消选中」按钮 2026-11-21 已删、`document.querySelector('.interval-bar …')`
> 命中的是另一条 bar、价位标签只留两位小数），与本次改动无关。
> ❗Android 端已于 **2026-11-25 同步**这一条（`trendTouchAt` + `pendingTrendBody`，0.9.83）：
> 差异只有一处 —— App 的十字光标靠长按，所以线身抓取**延迟到走满 slop 才真拖**
> （桌面是 down 即进 `trend-body`；桌面十字光标是悬停，没有这个冲突）。详见 `android.md` 同名小节。

> ❗**蜡烛实体的宽度只有一个出处**（2026-11-21 用户「缩放时 K 线会贴在一起」）：`chartMath.candleBodyRect(centerX, slot)`。
> 旧公式 `Math.max(1, Math.round(slot * 0.66)) | 1` 在槽宽 3~7px 时算出 3~5px —— 占去槽宽的大半，
> 相邻两根只剩零点几像素，整排糊成连续色带。新规则：
> ① 上限 `floor(slot) - 2`（**名义 2px 的缝**：抗锯齿两侧各吃约 0.5px，实测只剩 1px，给 1px 等于没有）；
> ② **宽度恒为奇数、左缘恒为整数**：向上取一档奇数，放不进上限就往下取一档（`wanted|1` → `(wanted-1)|1`），
>   于是柱心恒等于 `round(x)+0.5`，与 `vline` 的影线严格共线。
> ⚠️ **别为了「留缝」放弃奇数**（2026-11-21 白天就是这么写的，当天晚上被用户带图打回）：偶数宽的中心只能落在
> 整数像素边界上，与影线差半像素；窄槽再叠 `round(centerX - w/2)` 的取整，**在 x 的小数部分 ≥ 0.5 的那一半相位上会差整整 1px**，
> 平移时就是「芯一会儿偏左一会儿偏右」。冲突时**让宽度、不让对齐**（密区最多细 1px，肉眼看不出来）。
> `BODY_SHARE = 0.58`（原 0.66）。主图蜡烛与成交量副图共用这一个函数。
> 实测（`desktop/.workbuddy/tmp/verify-candle-gap.mjs` 117 条 + `verify-candle-align-cdp.mjs` 钩 `fillRect`/`moveTo` 查共线）：
> 槽 3.4px → 柱 1px/缝 2.4；槽 4.6px → 柱 3/缝 2；槽 7px → 柱 5/缝 2；槽 24px → 柱 15/缝 9。
> 真界面三档（默认 / 中位宽 41px / 中位宽 7px）每个实体中心都精确等于本帧影线 x（容差 0.01px）。
> **Android 不适用**：Compose 用浮点绘制，影线与实体共享同一个浮点中心 x，天然共线（`candleBodyWidth` 只管留缝）。
> ⚠️ 别用「一行像素 run-length」验这个 —— 最新价虚线是 dash `[4,3]`（周期正好 7px），
> 它横贯全宽、色段数常常比蜡烛行还多，量出来永远是「段宽 6、间距 7」。勾 `fillRect` 才是准的。


> ❗**2026-10-03 更新**（用户拍板：右键菜单加「锁定/解锁全部画线」；**粒度 = 整张图一个开关**（该标的的
> 水平线+直线一起，明确否掉逐条锁）、**默认解锁**）—— 对上面「画布只读」的**有约束回退**：解锁时可拖、
> 锁定时拖不动；锁**只管「拖」**，删线/告警/清空/画新线照旧。
> - `lib/linesLock.ts`：`mm.linesLock` = `Record<string, true>`，**只存 `true`**、键不存在 = 解锁（默认解锁 ⇒
>   老数据零迁移）。`withLinesLock(store, key, locked)` 解锁即删键；作用域与画线同键（`市场:标的`）。
> - `useDrawings`：增 `linesLocked` / `setLinesLocked` + 拖动三 API（`movePriceLine` / `moveTrendBy` /
>   `moveTrendAnchor` 重新接线到库里那三个纯函数）。`ChartMenu`：`drawingCount > 0` 才给这条
>   （没线可锁不出现），文案随 `linesLocked` 翻转；`MENU_H` 168 → 200。
> - `KlineCanvas`：`mode` 恢复 `'trend-anchor' | 'trend-body' | 'line'`；按下时抓取优先序
>   把手(6px) → 线身(4px) → 水平线(4px)，**整段（含空闲光标 grab/move/ns-resize）当且仅当 `linesLocked` 跳过**；
>   锁定时落点是「拖画布」（平移照旧）。把手（端点小圆点）只在解锁时画 —— 0.1.12 那条「不给能抓的错觉」就是这条。
>   拖动位移按**当前映射**换算（线身：`timeAtIndex(indexOfX(x))` 之差 + `priceOfY` 之差；端点/水平线：绝对定位），
>   指针坐标先夹进主图（甩出画布锚点不飞）。拖动重画走「state → props → modelRef → 绘制 effect」，拖拽分支不直接 draw。
> - 验收 `npm run build` 绿 + `.workbuddy/tmp/verify-lines-lock-drag.mjs`（**无头 Chrome，36 条全 PASS**）：
>   拖水平线改价落盘 → 锁后无提示/拖不动（pricePan 动了 = 落点退回拖画布）→ 解锁又能拖；直线端点 grab /
>   线身 move / 平移两端 t 同增（增量 = 80px 折算，半根容差）/ 拖端点 a 不动 b 随指针；把手黄色像素差分
>   （解锁 198 / 锁定 127）；锁定期两次拖尝试后双击复位；无页面 JS 报错。
> ❗**0.1.16（2026-10-07）菜单条目分两组、中间加分隔线**（用户拍板「画图和全局的清空、锁定复位，
> 中间进行分隔，方便区分」）：上组 = **落点动作**（对光标下那条线/那个价位），下组 = **全局动作**
> （锁定/解锁全部画线、清空全部画线、复位纵向刻度 —— 对整个标的生效）；两组都非空时中间插一条
> `.chart-menu-sep`（1px `var(--hairline)`，`role="separator"`）。拼装 = `Row = Item | 'sep'` +
> `actions`/`globals` 两个数组、条件插 `'sep'`（渲染对 `'sep'` 出 `key="sep"` 的 div）；`MENU_H` 200 → 208。
> 混排时容易误以为清空/复位也跟落点绑定，这条线专门把两类分开。验收 `.workbuddy/tmp/verify-menu-sep.mjs`
> （无头 Chrome **14**：无线时无 sep、有线后恰有一条、全部落点条目在 sep 前/全局在后；`menu-sep-*.png`）。
> ❗**右键落点先钉十字光标**（2026-10-02）：`onContextMenu` 里先把 `crossRef.current` 钉到这一下右键的
> `{index, y, onBar}`（与 `pointermove` 同一套算法）并 `draw()`，之后才判命中、才 `priceOfY(y)` 算菜单价 ——
> 菜单里的价和图上那枚价格标必须是**同一个 y** 出来的。光标跟着 `pointermove` 走，而右键事件的坐标可能和
> 最后一次移动差一个物理像素（Retina 上就是半个 CSS 像素），这个刻度下足以差出 6 个价格单位
> （菜单 3853.37 / 标 3847.10，用户截图报的就是这个）。验收脚本扩到 **78 条**：第 9 节用合成
> `contextmenu` 事件「hover 一处、落点漂 3px」验价格标跟着落点走、且漂移与不漂移两帧**逐像素相同**。
> ❗**0.1.8 更新**（`desktop-v0.1.8`）：指标条改**四格单选**（周期/指标/副图/画图，`ChartView` 的 `BAR_TABS`），
> 每行只展开当前一组，1280 宽不再折行吃图高。画线工具（水平线/直线）收进「画图」格，进那一格才能动线、
> 离开即退回水平线；**那把全局锁 `mm.priceLineLock` 整个删了** —— 「能不能改线」和「选在哪一格」是同一个开关，
> 留两层反而误导（chip 亮着、图上一片死寂）。所以下文凡提「锁 / 锁定 chip / `locked`」的都已作废。
> 验收 `verify-trend-lines.mts` / `verify-price-lines.mts` 里「锁住后右键/拖拽全不生效」那类断言随之作废，改测
> 「切到『画图』格才动得了线」。
右键主图 = 加/删水平线（**不弹自绘菜单**：只有两个操作，菜单多一次点击，且会被窗口边界裁掉）；
两点直线 = 「直线」chip 进画线模式，图上点两下、或按住直接拖出来（**贯穿全图的直线**，同花顺「直线」工具的口径）。
- `lib/priceLines.ts`（零依赖纯函数）：`parseLineStore` / `addPriceLine`（同价不重复）/ `removePriceLine` /
  `movePriceLine` / `nearestLineWithin(ys, y, tolerance = 4px)`。
  ❗**数组顺序 = 添加顺序，绝不许排序** —— 拖拽期间下标必须稳定。
- `lib/trendLines.ts`（零依赖纯函数，2026-09-29 新增）：`parseTrendStore` / `addTrendLine`（两点完全重合不画）/
  `removeTrendLine` / `moveTrendLineBy`（整体平移）/ `moveTrendAnchor`（拖一端，另一端当支点）/
  `clipLineToRect`（Liang–Barsky，无限直线裁到主图）/ `distanceToLinePx` / `nearestTrendHandle`（6px）/
  `nearestTrendBody`（4px）。**把手容差必须大于线身**：把手是「改角度」的唯一入口，难点中就等于没法编辑。
- ❗直线的锚点是**数据空间**（时间戳 ms + 价格），不是蜡烛下标：序列是滚动的 300 根窗口，下标会漂，
  时间戳不会 —— 刷新/换周期后线还落在同一段行情上。屏幕坐标由 `KlineCanvas.anchorPx` 实时换算，
  **绘制与命中判定共用这一处**（两处各写一份必分叉，`xOf` 就吃过这个亏）。
  配套 `chartMath.ts` 的 `timeIndexOf`/`timeAtIndex`（严格互逆：数据内按相邻两根真实间隔插值 —— 1M 是
  28~31 天、缺根的洞同理；首尾之外按 `intervalMs` 外推 —— 线画到未来/过去都合法）。
- `hooks/useDrawings.ts`（`usePriceLines` 扩成）：`mm.priceLines` + `mm.trendLines`（同一套 `市场:标的` 键）+
  `mm.priceLineLock`（**一把锁管两种线**）。所有写操作走**函数式 setState**（调用方是每 `pointermove` 一次的手势）。
- `KlineCanvas.tsx` 手势机：`type Mode = 'none' | 'pan' | 'line' | 'trend-body' | 'trend-anchor' | 'draw'`。
  - 「直线」chip 点亮（`trendArmed`）时**左键整体让给画线**：平移与抓取都让路。点两下成线（第二点 <8px
    当作空点、保持待定），按住拖 ≥8px 也成线 —— 两种手势同一条收口。Esc / 右键 / 锁住 / 换标的的复位都退模式。
    读数带与时间轴里的点击不算锚点（与「只有主图里能画水平线」同规）；拖动预览甩出主图不受限（取到更远的
    时间/价格，锚点仍良定义）。
  - 未锁时的抓取优先序：端点把手 → 直线线身 → 水平线（= 绘制顺序的逆序）；画线模式的判断在这三者**之前**。
  - 线身平移的位移按**当前映射**换算成数据空间增量（`timeAtIndex(indexOfX(x))` 之差 + `priceOfY` 之差），
    **别自己推「像素 / 格宽 × 周期」**—— 视窗被夹住时那个公式不成立。
  - `onContextMenu` 顺序：锁住 ⇒ 什么都不做；画线模式 ⇒ 退出（模式内右键不删除：左键画/右键删会让同一张
    画布手感分叉）；否则把手 → 直线 → 水平线，都不中才在落点价格新增水平线。`Esc` 挂 document（canvas 不可聚焦）。
  - `onPointerDown` 先 `if (e.button !== 0) return`；副图区 `belowMain(y)` 直接 return（副图全只读，含 `onDblClick`）。
  - `onWheel`：`belowMain(y)` 时 **return 但仍 `preventDefault()`**（不挡的话浏览器去滚 `.chart-scroll`，
    等于「副图滑轮动了主图」）。
  - 空闲光标：命中把手 `grab`、线身 `move`、水平线 `ns-resize`、画线模式 `crosshair`；十字光标**照旧贯穿副图**
    （只读但可照价）。
- 绘制（**0.1.12 起三线分色**：「当前价格 灰 / 告警 红 / 水平线+直线 黄」，用户点名）：
  - 水平线/直线 = 黄 `--line-mark: #f0b90b`（**两主题同值**，深浅底都读得出；原来的 dark `#8b9bff` /
    light `#4b5bd6` 已撤）。水平线 `[5,3]` 虚线，画在**最新价虚线之前**；其价格标也画在最新价标**之前**，
    同高时被最新价盖住。直线**实线**（同色系不同线型：虚线读作「一个价位」、实线读作「一条斜率」），
    两锚点决定方向、向两端延伸到主图边界裁掉；端点小圆点只在未锁时画（锁就是「别再动它」，不给能抓的错觉）。
  - **告警水平线 = 红 `--down`** `[1,3]` 点线（底色徽标 + `--paper` 字）；工具条「告警 N」读数同色。
    ⚠️ 红与跌 K 同色 ⇒ **画布内扫色判不了告警线**（验收改扫右轴徽标带 `plotW+3` 起 30px，只有它在那儿是红的）。
  - **最新价线 = 灰 `--muted`（palette 的 `label`）** `[4,4]` 虚线：0.1.12 起不表态方向（原来是涨绿/跌红）。
  - 价位徽标**底色跟随线色**；**黄徽标配 `--on-accent` 深字**（`palette.onAccent` 新字段——黄底配 `--paper`
    字在浅色主题下读不出来）；告警/现价徽标仍 `--paper` 字。
- UI（指标条末尾）：`画线` 标签（说明进 `title`）+ `直线` chip（锁住时禁用）+ `锁定/已锁` chip +
  `清空 N` chip（**两种线合起来计数**）。
  ❗这两个控件是必要的：锁持久化在 `mm.priceLineLock`，没有可点入口用户找不到怎么解锁 / 怎么清理。
  ❗**1280 宽下指标条只剩 ~30px 富余**（内容 ~1015 / 可用 ~1046，侧栏展开时）：标签一律要短、说明进 `title`。
  本轮加「直线」chip 时就是差这 40px 折成了两行（画布 600 → 628 高），最后把「副图 · 可多选」压成「副图」才收住。
- `modelRef` 扩到 `{ series, heights, interval, tickSize, priceLines, trendLines, linesLocked, trendArmed,
  onAddLine, onRemoveLine, onMoveLine, onAddTrend, onRemoveTrend, onMoveTrendBy, onMoveTrendAnchor, onDisarmTrend }`，
  同步 effect **不写依赖数组**且声明在绘制 effect **之前**（事件监听只在挂载时绑定，不能拖拽中途解绑）。
- ❗`ResizeObserver` 必须同时存**宽和高**：`const [box, setBox] = useState({ w: 0, h: 0 })`。只存高时「只改宽度」
  会让 `setState` bail out ⇒ canvas 位图不重排、被 CSS 拉糊（侧栏收起正是这种「只改宽度」）。
- 验收：`verify-price-lines.mts`（16 条纯函数）、`verify-chart-interaction.mjs`（43 条真实渲染，
  含副图只读配主图对照、`attrW === clientW × dpr` 锁位图同步、刷新后线还在）；
  **两点直线**：`verify-trend-lines.mts`（**140 条纯函数**：坏存储值、增删、平移/绕端点转、裁剪含水平/垂直/陡线/
  擦角点/整线在外、命中容差边界、时间换算往返含缺口与单根、100 点单调性扫描）+
  `verify-trend-lines-ui.mjs`（**68 条真实渲染**：点两下成线、按住拖成线、拖线身（像素位移 = 拖拽距离）、
  拖端点（线仍穿过另一端）、右键删、锁住后右键/拖拽全不生效、清空两种线、刷新后锚点逐字节相同、
  平移/缩放后锚点不变、待定 + Esc 取消、画线模式内右键只退出不删；像素判据 = 线色像素数 + 列增量 +
  **左右边缘条带都有差异**（贯穿全图，不是 A-B 线段））。两个脚本都靠预注入 fetch 桩喂确定性 K 线，不碰网络。

### 画线备注（0.1.38，2026-10-23）
- 备注**挂在线上**：`PriceLine.note?` / `TrendLine.note?`，空 = 不落字段。`lib/lineNote.ts` 统一口径
  （60 字上限、trim、换行压成一个空格），parse 两处都过它。**增删改一律展开原对象**（`{...l, a, b}`）——
  `moveTrendLineBy` / `moveTrendAnchor` 原先重拼 `{a,b}`，拖一下备注就丢。
- 入口只在右键菜单：命中线给「加个备注 / 改一下备注」；文本在 `LineNoteDialog`（`.note-panel` 380 宽、
  Enter 保存、Esc 用 capture 拦下别冒到画布的退出画线）。菜单不收文本（一次性定点操作 vs 等待输入的表单）。
- 绘制 `KlineCanvas.drawLineNote`：**照右轴价签（`drawBadge`）做一块实色牌，且牌是「串在线上」的** ——
  普通画线黄底 `p.line` + `p.onAccent` 字、告警线红底 `p.down` + `p.paper` 字、两点直线同普通画线；
  高 14 / 圆角 3 / 左右 padding 4，与价签一致。水平线贴在线的左端（x=8），
  直线挂在可见的那个锚点上（x = 锚点 + 8），横向夹进绘图区、纵向贴顶/贴底时整块夹回绘图区。
  ❗**牌心压在线 y 上**（用户：「备注签串在画的线上，不再画线上方展示」），
  牌实心 + 线在牌底下被盖掉一截 ⇒ 线看着从牌里穿过去。实现上**先收集 `noteChips`、等整层线
  （含最新价虚线）画完再统一盖章** —— 否则后来画的直线会从牌面上划过去。
  ❗两个**已废弃**的方案别回头：① halo 描边（11px 等宽字被 3px 描边吃光，深色主题看不见）；
  ② 纸色底板 + `globalAlpha 0.92`（跟图底同色＝没底，压在 K 线/网格上字跟着背景发灰 ——
  2026-10-23 用户截图反馈「备注容易被背景影响」，就是因为这个）。也不要再退回「画在线上方/下方」：
  那个版本牌浮在线的旁边，用户明确要求改成串在线上。
- 验收：`check-line-note.mjs`（40 项纯函数）+ `shoot-line-note.mjs`（22 项真实渲染，含刷新后仍在、删备注留线）
  + `shoot-note-chip.mjs`（28 项**像素级**：黄/红各量到 14~14.5 CSS px 高的实心块、宽 59~61.5、块内有深色字，
  且**牌心与那条线的 y 相差 ≤ 2.5px**）。
  ❗量底板**不能按列竖直去量**（字会打断竖线 ⇒ 宽度量成 0.5px），要「按行找 ≥30px 同色横条 + 竖向相邻带合并」，
  并按宽度 ≥200 剔掉「横贯全图的线」那条带 —— 但那条带**别扔**，它就是「线在哪儿」，用来验串线；
  探针要重试 2 次（行情整帧重画时偶发落在两帧之间）。

## 十字光标（`lib/chartMath.ts::overDataAt`，2026-09-29 新增）
❗**竖线只在「真压在某根蜡烛上」时才画；视窗右侧的留白里不画竖线**（横线与右上角价格标**照旧**画，
读数不受影响）。用户的原话是「鼠标放在最新 K 线的右侧，最新 K 线上的竖线不该展示」。

- 根因：视窗右侧有留白（`Viewport.rightOffset`，默认 3 根），那段位置**没有蜡烛**，但 `indexAt` 会把
  结果**夹回最后一根** ⇒ 竖线画在最新那根上，看上去像选中了它。**不能靠改 `indexAt` 修**：它被
  读数、价格标、横向线共用，夹回是它的正确语义。
- 所以单加一个**纯几何判据**：`overDataAt(v, fraction, barCount)` = 浮点下标落在
  `[-0.5, barCount - 1 + 0.5]`（一根蜡烛占 `[中心-半格, 中心+半格]`，判据与画法同源）。
  夹 `fraction` 到 `[0,1]` 与 `indexAt` 一致 ⇒ 落到右侧价格刻度列上也判 false。
- `KlineCanvas` 的 `crossRef` 因此多了 `onBar: boolean`，只在 `onBar` 为真时 `vline(...)`。
  `fraction = px / plotW`（**注意是相对绘图区宽度**，不是 canvas 宽度——右边还有价格刻度列）。
- 验收：`verify-desktop-math.mts` 里 6 条**边界**断言（半格处分界、`-1`/`2` 夹成 `0`/`1`、
  与独立复算一致的 100 点扫描性质核对、「true ⇒ indexAt 给的必是离 raw 不超过半格的那根」）；
  `verify-chart-interaction.mjs` ⑪ 用**像素列增量**验真实渲染（压在蜡烛上时该列增量 ≥ 200px、
  挪回留白后增量归 0）——**「挪回去又消失」这条必须有**，否则只是「画上去没擦」。

### 悬浮读数只认「压在 K 线上」（2026-11-02）
用户原话「最新 K 详情鼠标没放到 K 线上也显示」：`onBar` 只判横向列（有数据），指针停在同一列的
上/下大片空白里、甚至价格轴上，顶部读数板照样弹出。`crossRef` 因此再加 `onCandle` = 该列有蜡烛
且 `y` 在主图内、落在这一根的 **high～low** 像素带（±3px）；顶部读数板改挂 `onCandle`。
竖线与时间标仍挂 `onBar`（列上有数据就画，空白处也能帮助定位），横线与价格标不挂。

### 竖线日期标（0.1.16，2026-10-07）
用户要求「横线展示价格标签，纵线应该展示日期标签」——价格标本就有（`drawBadge` 在右刻度列），这轮补竖线：

- `cross.onBar` 为真且 `index` 在可视区内时，在**时间轴带**里画一枚实底标签（`p.ink` 底 / `p.paper` 字，
  与断线明细同一样式）；文本 `formatCandleTime(c.timestamp, minutes)` —— 日线 `YYYY-MM-DD`、日内
  `MM-DD HH:mm`（`minutes` 来自当前周期，同时间轴刻度）。
- 位置：以竖线为心中，再 `clampNum(x, 0, plotW - w)` 夹进绘图区 —— 贴着左右边缘时标会被切掉半个字。
- 绘制顺序：排在时间轴刻度循环**之后** ⇒ 压住同位的刻度文字（同一列会同时有刻度与标，标是实的）。
- 两枚标同生同灭（都挂 `onBar`）：右侧留白里 `indexAt` 把位置夹回最后一根，那时标出来的日期
  不属于鼠标下那一点。

### 指针位图（空心圆环，2026-10-23）

用户：「鼠标在画布上时是一个十字，影响看 K 线」。口径只改**指针本身**，图上那两条虚线十字（`crossRef` 画的
准星）**保留** —— 被嫌弃的是压在蜡烛上的实心光标，不是读价工具。`.chart-canvas` 的 `cursor: crosshair` 换成
空心圆环 SVG data URI 位图（`url("data:image/svg+xml,…") 10 10, crosshair`），热点在环心、环心空腔 ~9.2px。

- ❗**CSS 变量进不了 `url()`**：光标位图是独立解码的位图，`var(--up)` 这类在 `url()` 里不成立 ⇒ 一套位图
  必须自己吃下明暗两套主题。做法是**两枚同心环**（21×21、圆心 `10,10`、`stroke-width 2`）：里枚浅
  `rgba(238,240,243,.95)` r=5.6 在墨黑底上显影、外枚深 `rgba(12,13,15,.62)` r=7.9 在纸白上显影。
  任何主题下看见的**始终是一枚**，不会变双圈。两枚留 0.3 空隙、**不重叠**：1x 栅格上叠着画会有半透明糊边。
- ❗别用「同一 r，深色粗描边打底 + 浅色细描边压上」代替同心环：1x 下外圈只剩 28/255 的淡边，浅色主题
  几乎看不见（同心方案的等效 alpha 是深 158 / 浅 242）。**主题自适应要改几何，不要指望叠色**。
- 兜底写 `,…, crosshair`：位图解码失败退回系统十字而不是掉成箭头。`tauri.conf.json` 的 `csp` 是 `null`，
  data URI 不会被 CSP 拦（若以后收严 CSP，`img-src` 要放行 `data:`）。
- ❗❗**位图光标截不进截图**（Chrome 从不把系统光标画进画面）——「截图看着生效了」不是证据，截图里那枚
  光标根本不存在。可复用的验收姿势（`.workbuddy/tmp/verify-ring-cursor.mjs`，7/7）：
  ① 从 `theme.css` **抠出真实 cursor 声明**（不手抄，否则验的是手抄值）；② 注入探针页读 `getComputedStyle`
  + `CSS.supports`；③ 把 data URI 当 `<img>` 画进 canvas，**按半径分桶**读像素 —— 环心 r<4.0 alpha=0、
  里枚 4.6~6.7 浅且不透明、外枚 6.7~9.0 深且不透明、r>9.6 干净。
- ❗从 CSS 声明里抠 data URI **正则必须按引号收口**：`/url\("([^"]*)"\)/`。用 `/url\(["']?(.+?)["']?\)/`
  这种惰性匹配会在 `rgba(...)` 的**右括号**处截断 ⇒ 位图变 0x0、`img.onerror`，现场像「SVG 写错了」，
  实际是正则错了（先怀疑取证工具，再怀疑产物）。
- 分桶阈值要给抗锯齿留量：环心判定原写 4.5 会被里枚环内沿（alpha 62）判失败，空腔半径 4.6 ⇒ 阈值 4.0，
  4.0~4.6 单列成 rim 桶只记录不判定。**内沿像素永远是脏的**，判据要落在「肯定干净/肯定实心」的半径上。
- 产物核对：`vite build` 后 `dist/assets/index-*.css` 里这条声明**逐字保留**（minifier 不动 data URI）；
  `--force-device-scale-factor=1` 截图 `.workbuddy/tmp/ring-cursor.png` 看明暗两版观感（这是**看观感**，
  不是验生效）。

### 画线命中指针（四角直角，2026-10-23）

用户：「选中划线时改为四个向内的直角」。指的是**指针**，不是选中框 —— 压在直线端点把手 / 直线线身 / 水平线上时，
指针换成四角内向的直角角标（`.chart-canvas.is-on-line`，data URI 位图、热点 `10 10`、兜底 `move`）。
语义与 `grab` / `move` / `ns-resize` 不同：那三个在说「抓着之后会怎么动」，这个在说「**这条线被选中了**」；
拖动过程中仍回系统的 `grabbing` / `move` / `ns-resize`（那时要传达的是动作）。

- ❗**指针要收口到唯一出口**：`KlineCanvas` 的 `applyCursor(canvas, kind)`（`CursorKind`）同时做「切 `is-on-line` 类」
  与「设内联 `style.cursor`」，6 处赋值全走它。理由不是整洁：`endDrag` / `onLeave` 会把内联样式重置成 `''`，
  **类没摘掉就会借着这次重置把角标重新顶出来**，盖住本该出现的圆环。只在 CSS 里加类、或零散写 `style.cursor`，
  都会漏掉这条联动。**别在 TS 里再抄一份 data URI** —— 位图只待在 theme.css，否则两份真相对不上。
- ❗❗**位图光标的边线要落在整数格**：初版深/浅角标取 1.8 / 3.4 这种半格坐标，1x 下 2px 描边被抗锯齿摊成
  三层淡边，浅色主题里像「很淡的灰框」；改成深边 y/x=2（覆盖 1~3）、浅边 4（覆盖 3~5）后是实心两格，
  对比一眼可辨。上一轮的圆环躲过了这条是因为它是**圆弧**（曲线上处处半格），直角横平竖直，差半格就是糊边。
- 双色仍照圆环那套「同心两枚、互不重叠」：外深 `rgba(12,13,15,.72)`（纸白底显影）/ 里浅
  `rgba(238,240,243,.95)`（墨黑底显影），任何主题下只有**一重四角**、不会变 8 个角。
  几何：深 2..18（16px 方）臂长 5、浅 4..16（12px 方）臂长 4、中心空 5×5（线本身在中心照样看得见）。
- 验收（`.workbuddy/tmp/verify-canvas-cursors.mjs`，21/21，已与圆环并成一个脚本）：判据要看**形状**不只半径 ——
  中心 5×5 全透明（不是十字）、四条边中点透明（是四角不是闭合框）、每象限各有「横+竖各 ≥3px」的浅色 L、
  每象限都有外圈深色、整体半径 11~14。脚本把 `L`/`l`（浅）、`D`/`d`（深）、空格（透明）的字符图打终端，
  形状一眼可辨 —— 圆弧能靠半径分桶，直角必须按象限数臂。
- ❗生成探针页时别在模板字符串里写反引号（会提前闭合外层模板，`${...}` 报 `Unexpected identifier '$'`），
  页面里一律字符串拼接。

## 前台不息屏（`src-tauri/src/awake.rs`，2026-09-30 新增；2026-10-09 收窄口径）

- ❗**口径（2026-10-09 用户改的口径）：只有「大窗（主窗）既可见又有焦点」才压住息屏**，其余一律松开 ——
  缩成悬浮窗（或点一下悬浮窗）、收进托盘、切去别的应用，都按系统原本的时间息屏。
  判据 = `keep_awake(main_visible, main_focused)`（纯函数，单测 4 条钉着真值表），`refresh` 只负责
  `get_webview_window(crate::MAIN)` 取 `is_visible()` / `is_focused()` 喂给它 —— 所以 `MAIN` 得是
  `pub(crate)`。**可见性一并看**：主窗 `hide()` 后焦点标志可能还留一帧旧值，隐藏的窗口谈不上「在前台」。
  > 旧口径（已作废）是「任一窗口有焦点」——`webview_windows().values().any(|w| w.is_focused())`。
  > 留住旧写法做对照：**新老口径唯一分水岭** = 「主窗可见但没焦点、悬浮窗有焦点」，老 = 压住、新 = 松开。
- 调用点只有一个：`run()` 里 `on_window_event` 的 `WindowEvent::Focused(_)` → `awake::refresh(app)`（幂等）。
  ❗它必须在事件循环线程上跑，但**理由不是本模块的 macOS 那支**（那支走 IOKit，归属进程、任何线程都行）——
  是 `refresh` 里那句 `w.is_focused()`：macOS 上 tao 的实现就是 `self.ns_window.isKeyWindow()`
  （实查 `tao-0.37.1/src/platform_impl/macos/window.rs:696`；AppKit 只许主线程碰）。
  Windows 侧则完全无此约束：`is_focused()` 读的是 `window_state.has_active_focus()`（内存态 + `Mutex`）、
  `is_visible()` 就是 `IsWindowVisible` —— 两者都与线程无关（同文件 `:164` / `:628`）。
  （2026-10-09 实查源码纠正：原注释把理由挂在模块自己的 macOS 那支上，**结论对、理由错**。）
  悬浮窗自己的焦点变化也会触发它 —— 但按新判据不再影响结果。
- macOS：IOKit 断言 `IOPMAssertionCreateWithName(PreventUserIdleDisplaySleep)`。语义（本机 SDK `IOPMLib.h`）：
  屏幕不因空闲关闭，且**屏幕压着时系统也不会 idle sleep**。`IOPMAssertionRelease` 松开；断言归属进程、
  任何线程都能建/销（`static HELD: Mutex<Option<AssertionId>>` 防重复建）。失败只 `log::warn`，退化成照常息屏。
  验收 = `awake::imp::tests::display_sleep_assertion_round_trip`（建 → `/usr/bin/pmset -g assertions` 里按**自己 pid**
  查到这条 → 松开 → 查不到）。⚠️ 直接链 IOKit：没有官方 Tauri 插件干这件事；`core-foundation = "0.10"`
  复用已锁版本（0.10.1，不拉新树）。单测与实现同进程 ⇒ pmset 查自己 pid 就是真凭据。
- Windows：`SetThreadExecutionState(ES_CONTINUOUS | ES_DISPLAY_REQUIRED | ES_SYSTEM_REQUIRED)` 压住、
  只留 `ES_CONTINUOUS` 松开。❗这个状态是**线程态**的：压住与松开必须同一条线程，所以养一条常驻线程靠
  `mpsc` 收请求（`static TX: OnceLock<Sender<bool>>`），谁调 `set` 都只是发消息。少写 `ES_SYSTEM_REQUIRED`
  机器照样能睡（屏幕一样会黑）。新依赖 feature = `Win32_System_Power`。
- 其它平台空实现（本项目只发 Windows 安装包；macOS 是 dev 机上的顺手实现）。
- **验收怎么做（2026-10-09 摸出来的）**：`.workbuddy/tmp/verify-awake-mode.py`（dev 身份 + 按 pid 认领窗口）。
  光看窗口状态只能验「我猜它怎么判」，所以先**临时**在 `refresh` 里埋一行 `log::info!("AWAKE-PROBE …")`
  并顺手把老口径也算出来（`old_any_focused=`），**A/B 就落在同一行日志上**，跑完回退（debug 构建的
  tauri-plugin-log 打 stdout，Popen 时重定向成文件）。实测三段全绿：`(T,T)→true`、`(T,F)→false`（老口径 true）、
  `(F,*)→false`（老口径 true）。
  ⚠️ **`powercfg /requests` 要管理员权限**（非提权直说「此命令需要管理员权限」）⇒
  「判定 → `SetThreadExecutionState`」到 OS 那一步**本机不可观测**，只能让用户在提权终端里核。
  ⚠️ tao 的 `is_focused() = is_active && is_focused`，而 **`is_active` 只由 `WM_NCACTIVATE` 设**
  （`WM_SETFOCUS`/`WM_ACTIVATE` 单独发一律不生效，实测过）；**锁屏期间系统会立刻把激活收回**
  ⇒ 合成激活要**反复补发**，以「日志里真出现那一行」为准，别假设一发给上就成立。
  ⚠️ **锁屏时的坑**：`SetForegroundWindow` 一律失败、真鼠标点击落到 explorer 的
  `LockScreenBackstopFrame`（全屏且吞落点）、`PrintWindow`/`ImageGrab` 抓 WebView2 要么全黑要么是
  DWM 画的 ghost 白框（**安装版窗口抓出来全黑 = 抓法限制，不是它坏了**）⇒ 验收前先确认桌面没锁。
  ❗**验收绝不能按 Alt+D**：全局热键全局唯一，用户那份安装版已注册它，dev 实例注册必然 1409 失败，
  按下去切的是**用户那一份**。要切窗只能走主窗顶栏的 ◫（真鼠标，且点前必须 `WindowFromPoint`
  确认落点属于 dev 那个 pid —— 守卫拦了两次，都是被锁屏挡住）。
- **已随 `desktop-v0.1.21` 发出去**（2026-10-09，`Desktop Release` run 37884914736 绿 6m44s；
  通道验收 34/34 + 前端指纹逐字一致见 `release.md`）。这条改动**不碰平台相关 API**：
  `is_visible` / `is_focused` 都是 Tauri 跨平台方法，两个 `imp` 仍各自 `#[cfg]` 隔离
  ⇒ CI 的 macOS job 编得过（本机 `cargo check --target aarch64-apple-darwin` 跑不了，缺 `cc`）。

## 悬浮窗压在任务栏之上（`src-tauri/src/taskbar/`）
`mod.rs` + `zorder.rs`（纯 Win32）+ `guard.rs`（事件源）。任务栏与悬浮窗同为 topmost，任务栏被激活时会被 shell 提到
topmost 组最前盖住悬浮窗，而**窗口消息/Focus 事件一概收不到**（连 `Focused(false)` 都没有）。

- ✅ **2026-09-29 已从「500ms 轮询 z 序」改成事件驱动**：`SetWinEventHook(EVENT_OBJECT_REORDER, …,
  WINEVENT_OUTOFCONTEXT)` + 后台线程 `MsgWaitForMultipleObjects(2000ms, QS_ALLINPUT)` 循环（顺带当兜底，钩子失效也不瞎）；
  **回调是空实现**（事件本身就把循环唤醒，在里面做重活会拖住消息派发）；每轮按 可见 → `is_buried_by_taskbar`（沿
  `GW_HWNDPREV` 只走 topmost 组）→ 100ms 节流 → `raise` 处理。句柄由 `create_mini` 经 `taskbar::claim(&window)` 认领，
  守护线程只碰 HWND + 纯 Win32、**不回主线程**。真机纠正延迟 **1.0~1.9ms**（旧版 200~400ms）。
  ⚠️ `SetWinEventHook` 返回 `HWINEVENTHOOK` 而非 `Result` ⇒ 判失败用 `hook.0.is_null()`。
- ❗**取句柄是平台相关的**：`WebviewWindow::hwnd()` **只有 Windows 目标有** ⇒ 那句必须关在 `#[cfg(windows)]` 里。
  曾把它直接写在 `create_mini` 里 ⇒ Windows job 编得过、macOS job 报 `error[E0599] no method named hwnd`，
  发版 CI 直接红（**只跑本机 Windows 的 `cargo check` 看不出来**）。现在封装成 `taskbar::claim(&window)`：
  Windows 版内部取句柄、非 Windows 空实现，调用点不出现 `cfg`。本机**无法**交叉 check macOS
  （缺 C 编译器 `cc`，某依赖的 build script 要它）⇒ 平台相关改动只能靠 CI 的 macOS job 验。
- ✅ **可观测性（实测，推翻了旧笔记「完全没事件」的结论）**：任务栏提升 = 一次 z 序重排 ⇒ **桌面窗口（类 `#32769`）
  收到 `EVENT_OBJECT_REORDER`**（3/3、再 5/5 次全收到，延迟同刻）；钩子可装在**无窗口的后台线程**（5/5 收到）。空闲 3s
  该事件 **0** 条（有交互时 ~2.8/s）；我们的 raise 自身会产生 **4** 条 ⇒ 要节流。`EVENT_SYSTEM_FOREGROUND` **不覆盖**该
  场景（任务栏提升时不发）⇒ 别当触发源。真实鼠标点任务栏**空白处**并不提升它（发 reorder 但未被压）⇒ 遮挡来自真正的
  shell 交互（Win 键/图标/开始菜单）与程序化提升。
- ❌ **已否决**：`owner = 任务栏句柄`（严格对照实验：无 owner 能压住 ✓ / 设 owner 后照样能压住 ✓ / 拆掉又能压住 ✓；
  ⚠️ 第一次跑得出「owner 生效」是**假绿** —— 没先验证 shove 本身有效）；uiAccess / 更高 window band（要签名 + 装
  Program Files）；AppBar（解决的是预留屏幕空间，不是 z 序竞争）；`WH_MOUSE_LL`（触摸/键盘路径漏、拖慢全局鼠标、
  超时被静默卸载）。
- ⚠️ `set_always_on_top(true)` **重复调用无效**（tao 的 `set_window_flags` 有 flags 去重，`diff == empty` 直接 return）
  ⇒ 必须自己调 Win32；对**已是 topmost** 的窗口提 `HWND_TOPMOST` 也可能 no-op ⇒ 验证脚本要先降 NOTOPMOST 再升
  （成功率约一半，得重试到成功，否则「没被压住」会被误读成「已纠正」= 假绿）。依赖 `windows = "0.62"`（与 tauri 同版本）。

## 双窗互斥的两条保障（2026-10-14 补，用户报「悬浮窗+大窗同时存在」「后台热键先开悬浮窗」）

- **热键判定看主窗、不看悬浮窗**（`global_key.rs::toggle_view`）：主窗可见 → `to_mini`；
  否则（**含收进托盘的后台态**，悬浮窗开没开都算）→ `to_main`。旧逻辑「只判 mini 可见」
  在后台时先弹悬浮窗，正是用户报的症状。悬浮窗可见时主窗必然不可见（互斥），
  所以两支不冲突。注意 `to_mini` 的顺序是 mini.show → main.hide。
- **任务栏单击 / Alt-Tab 唤回主窗走系统直通**：不经过应用层任何命令（`to_main`/`show_main_window`
  都拦不到）⇒ 在 `lib.rs::on_window_event` 的 `WindowEvent::Focused(focused)` 里兜：
  `focused && label == MAIN` → `hide_mini`。这个 arm 本来就有（喂 `awake::refresh`），
  是在同一个 arm 里加的，不是新开一个 match 分支。
- `cargo check` 通过；两处都没有平台 API，不涉及跨平台编译风险。真机行为验证未做
  （不能动用户在跑的实例），改动语义靠读链路确认。
- ⚠️ macOS 的程序坞点击是**另一路系统直通**，上面在 `Focused` arm 里兜不到它 —— 见下一节（0.1.26 补）。

## macOS 程序坞图标唤回主窗（0.1.26，2026-10-15 新增）

用户报：主窗关闭（=收进托盘）后台运行后，**点 Dock 图标毫无反应**，必须点任务栏/托盘才能召出大窗。

- **走的是系统直通**：AppKit 对 Dock 点击调 `applicationShouldHandleReopen`，tao 转发成
  `RunEvent::Reopen` —— 不经过应用层任何命令（`to_main`/`show_main_window` 都拦不到；
  `on_window_event` 的 `Focused` arm 只在窗口被**聚焦**时触发，隐藏窗不会被聚焦，所以兜不住）。
  托盘菜单有自己的 `on_tray_icon_event`，所以托盘那条路一直是好的。
- **根因**：`lib.rs::run()` 尾部原为 `Builder::run(context)` —— 等价于**事件回调空实现** ⇒ Reopen 到手没人接。
  改为 `.build(ctx).expect(..).run(|app, event| dock_reopen(app, &event))`：只接 Reopen 一件，
  其余 RunEvent 不拦（tauri 自己消化）。
- **收口同一语义**：`dock_reopen` → `to_main`（hide_mini + show_main），与「重复启动」
  （`single_instance` 回调）和后台热键一致：唤大窗、收悬浮窗。**不做 `has_visible_windows` 分支**
  （无条件 `to_main`，两窗二选一恒定）。
- `RunEvent::Reopen` 变体自带 `#[cfg(target_os = "macos")]` + `#[non_exhaustive]` ⇒ 模式匹配必须带 `..`；
  非 mac 平台给空实现（`cfg(not(...))`），调用点不出现 `cfg`（同 `taskbar::claim` 形态）。
- **真机验证（dev 身份 + 构建叠加层，探针已撤）**：`.workbuddy/tmp/tauri-dock-test.json` 把主窗设
  `visible:false`（出生即后台态）→ 第 1 次 `open` 起实例（主窗隐藏）；第 2 次 `open`（=点 Dock 等价物，
  LaunchServices 对运行中实例发 reopen）日志出 `DOCK-REOPEN-PROBE main_before=false main_after=true`；
  第 3 次幂等 `true/true`；全程 0 条 `SINGLE-INSTANCE-PROBE`（排除走错到单实例回调）；按 pid 只杀本次
  dev 实例（用户在跑的正式版未动）。证据存 `.workbuddy/tmp/mm-dock-verify-1015.log`。
  随后撤两条探针（`cargo check` + `cargo test --lib` 11/11）。
- 发版 0.1.26：只发桌面端，run 38747393056 三 job 全绿；通道验收 PASS 38/38。⚠️ 本修复**无新字符串
  字面量** ⇒ mac 包里没有可 grep 的差异串（`dock_reopen` 符号也被 strip）；包内差分证据 = 版本资源
  （Info.plist 0.1.26 / win exe utf-16le 0.1.26 命中 2）+ tag 指向含 fix 的 commit + 上面这段 dev 真机探针。

## 身份与构建
- **两条线必须分得开**：安装版 = `com.waxilo.marketmonitor` ⇒
  `%LOCALAPPDATA%\MarketMonitor\market-monitor.exe`（⚠️ 实测 exe 名是**小写**的 `market-monitor.exe`，而 Windows 的
  `taskkill /IM` **不区分大小写** ⇒ 会连用户正在跑的实例一起杀，真机脚本一律**按 pid** 收尾、按 pid 认领窗口）；
  dev = `tauri.dev.conf.json` ⇒ `market-monitor` + `com.waxilo.marketmonitor.dev` ⇒ `target/debug/market-monitor.exe`
  （dev 二进制名由 **cargo 包名**决定）。日常调试用 **`npm run tauri:dev`**；`npm run tauri dev` 走生产身份、与安装版共数据目录。
- ❗**不要开关/覆盖用户本机正在跑的那份应用**（用户明确抗议过）。dev 与安装版自选不是同一份；dev 也不进更新通道
  （`check_update` 在 `cfg!(debug_assertions)` 下返回「开发版不检查更新」）⇒ 装一次更新会把调试实例换成正式版。
- 构建：`npx.cmd --yes @tauri-apps/cli@^2 build`（裸 `npx tauri` 失败）。**改了前端也要 cargo build**（debug 内嵌 `../dist`）；
  反之 **`cargo build --release` 不会因 `dist/` 变了而重链接**（cargo 指纹里没有前端产物 ⇒ 打 `Finished` 但 exe 还是旧的，
  曾据此误判「改动没生效」）：要么 `tauri dev/build`，要么 `touch src-tauri/src/lib.rs`。
  ⚠️ **`icons/` 同病**：`tauri-build` 只给 tauri.conf.json / capabilities 声明 rerun-if-changed，**不含 `bundle.icon`**
  ⇒ 单独换图标时 build script 不重跑、`resource.lib` 停旧图、app crate 也不重编。已在 `src-tauri/build.rs` 里
  `println!("cargo:rerun-if-changed=icons")` 修掉（指目录即可，cargo 会递归）。
- 沙箱里 `npm run tauri dev` 死在 `os error 231`（tauri CLI 用 `cmd /S /C` 起 beforeDevCommand，管道撑不住）⇒ 先自己起
  Vite（`npm run dev -- --port 5173 --strictPort`）再 `tauri dev --no-watch -c <覆盖配置>`（覆盖配置把 `beforeDevCommand`
  置空，放 `.workbuddy/tmp/`，别写进仓库）。tauri 配置是严格 schema，自定义键会被拒。❗WebView2 远程调试口走不通。
- **真机验证要用 dev 身份构建**（数据目录与安装版分开，不碰用户那份）：
  `tauri build --debug --no-bundle -c src-tauri/tauri.dev.conf.json -c ../.workbuddy/tmp/tauri-test-build.json`
  （后者只有 `{"build":{"beforeBuildCommand":""}}`）。

## 应用内更新 = 自动下载 + 提示安装
启动静默检查（`CHECK_INTERVAL_MS` **1h**；manifest 走 `github.com/releases/download/...` **不是 api**，60 次/小时限额
不适用）一发现新版就下载 + 验签，下完主窗右下角弹 `.up-ready`（`components/UpdateReady.tsx`），点「安装并重启」。
- ⚠️ **两个纯函数别删**：`check_effect`（版本 + 下载地址 + **签名**全同才算同一个包 ⇒ 保留已下字节与在途进度；以前无条件
  清空，自动后「随手点一下检查」就把包丢了）、`should_write_back`（`download_gen` 代次，换包丢弃在途结果）。
  `start_update_download` 对 `Done` 直接 no-op。
- ⚠️ 前端 `check()` 后必须**回读** `get_update_download_state`，不能自己重置换算（否则界面退回「下载更新」按钮、点了只回
  no-op，永远卡在「没下过」）。「稍后」记 `mm.updateReadyDismissed` **按版本**比（记布尔＝永久锁在旧版）。提示条只在主窗；
  安装包留**内存**，没装就退出要重下。`.up-badge[data-state]`：running 空心环 / ready 实心点。
- **低速换源守卫（2026-12-04，未发版）**：`MIN_SPEED_BPS=48KB/s` + 8s 预热，时钟从首字节起算；
  `pace()` 纯函数判 `TooSlow` ⇒ `download_once` 报 ERR 让候选链换下一位。动机：实测晚高峰直连
  ~28KB/s、ghfast.top ~40KB/s、两家公益站连不上 —— 老规则「出错才换源」管不住**慢而不死**的流。
- **凌晨 5 点自动安装（2026-12-04，未发版，默认关）**：设置→更新里的滑块开关（`mm.updateAutoInstall`）；
  30s tick，05:00–05:59 窗口触发 check→下载→installUpdate（起安装器+优雅退出，/R 拉回）。
  当天成功记 `mm.updateAutoInstallFired`（本地日期）；失败限流 ≥15min、一天 3 次；已是最新也记 fired。
  ⚠️ 前端 `check()` 已改为返回 `{ok, info}`（`CheckOutcome`），静默失败不再与「已是最新」混淆。

## 本地校验
`npm run build` = `tsc --noEmit && vite build`；Rust 单测 `cargo test --offline`（**11 条**）。
**2026-09-29 全绿口径**（纯函数 104 + 真实渲染 362 + Rust 11）：
纯函数（Node 直接跑 `.mts`）：`verify-desktop-math.mts` **18**（价格量程 + 十字光标 `overDataAt`）/
`verify-chart-layout.mts` **11** / `verify-drag-threshold.mts` **22**（位移死区边界）/
`verify-intervals.mts` **37** / `verify-price-lines.mts` **16**。
真实渲染（无头 Chrome + CDP）：`verify-desktop-settings.mjs` **47**（设置三段 + 快捷键录制全流程）/
`verify-desktop-ui.mjs` **22** / `verify-intervals-ui.mjs` **53**（周期弹窗与置灰）/
`verify-chart-interaction.mjs` **49**（含十字光标竖线有/无对照）/ `verify-source-panel.mjs` **29** /
`verify-desktop-search-drop.mjs` **38** / `verify-desktop-auto-update.mjs` **20** /
`verify-mini-interaction.mjs` **22** / `verify-mini-drag.mjs` **42**（真手势位移判据）/
`verify-mini-width.mjs` **12** / `verify-sub-panes.mjs` **28**（纵向空间分配，五场景）。
**2026-10-02 新增**：`verify-shortcut-default.mjs` **29**（快捷键默认值改 `alt+d`：上半纯函数 —— 默认和弦 /
`formatChord`+`acceleratorOf` 翻译链 / Alt+M 事件作废；下半无头 Chrome —— 面板显示「Alt + D」且「恢复默认」
置灰、窗口内 Alt+D 被吃掉而 Alt+M 不再命中、录制成 `alt+shift+d` 后新键生效老键让位、恢复默认删落盘键且
Alt+D 立刻复活。**纯浏览器跑，不碰 Tauri 桩**，可作后续快捷键改动的基线；**0.1.16 适配**：设置分了
左栏后，打开面板要先点左栏「快捷键」节再验）。
**2026-10-03 新增**：`verify-lines-lock-drag.mjs` **36**（画线拖动 + 右键锁：拖水平线改价落盘 → 锁定后
悬停无提示/拖不动（落点退回拖画布）→ 解锁恢复；直线端点 grab / 线身 move / 平移与拖端点的落盘语义；
把手黄色像素差分验「锁定时把手消失」）。靠预注入 fetch 桩喂确定性 15m K 线，不碰网络。
**2026-10-07 新增（0.1.16 批）**：`verify-webhooks.mjs` **14**（node 真发 POST 到本地自签 https 桩：
URL 校验口径 / 告警记账 / 空行不发送 / 测试标记 / 失败不抛 / 改址清 last；跑法见文件头 ——
**桩证书在 /tmp，机器重启后要按文件头重新 openssl 生成再起桩**）·
`verify-mini-list.mjs` **15**（node：混搜排序 + 独立列表一次性拷贝迁移；靠 esbuild 单模块 bundle，
跑法见文件头）/ `verify-mini-list-ui.mjs` **40**（无头 Chrome：首装拷贝落盘 / 两市场混搜 /
点行与 Enter 添加 / ✓ 摘掉 / × 移除 / ↑ 换位落盘 / **两栏几何（等宽、左右、顶端齐平）** /
**↑↓ 高亮循环 + Enter 加高亮那条（已加入时原样）** / **顶栏合并按钮三态**（连接中 →
已连接安静「数据源」→ `setOffline` 断网「断线 · 数据源」+ 红点 → 恢复；注意断网探针必须放在
自选未被打空的阶段，`无自选` 分支不出「断线」字样）/ 与自选脱钩 / Esc 分层）·
`verify-menu-sep.mjs` **14**（无头 Chrome：右键菜单分组分隔线）·
`verify-english-input.mjs` **42**（无头 Chrome（dev server）：两个搜索框都是自绘 `EnglishField`
（非编辑 `div[role="textbox"]`，焦点不在可编辑控件上 = 输入法起不来、「不出候选词」的机制前提——
真候选窗由用户手验）—— 英文/数字/下划线原样、**CDP 原样派发的 CJK/全角/空格/标点被拒**
（window keydown 记录仪证 `def:true`；playwright `keyboard.type` 打中文走 `Input.insertText`，
对非编辑元素是 no-op，拒词只能 CDP 派发）、光标/选区三段文字、点击定位（caretRangeFromPoint）、
Home/End、Shift+←、Ctrl+A、双击选全、Ctrl+K 聚焦全选、**粘贴经隐藏 sink 接原生 `paste`**
（Ctrl+V 真按 → 焦点落到 `.ef-sink` → DOM 边界注入 paste 事件；中文被滤）、Esc、**浮层开着时
↑↓ 翻高亮、框里光标不动、Enter 选中**。标的清单**打桩**（Gate 永续 `contracts` + Gate 现货
`currency_pairs`，形状对齐 dialects.ts/api.ts）——不信外网；那次外网抖动（Gate 现货 25s 超时、
应用自报断线）把「等真实结果」的写法全卡死过一次）·
⚠️ **跑 dist 的套件**（`verify-zh-prefs` / `verify-draw-menu` / `verify-shortcut-default` /
`verify-trend-lines-ui` 自建静态服务器伺服 `desktop/dist`）改完 src 要先 `npm run build` 再跑 ——
否则测的是旧产物（这次 EnglishField 没进 dist，zh-prefs 卡在点不到 `.ef-box` 超时了 10s）。
`verify-probe-timeout.mjs` **9**（无头 Chrome：测速 5s 判超时 —— 9 个候选域名打桩快速 200、
Gate 的探测路径**挂起不响应**：1.5s 时 Gate 仍「检测中…」（不是立刻判失败）→ 两轮判定
5.06s / 5.04s 落「连接超时」、其余 9 行照常 ms（自动探测 + 单行「重测」）；走浏览器回退 =
`AbortSignal.timeout` + 折句；宿主侧超时语义靠 reqwest 请求级 `RequestBuilder::timeout`，
cargo 单测覆盖到参数签名）·
`verify-crosshair-labels.mjs` **15**（无头 Chrome：十字光标两枚标 —— 移出画布取基准帧 → hover 后
时间轴带恰好多 1 枚文字（= 读数带那根的时间）、与鼠标 x 居中 ±40px；右刻度列恰好多 1 枚数字 = 价格标；
上移 45px 数值跟着变；移出两枚一起消失。`__texts` 先按 `text@round(x),round(y)` **去重成集合**再差分 ——
ticker 触发的重渲染会在等待窗里多跑一帧完全相同的 draw，多重集计数会假失败）。两支浏览器套件跑在
[::1]:5173 的 dev server 上（**别动那个进程**）；顶栏改动的回归基线另有 `verify-zh-prefs.mjs` **95**（含顶栏几何）。
**（0.1.16 批 · 持仓量副图）**：`verify-open-interest.mjs` **58**（node 真接口：四家 parse 喂
/tmp/oi-captures 真实响应逐点核 + URL 逐字符 + `oiBaseFor` 选周期 + 对齐/折美元 + 出块与拒绝口径；
不带代理 env 时三个需代理的源标 SKIP、Gate 直连照跑，跑法见文件头）·
`verify-open-interest-ui.mjs` **28**（无头 Chrome，dev server 同上：桩住 Gate 永续 15m K 线 +
contract_stats —— 点亮 chip 恰发一次请求（URL 逐字）→ 读数带「持仓量: 4.15B」+ 右轴 B 级刻度 →
悬停中部读数随光标那根变（证明按 K 线逐根携带、不是只画末值）→ 再点关闭文字消失且 1.5s 零新请求；
换 MEXC 置灰 + title 指名四家、切现货置灰，均零请求）。
**2026-09-30 新增**：`verify-draw-menu.mjs` **78**（右键菜单画线 + 画布只读 + 第 9 节右键落点钉光标；
**0.1.12 起支持** `VERIFY_THEME=light` 跑浅色，浅色截图带 `-light` 后缀，主题经 `addInitScript` 传参；
**0.1.16 适配**：菜单多了「锁定/解锁」开关（水平线四条、直线三条，清空的 aside 顺延到 `[3]`/`[2]`），
第 6 节改成先经菜单锁定再验「拖不动 = 平移画布」——默认解锁下拖线是移线，那套语义归 verify-lines-lock-drag）/
`verify-zh-prefs.mjs` **95**（0.1.11 第一批：出厂浅色 + 自选迁移 + 侧栏市场胶囊 + 中文文案 + 周期面板 +
指标持久化 + 坏值容错 + 老机器迁移「自己加回的不会被二次清」；第二批：**顶栏几何**（1280/1600 搜索中心 =
顶栏中点 ±1、左右两组等宽、1024 不重叠不折行、`.grow` 与顶栏胶囊计数为 0）+ **行上无按钮 + 行右键菜单**
（菜单内容/Esc 收起不动数据/点条目真的移除）+ **搜索行只查看不进自选**（点行后 `mm.watchlist` 逐字节不变、
星标 ☆、侧栏无选中行）→ **☆/★ 往返**（加入/移除、侧栏跟着多/少一行、正在看的图不动）→ 行内 ＋ 仍能加
→ 右键移除正在看的条目、图仍不动）。
- ❗**画布上的文字没有 DOM**：断 K 线明细（`开/高/低/收`）、读数带（`MA5: …`）这类文案要打
  `CanvasRenderingContext2D.prototype.fillText` 把文本收进 `window.__texts`（配 `__textsClear()` 分阶段读），
  在 init 脚本里注入。
- ⚠️ **脚本之间会互相踩出厂默认**：0.1.11 起 `mm.theme` 缺省是浅色（颜色断言写死深色的脚本要显式预置
  `'dark'`），`mm.watchlist` 缺 `mm.watchlistSeeded` 时会被一次性迁移覆写（自己预置自选的脚本要补 `'1'`）。
  `verify-draw-menu.mjs` 两处都已补。
`verify-source-panel.mjs` 的反面控制：不加 `--hide-scrollbars` + 注入 2000px 内容验证探针能测出 15px。
其它工具：`check-exe-icon.py`（**exe 内嵌图标 vs ico 逐图 sha256 对账**，`--locate` 看字节落在哪个段）/
`icon-lab.html`·`icon-preview.html`（图标候选对比 / 真实产物预览）/
`verify-desktop-update-chain.mjs`（**转发壳** → skill 的 `scripts/verify-channel.mjs`）/ `smoke-desktop.py`（几何，需 DPI 感知）/
`verify-mini-taskbar.py`（真机 z 序，**referee 对照**）/ `probe-topmost-events{,2,3,4,5}.py`（z 序事件探测，
**自建测试窗口、不碰用户的实例**）/ `list-mm-procs.py`（收尾查遗留进程）。方法学在 skill `web-ui-change-verify`：
- **假 IPC 必须导航前注入**（`Page.addScriptToEvaluateOnNewDocument`）—— `IS_TAURI` 是模块加载时求值的，晚一步应用按
  「浏览器预览」短路，绿也是假的；且要补 `metadata.currentWindow.label` 等（缺了 `getCurrentWindow()` 在 **effect 里**
  抛错、整树卸载 ⇒ 表现为「新功能没反应」）。
- ❗**桩的 `invoke` 绝不能一律 `Promise.resolve(null)`**（2026-09-29 实测两次踩同一个坑）：主窗挂载时
  `useUpdate` 会 `setDownload(await fetchDownloadState())`，拿到 `null` 之后 `download.state` 在**渲染期**抛错
  ⇒ React 整树卸载 ⇒ `.toolbar` 消失。表现极具误导性：**看起来像「顶栏拖不动窗口」**（`verify-mini-drag` 阶段 C
  一直报 `start_dragging 0 次`），实际是页面已经空了。要按命令给最小可用默认值：
  `get_update_download_state → {state:'idle'}`（缺它必崩）、`check_update → null`、`plugin:window|is_maximized → false`。
  **并且要正面钉一条**「等 500ms 后 `.toolbar .mini-entry` 仍在」——「出现过」不等于「还在」。
- ❗**跨导航的记账要在 `navigate()` 里自动 harvest**：`__all` 活在页面里、一次导航就清零，靠「阶段边界手工 concat」
  必然会漏（`verify-mini-drag` 曾漏掉整个阶段 B，于是总账「`switch_to_main` 恰好 2 次」静默报了 0 次）。
  另外**形状要统一**：页面里的 `__all` 存 `{cmd,args}`、各阶段 `READ` 出来的却是 `cmd` 字符串数组，
  混着拼会让 `filter(c => c === 'x')` 全不中（总账报 0/1，而不是报错）。
- **别按文字点按钮**：图表工具条的指标/芯片每个都带 `×`（全页 9 个），`__clickText('×')` 点到的是芯片 ⇒「点了没反应但
  不报错」。同名文字一律用类名（`.panel-close`），并断言 `__clickText` 的返回值。
- **外部数据要轮询等真就位**（Gate `contracts` 1.3MB **单请求实测 16s**，25s 上限会被打穿）；
  **先 curl 打一次接口再怀疑自己的改动**。
- 只改 fragment 的跳转（`/#/mini` ⇄ `/`）**不发 `loadEventFired`**（同文档导航）⇒ 纯等事件会**永久挂死**
  （`verify-mini-drag` 曾在阶段 C 卡到被 SIGTERM）。最省事的办法是**每次导航都加一个唯一 query**（`?_nav=N`）强制
  真文档加载，而不是在每个阶段记得配 `?v=`；路由只看 hash，query 本来就是缓存刷新用的。
- 真机脚本：**Bash 调用结束会收掉子进程树** ⇒「启动 → 操作 → 断言」要在同一次调用里做完；打包的 python 3.13 没有 tkinter。
- ❗**`cargo test`/`cargo build` 撞上「另一个 cargo 在同一个 `target/` 里跑」会触发 rustc 的 ICE**
  （2026-09-29 实测）：报 `thread 'rustc' panicked … rustc_metadata/src/rmeta/encoder.rs … no entry found for key`
  + `error: the compiler unexpectedly panicked. This is a bug`。**判据是紧挨着的那行**
  `warning: error deleting lock file for incremental compilation session directory … 拒绝访问 (os error 5)`
  —— 增量会话目录被两个 cargo 抢，缓存写坏。绕过：`CARGO_INCREMENTAL=0 cargo test --offline`（实测全过），
  或让并发的那个先跑完（本次就是这么恢复的，随后默认设置也全过）。**这不是我们代码的问题，别去改代码**。
- ⚠️ **用户本机的 dev 应用正在跑时，`cargo build` 一定是 `LNK1104`**（`cannot open file '…\deps\market_monitor.exe'`
  —— 正在运行的 exe 被锁）**且增量目录改不了名**（`WinError 5`）。这是预期而非缺陷；判据是进程树
  `cargo → cargo → market-monitor.exe`。**不要为了能构建去关掉它**（见「身份与构建」那条用户抗议）。
  另：增量目录里**新建/删除文件不受影响、只有目录改名被拒**，别据此误判成 ACL 问题。

## 应用图标（两端同一套几何）
- 母版 `desktop/app-icon.svg`（1024、四周透明）：深色圆角方 + **金色圆币 + 币内上扬折线箭头**，
  金色就是应用自己的 `--accent: #f0b90b`。**只用渐变、不用滤镜** —— `tauri icon` 走 resvg，滤镜支持不全。
- 桌面端 `npm run icon`（`scripts/gen-icons.mjs`）：`tauri icon` **直接吃 SVG**，一次出 ico / icns / 32·64·128·128@2x /
  Windows Store 方块图。⚠️ 它还会**顺带**在 `src-tauri/icons/` 下建 `android/`、`ios/` —— 本仓 Android 是独立
  Gradle 工程、图标走矢量重绘，那两份永远是死文件，所以脚本生成完就地删掉，别让它进仓库。
- Android：`drawable/ic_launcher_foreground.xml` 用 `<group scale=0.093168 translate=6.298>` 把 1024 空间搬到 108dp，
  **圆币直径恰 60dp**（缩放系数就是 60/644）⇒ 落在 66dp 安全区内，圆形/方形/水滴遮罩都不会切边。
  背景换成 `@drawable/ic_launcher_background`（`aapt:attr` 渐变 —— `@color` 给不了渐变）⇒ `values/colors.xml` 已删。
  另有 `ic_launcher_monochrome.xml`（Android 13+ 主题图标）：单色下金/暗对比没了，只能换成「币缘 + 箭头」纯轮廓。
- 验收三板斧：① Python 解 `.ico`/`.icns` 容器核条目与尺寸；② Android `aapt2 compile --dir`（秒级）+
  `assembleDebug` 真建（**本机必须 `JAVA_HOME="C:/Program Files/Android/Android Studio/jbr"`**，
  默认 JVM 是 Java 8 会被 AGP 8.13 直接拒）；③ `icon-preview.png` 把 16/24/32/48 摆到深/浅任务栏，
  并叠圆形遮罩与 66dp 安全区肉眼过一遍。
- ⚠️ **Windows 上 exe 资源是图标的唯一来源**：`tauri-codegen` 对 `Target::Windows` emit 的不是 `include_bytes!`
  那张 PNG，而是 `default_window_icon_from_app_icon_resource()` —— **运行时去读 exe 自己的 ICON 资源**
  （其它平台才内嵌 PNG；本仓托盘 `TrayIconBuilder::icon(app.default_window_icon())` 也走这条）。
  ⇒ Explorer / 任务栏 / Alt-Tab / 托盘 是同一份，一处没换就处处是旧图；反之验好这一份就全验好了。
  ⇒ **实测踩过**：换完图标 `cargo check` 照样 `Finished`，exe 里 6 张全是旧的（首轮探测 0/6）。修好 build.rs 后
  重建 → 6/6 PASS。**唯一可靠的判据是把 exe 的 `RT_ICON` 抠出来跟 ico 逐图 sha256 对账**（脚本
  `.workbuddy/tmp/check-exe-icon.py`，`--locate` 还能看字节落在哪个段）；只看 exe 时间戳不够 —— 时间戳旧必是旧的，
  时间戳新也可能是旧的。⚠️ 该脚本**必须手工解 PE 目录**：ctypes 的 `EnumResourceNamesW` 回调在 Python 3.13 上会
  `Fatal Python error: _PyThreadState_Attach` 直接崩；另 PE32 的 DataDirectory 偏移是 `0x60`、PE32+ 是 `0x70`，写反了
  会拿到 `rsrc_rva=0`。
- 换图标后**必须重链接才会进 exe**（见上「身份与构建」的 icons 指纹坑，已在 build.rs 修掉）；本机 dev exe 是
  `target/debug/market-monitor.exe`（cargo 包名），**不是 `app-*`** —— 找 build script 产物目录要按 crate 名找
  `target/debug/build/market-monitor-*/out/output`，`app-*` 是另一个包的。


## 均线：MA / EMA 两族 + 两级显隐（0.1.35，2026-10-22）

用户口径：「收敛所有 ma、ema，主页只展示 MA、EMA，每次点 MA 展示配置的所有均线」+「设置均线时可以单独设置小眼睛」。
与 Android 0.9.48 同一套模型（见 `android.md` 同名节），桌面侧落点：

- `lib/chartSeries.ts`：`MA_KINDS = ['MA','EMA']`、`MaKind`、`EMA_CHOICES = [12,26,50]`、`DEFAULT_CATALOGS`、
  `EMA_ROLES`、`PALETTE_ROLES` / `ROLE_COLOR_INDEX` / `roleColorHex()` / `maSlotColors(kind)` /
  `maRoleForSlot(kind, slot)`、`MaFamilySpec`。`LINE_COLORS` 扩到 19 个（11~18 给 EMA，5~7 仍归 BOLL）。
  `buildSeries(candles, families, showBoll, kinds, oi)` 按 `MA_KINDS` 顺序遍历，`kind==='EMA'` 走 `ema()`。
- `lib/maPeriods.ts`：`MaFamilyPrefs { catalog, colors, hidden, muted }`；新增 `normalizeMuted / drawnPeriods /
  toggleMuted / setAllMuted`。**目录即「画什么」**，`drawnPeriods = catalog − muted`。
- `lib/indicatorPrefs.ts`：形状 `{ families: { MA, EMA }, boll, panes }`；老存档
  `{maCatalog, ma, maColors, maHidden}` 一次性迁移（当时画着的那几条升成目录、`hidden: o.maHidden === true ||
  当时一条都没画`），**升级后屏幕观感不变**。`none()` 出厂两族都 `hidden: true`（裸 K，点 chip 才上图）。
- `components/MaPanel.tsx`：`MA / EMA` 两页签（`.ma-tabs / .ma-tab`，页签上写「画几条 / 配几条」如 `4 / 5 条`）、
  页内拖动排序 / 色点改色 / 添加 / 按族恢复默认；**每行行尾一只小眼睛**（闭眼行整行压淡）、
  列表头「全部显示 / 全部隐藏」。Props 全带 `kind`：`onCatalogChange(kind,next)` / `onColorChange(kind,period,slot)` /
  `onReset(kind)`。
- `components/EyeIcon.tsx`：从 `ChartView` 里抽出来的共用眼形（指标栏 chip 与面板行两处同一视觉语言）。
- `components/ChartView.tsx`：指标栏只有 `MA / EMA` 两枚族 chip（**逐档 chip 与图内均线小眼睛全删**）；
  `visibleFamilies` 用 `drawnPeriods`（族藏 = 空 periods，画布不知道显隐这回事）；chip 置灰看**能画的条数**；
  title 里点名被藏起的那几条（`… · 另 1 条被小眼睛藏起`）。
- ❗**两级正交**：点族 chip 只改 `hidden`，**绝不重置 `muted`**；反过来翻眼睛也不改 `hidden`。
- ❗不变量 `muted ⊆ catalog`：删行时归一剔除，否则「删了再加回来」会加了却不显示。
- 验收：`verify-ma-ema-family.mjs`（纯函数 11 项）+ `verify-ma-eye.mjs`（CDP 端到端 6 组：点眼睛 ink 变小 →
  关族再开 muted 不变 → 全部显示回基线 → 全部隐藏 → 刷新仍在）。截图 `maema-*.png` / `maeye-*.png`。
  ⚠️ 端到端脚本要先把 `mm.futuresSource` 钉到 Aster，否则默认选源会在 Gate 上 5.4s 超时反复换源、等不到 K 线。

## EMA 指标分析（0.1.35 之后）
- 入口：`ChartView` 指标栏「均线 ＋」与 BOLL 之间的一枚 chip「EMA分析」——是**动作**不是开关，所以**不带 `.on` 态**；
  面板 `components/EmaAnalysisPanel.tsx`（`up-backdrop` / `up-panel up-wide`，与 MaPanel 同一套骨架），纯函数 `lib/emaAnalysis.ts`。
- 打开即按「EMA 族目录 × 周期条列表」并发取 K 线、逐档算末值 EMA，按最新价分「上方压力 / 下方支撑」。
- 取数根数下限 `HISTORY_BARS = 300`、最长档 +20、封顶 1000：图上那条线只画 300 根，**同一档绝不能出两个数**。
- 压力 = 值 > 现价（升序，近的在前）、支撑 = 值 < 现价（降序）；**等于现价的哪边都不进**（否则出现零距离的假「最近」）；
  同价按「周期更细、档位更短」定序 —— 否则列表顺序会随取数完成先后跳动。
- 「取数失败」与「根数不够算不出这一档」（粗周期上的长档，如 1 月 EMA50）**分两类报**，混成一句像是数据源坏了。
- 现价跟 `ticker.lastPrice` 实时；行情断了才回落成最细周期末根收盘，并在抬头标「末根收盘价」。EMA 是一次快照，「刷新」重取。
- 点任意一行 = **在那个价位画/取消告警线**（`alert:true` 的水平线，面板不关，可连点几道）；点行内周期小方框才切该周期看图。
  两种动作分开是因为把切周期放整行上，点一下人就离开表了，没法连续画。行用 `div[role=button][tabIndex=0]`
  （`<button>` 里不能塞第二个可点元素），周期 span 里 `stopPropagation`。
- 三态判定在 `emaAlertAction`（同价无 → `add` / 同价普通线 → `promote` 只升级不新增 / 同价告警线 → `remove`）+ `hasEmaAlert`。
  **按严格价等找线**（拖过的线已不属于这一档）；`add` 分支若画线处于隐藏则自动睁眼，`promote`/`remove` 不动显隐。
  已画态 = `.ema-row.on` 左边缘 2px 红条 + 淡红底（这行已有色点与两个变色数值，再加红点会分不清谁在说话）。
- 画出的线**自带出生备注**：`emaAlertNote(intervalLabel(iv), period)` → `30分EMA21`（周期用面板小方框的短名，
  不是「30 分钟」，图上字与面板一一对上）。`addPriceLine(l, price, alert, note)` 第 4 参走 `normalizeLineNote`；
  `promote` 只在原线**无备注**时补，用户手写的备注不覆盖。
- 配色压力 `--down` 红、支撑 `--up` 绿（本 App「绿涨红跌」加密口径，不套 A 股红涨绿跌）。
- 样式前缀 `.ema-*`（`theme.css` 末尾；面板宽 720、两列、行 5 列 grid，<760px 竖排）。
- 验证：纯函数 `check-ema-analysis.mjs`（+`ema-hooks.mjs` / `run-check-ema.mjs`，36 项）；
  界面 `shoot-ema-alert.mjs`（真链路不 mock，23 项，验点击 → 落盘 → 红条 → 取消 → 切周期不画线 → 隐藏时自动睁眼）、
  `ema-harness.html`·`shoot-ema.mjs` / `shoot-app-ema.mjs`（真前端只 mock fetch）/ `console-ema.mjs`。
  坑：Node 原生 ESM 不吃省略扩展名的 import，要 `module.register` 补 `.ts`；vite dev server 走 `localhost`（IPv6）。
- **范围永远来自用户配置**（`intervals` = 周期条 / `families.EMA.catalog` = 均线面板 EMA 页），代码里没有任何写死档位；
  实测本机真实配置 **11 个周期（含 8时 / 15天 / 1月）× EMA12/21/50 = 33 行**全部算得出（`15d` 靠 1d 聚合只拿到 ~66 根，够 EMA50）。
- ⚠️ **交付用截图必须走 `.workbuddy/tmp/shoot-real-ema.mjs`**（不 mock，直连 Gate + 注入真实 localStorage 配置）；
  `ema-harness.tsx` 曾把范围写成出厂「8 周期 × 12/26/50」，截图一进对话就被当成「功能不认我的配置」——
  harness 现已改成读 localStorage，读不到才回落后备。
- **静默刷新（2026-10-23 二次改）**：状态收成一个 `EmaScan`（levels/failures/missing/stale/fallbackPrice），
  `refreshing` **只喂按钮与首次加载文案，绝不遮表格**；模块级 `scanCache`（key=`market|symbol|source|intervals|periods`，
  留 6 份）让**重开首帧就有表**（首次冷启一轮 11 周期约 5.9s，空等太明显）；换 key 立刻换成那一份的缓存。
  `mergeEmaScan` 负责「这次没取到就留上次的」：失败周期进 `stale` 并在提示语里点明，`missing` 的档上一轮算得出也沿用，
  配置删掉的档不捡回。自动刷新 `AUTO_REFRESH_MS=60s` 只 `setSeq+1`，与手动共用链路。
  ❗别做「同 key 跳过」的并发保护 —— 关掉重开时旧请求在飞会导致新 effect 被跳过、旧闭包又不收 `refreshing`，
  按钮卡「刷新中」一分钟。`.ema-refresh{min-width:62px}` 防文案切换推歪布局；更新时间只进 title。

## 系统划线（origin）与 EMA 面板回显

- 口径：`PriceLine` 加隐藏字段 `origin?: { kind: 'ema'; interval; period }`，**字段缺失 = 用户划线**。
  右键画的老线全在这一类，所以判断只写 `line.origin == null`；**没有 `origin:'user'`** ——
  那会给每条老线补一次字段（迁移量白送），而缺失本身就够表达。
  `parseOrigin` 认不出的 kind / 非法 period 一律降级成用户划线（宁可少认，不可错认）。
- 字段写入统一走 `withLineFields`（`setLineNote` / `setLineOrigin` 都过它），保证**改备注不丢 origin**。
  「补备注」「补来源」是两条独立路径，各自写各自的字段，不要手搓对象字面量。
- `useDrawings.setPriceLines(lines)`：整体替换当前标的线表。一次点击要同时改**价位 + 告警 + 来源 + 备注**，
  逐条调接口会落中间态存档（关掉就成了一条价对、来源丢的线）。面板是这条路唯一写入口，
  两次点击之间隔着一次渲染 ⇒ 不会读到上一帧的线表，不需要读后写保护。
- 四态（`applyEmaLine` 取代旧 `emaAlertAction`）：
  - `add` —— 找不到对应线 ⇒ 按当前价新画一条（带 origin + 自动备注）；
  - `align` —— 有身份线但价漂了 ⇒ 拉到当前值；
  - `adopt` —— 当前价上已有手画线 ⇒ 收编（补 origin），不新增；
  - `remove` —— 已对齐且开告警 ⇒ 删。
  「已对齐但告警被关掉」走 `align`（先恢复告警），**不是直接删** —— 否则关一次告警再点一下就永远画不回来。
- 为什么要重写：旧逻辑按**精确价**加/取消告警线，而 EMA 每分钟都在动、线停在画它的那一刻 ⇒
  再点就按新价**叠第二条**，两条都画着，面板还看不出自己画过。判据是「线在不在」而不是「价等不等」。
- 回显 `findEmaLine`：**两遍扫，身份优先、备注兜底**。
  第一遍认 `origin`，第二遍认自动备注（`1时EMA50`，`emaAlertNote(intervalLabel, period)` 生成），
  认到后在下一次点击时补上 origin。**必须两遍**：老线一定排在前面（先画的），一遍扫会永远先撞上它，
  带身份的那条永远轮不到 ⇒ 老存档的线永远显示不出「已画」。
- 面板 UI：
  - `.ema-row` 的 grid 从 5 列改成**固定 6 列**（末列留给徽标）；没有徽标的行留空，
    这样各行价位才能纵向对齐（按内容自适应会让每行价位错位）。
  - 行尾徽标 `.ema-mark`：`已画`（`--down`）/ `待对齐`（`--muted` + 左红条淡到 0.4 透明度）；
    列头 `已画 N`（`.ema-col-marked`）。
  - 行 title 写全：「图上已画线「备注」= 价位，偏离 x%，再点一下删掉 / 点一下对齐到 y」。
    两个分支都写清，用户才知道同一行点下去会做不同的事。
- 孤儿系统线：`origin` 的 (周期, 档位) **不在当前 intervals×periods 配置里**（用户删过 EMA 目录/周期条）⇒
  配不上任何一行。不点一句 `.ema-note` 出来，用户就只能在图上看见一条红线、面板里怎么也找不到。
  判据用**配置**，不用 `scan.levels` —— 某档这次没取到数不代表被删。
- 拖动（`movePriceLine`）**保留 origin** ⇒ 拖过的系统线在面板里显示「待对齐」，点一下即归位。
  这是有意取舍：一条绑了身份的线，点它就是要它回到该在的价；想要「另画一条」得用右键菜单。
  代价是拖完再点会回弹，收益是「面板说画过、图上找不到」这类鬼故事不再发生。
- 验收脚本（都在 `desktop/.workbuddy/tmp`，下次回归直接跑）：
  - `verify-ema-line-echo.mjs`：32 条纯函数断言。依赖 `ema-echo-entry.ts` 用 esbuild 打成 bundle：
    `node node_modules/esbuild/bin/esbuild ../.workbuddy/tmp/ema-echo-entry.ts --bundle --format=esm --platform=node --outfile=../.workbuddy/tmp/ema-echo-bundle.mjs`
    （在 `desktop` 下跑），再 `node .workbuddy/tmp/verify-ema-line-echo.mjs`。
  - `shoot-ema-echo.mjs`：21 条 UI 断言，无头 Chrome 走 `ema-harness.tsx`；**复用用户已开着的 5173 dev server**，
    页面 `http://localhost:5173/.workbuddy/tmp/ema-harness.html`（写 `localhost`，本机解析到 IPv6）。
    覆盖：预置三态各自出对的标记、点漂了那行 `did=align` 且条数不变、点空行 `did=add`、再点 `did=remove`、孤儿提示出现。
    截图 `ema-echo-1-seeded.png` / `-2-after-add.png` / `-3-after-remove.png` / `-4-orphan.png`。
  - `ema-harness.tsx` 本轮改造过：不再给空 `priceLines`，而是预置「已对齐 / 待对齐 / 老存档只有备注 / 孤儿(EMA999)」
    四条线，点击走真实 `applyEmaLine`（原 `onToggleAlert` 已随改名变成 `onToggleLine`）。

## 划线区（2026-10-24 定版）

**范围与命名**：图表上方第二行 `.interval-bar` 里，**从组名「划线」到行尾**那一整块 —— `划线` + `─水平线` +
`╱直线` + 清空（垃圾桶）+ `锁定` + `眼睛` + `告警 N` —— 统称**划线区**（0.1.11 叫「画图」组，2026-10-24 用户定名
「划线」：它管的是划线，不是画布）。新增 CSS：`.interval-bar .chip.with-icon`（图标+文字 `inline-flex`）、
`.chip.danger`（**hover 才**转告警红，平时安静）、`.bar-label.draw-target`（选中态身份字，accent 色）；四个图标
`HLineIcon` / `TrendIcon` / `NoteIcon` / `TrashIcon` 在 `icons.tsx`。

**三态切换规则**（同一块 DOM 换内容，**不是**并排）

1. 平时 —— `划线` `─水平线` `╱直线` `清空`(垃圾桶,danger) `锁定` `眼睛` `告警 N`。
2. 工具态 —— 某一枚线型 chip `aria-pressed="true"`，其余照旧；再点同一枚退出；**落一次点成线后自动收回**；
   锁定时三枚线型 chip 置灰不可点（锁只管拖，但工具态会画新线，所以也挡）。
3. 选中态 —— 整块换成 `[线的身份字]` + 备注(icon) + `告警 / 取消告警`（仅水平线）+ 删除(icon,danger) + `✕`。
   身份字：水平线报**价位**，直线报**序号**。`✕` 与点空白都退出选中。

**五个铁律**（改这块先逐条对）
- 工具态点击 = **落点** `addPointAt(idx, y)`，绝不命中已有线 —— 否则想画新线却把旧线选中了。
- 点**未选中**的线只选中、**不拖动**；已选中再按下才进拖拽。`pointerdown` 分支顺序不可换：
  工具态 → 命中线（未选中 / 已选中）→ 空白（取消选中 + 拖画布）。
- 只有**选中**线才画端点把手、才可拖；未选中线一根把手都不画（不给能抓的错觉，0.1.12 的老口径）。
- 画完**工具自动收回**；两点直线的 `pendingRef` 等待期不算画完（第二下成线才算），Esc / 右键只撤销这一笔。
- 删除只有两条路：**选中 → 编辑栏垃圾桶** 与 **选中 → 按 `Delete` / `Backspace`**；右键不再删线、也不再有「删掉这条直线」。
  键盘删除挂在 `ChartView`（`window` keydown，选中才挂），让路三处：备注弹窗开着（`noteEdit`）、焦点在
  `input / textarea / select / contenteditable` 里、事件已 `defaultPrevented`（顶栏 `EnglishField` 自绘框
  就是靠自己 preventDefault 把退格收走 —— 换成「判断 activeElement」会漏掉它）。删完 `selection` 一并清。

**右键菜单整档移除**：`ChartMenu.tsx` 删除，`KlineCanvas` 的 `ChartMenuHit` / `ChartMenuRequest` / `TrendSeed`
三个类型与 `onMenu` / `trendSeed` / `resetPriceSignal` 三个 prop 一并删。右键现在只剩 `preventDefault()`（挡浏览器
菜单）+ 撤销待定直线。**复位纵向刻度因此只剩图上「刻度已调·复位」小标**这一个入口（它本来就可点，右键菜单只是
第二条路）。`dblclick` 在工具态下不复位。

❗**`.chart-menu*` 那套样式不能删**：侧栏自选行的「从自选移除」菜单（`MarketList` 的 `RowMenu`）一直复用这层壳。
随组件删样式，侧栏菜单会变成一块无底无边的文字。`theme.css` 里规则保留，注释已改写成「图表侧已移除、这套壳只剩
侧栏在用」，回归脚本加了一条断言守住。

**失效口径**：两个 effect 兜底 —— 换标的 / 眼睛隐藏 → `tool` + `selection` 一起清；线数变短（删除 / 清空 /
EMA 面板收回）→ 选中越界即清。**不要**用时间窗或「下次点击顺便检查」：越界那一帧还在画光晕，等于把已不存在的
句柄递给了工具条。类型收在 `src/lib/lineSelection.ts`（`DrawTool = 'none'|'hline'|'trend'`、
`LineSelection { kind:'price'|'trend'; index }`、`isSameLine`）。

**验证**：`.workbuddy/tmp/verify-draw-zone.mjs`（vite preview + 无头 Chrome，真点击/真拖动，**29 条断言**）覆盖
三态、右键不弹自定义菜单、侧栏 `.chart-menu` 样式仍在、点线型→落点成线→工具收回、点未选中线只选中不位移、
选中后拖才改价、告警切换、删除、空白取消选中、两点直线两下成线、锁定时线型置灰、清空两种线一起清。截图
`draw-zone-1-idle.png` / `-2-selected.png` / `-3-final.png`（同目录）。`tsc --noEmit` + `npm run build` 绿；
**Tauri 真窗口未目视验收、未发版**。

键盘删除单独一份：`.workbuddy/tmp/verify-draw-delete-key.mjs`（CDP 真按键，21 条断言）—— Delete / Backspace
各删一条水平线、焦点在顶栏自绘搜索框与备注 `textarea` 里按删除**不误删**（线仍选中）、关掉弹窗再按才删、
两点直线按 Delete 同样删掉；截图 `del-1-selected.png` / `-2-note-open.png` / `-3-trend-selected.png`。

## EMA 系统划线「跟着 EMA 走」（2026-10-24 定版，随 0.1.40 发布）

**用户判据**：「桌面端和 app 端的 ema 分析划的线会出现没对齐，**每次刷新应该自动对齐**」。0.1.39 的语义是
「线停在画线那一刻，行上标『待对齐』，点一下才拉回」—— 用户要的正是把这一下点掉。

- **唯一执行点** `lib/emaAnalysis.alignEmaLines(lines, levels)`（纯函数）：只认 `origin.kind === 'ema'` 的线、
  **只改 `price` 一个字段**（备注可能是用户改过的、告警开关可能是用户关掉的 —— 这一下只表示「同一条线挪位置」，
  不是重新生成）；手画的线一根不碰（连「价格正好落在手画线上」也不收编，两条各司其职）；认不出档位的线
  （配置里删了该档 / 换了周期）原地不动，面板另有「不在当前配置里」的提示；同档撞上多条（旧逻辑叠出来的）
  **全部拉到同一个价**。返回 `{ lines, moved }`，`moved === 0` 时调用方**跳过落盘**（EMA 没走出一个 double 的
  差别就别每分钟写一份同样的表）。
- **触发时刻 = 取数回来那一刻**：`EmaAnalysisPanel` 新增 `onLevels(levels)` prop，在 `setScan(merged)` 之后调
  一次（手动「刷新」与每分钟自动那一轮**本来就是同一条路**，所以只挂一处）。`ChartView` 接到
  `drawings.editPriceLines((current) => …)` —— **必须用函数式写法读提交那一刻的线表**：这一轮取数飞了一两秒，
  期间用户很可能刚拖过某条线，拿闭包里的旧表覆盖会把那一拖连本带利抹掉（`useDrawings` 为此新增 `editPriceLines`）。
- **判据仍是精确相等**（`line.price === level.value`），故意不设容差：面板与对齐用的是同一个 `lastEma` 算出来的
  同一个 double，落盘再读回来也还是那个数；设了容差就会出现「差一点点也算对齐」，于是面板说「已画」、图上的线
  却明显偏着。`findEmaLine` 的 `aligned` 与 `alignEmaLines` 的目标值同源，两边不会各说各话。
- **「待对齐」这一态保留但收窄**：只剩「刚被拖过（下一轮拉回）」与「这一档这一轮没取到数」两种短暂情形；
  点那行照样立刻拉回（`applyEmaLine` 的 `align` 分支留着就是为这个）。
- **验证**：`.workbuddy/tmp/verify-ema-autofollow.mjs`（vite preview + 无头 Chrome + 真 localStorage，**20 条断言全绿**）：
  画线 → 直接改 localStorage 造出「漂了」+ 补一条手画线 → 重载 → 打开面板等一轮 → 断言系统线被拉回面板值、
  手画线一字未动、线数不变、行上仍是「已画」；再点一次「刷新」断言**仍然只有一条且仍等于面板此刻的值**。
  截图 `ema-follow-1-drawn.png` / `-2-aligned.png`。
- ⚠️ 脚本本身踩到两个坑（下次写同类断言直接用）：① 图表上下有**两条** `.interval-bar`（周期条 + 指标条），
  `querySelector` 只取第一条 ⇒ 「没找到『EMA分析』入口」误报；② spawn 出去的 vite preview 不 `kill()` 会让
  node 事件循环不退出 —— 打完结果一直 running（看着像卡死），还占着 4173 挡下一轮；
  ③ 幂等断言**不能写「价位与上一轮完全相等」**：EMA 是活的，两轮之间现价动一点它就动一点，线跟着动才是对的，
  正确口径是「仍然只有一条 且 仍等于面板此刻的值」。


## MA 分析（2026-11-05，随 0.1.63 发布）

EMA 面板泛化成**一族均线一处实现**，新增 MA 入口（周期条右端两枚 chip：`MA分析` / `EMA分析`，同一时刻只开一族）。

- `lib/emaAnalysis.ts` → `lib/maAnalysis.ts`，`EmaAnalysisPanel` → `MaAnalysisPanel`：类型改 `Level*`，
  函数加 `kind: LevelKind = 'MA' | 'EMA'`（`analysisWindow / lastLevel / levelCurve / levelNote / findLevelLine /
  applyLevelLine / alignLevelLines / isSystemLine`），`splitLevels / mergeScan` 与族无关保持原样。
- `PriceLine.origin.kind` 扩成 `'ma' | 'ema'`；自动备注 `1时MA20` / `1时EMA50`。MA 的自动名正则必须带
  `(?<!E)MA\d+`，否则 `1时EMA50` 会被 MA 当成自己的线（清空划线会误收另一族）。
- 回显、自动跟随、清空划线、孤儿提示全部按 `origin.kind` 过滤：两族互不认领、互不挪线。
- 面板扫描缓存 key 加上族名（`kind|market|symbol|source|intervals|periods`），否则 MA 面板会先读到 EMA 的缓存价。
- CDP 验收脚本 `.workbuddy/tmp/check-ma.mjs`：浅/深两套；断言画线落盘 `origin.kind='ma'`、EMA 面板 `drawn=0`、
  切回 MA 仍 `drawn=1` 且价格随刷新自动对齐。截图 `ma-analysis-light/dark.png`。

## 周期条后台预热（2026-11-21，切周期不再等一次往返）

**症状**：切周期明显慢，尤其切到「一阵子没看过」的周期 —— 骨架 + 遮罩 + 一次完整往返。
**根因不是网络**：`lib/klineCache` 的 LRU 只留 **6 条**，而默认周期条就有 **8 个** chip，
一轮扫过去互相挤掉，于是大多数切换其实是冷启动。

**改法**：新增 `lib/klineWarm.ts`（纯函数 `planWarm(slots, now, current)`），`ChartView` 里一个 effect 驱动：
- 只暖**周期条里的**周期；当前周期永远跳过（它有 2s 末根链路）；
- 每条按 `WARM_FRESH_MS = 60s` 轮转重暖；相邻两个请求至少隔 `WARM_GAP_MS = 1.5s`，同一时刻只有 1 个在飞；
- 从没暖过的（`fetchedAt = 0`）到期时间算 0 ⇒ 冷启按周期条顺序铺开，8 个约 12s 铺完；
- 失败记 `WARM_FAIL_BACKOFF_MS = 30s` 退避（**取回空数组也算失败**，否则它会一直最饿 ⇒ 1.5s 打一次的死循环）；
- 窗口不可见**照跑**（用户 2026-11-21 明确要求：宁可多几个请求，也要随时切回来都是现成的）；
- 落缓存走 `mergeRefreshedKlines(bars, recallKlines(key))` —— 只换重叠段，**别把翻旧页补出来的长历史截短**；
  effect 卸载（人切走了）也照样落库，只是不再排下一个。

**配套**：`klineCache` 的 `MAX_ENTRIES` 6 → **16**（≥ 一整条周期条），新增 `klineFetchedAt(key)`（只读、
不刷 LRU）；`KLINE_FRESH_MS` 15s → **60s**（当时与预热同口径 ⇒ 切到暖过的周期一个请求都不发）。
⚠️ **这条口径当天晚些时候被推翻**：切周期改成双段式，`KLINE_FRESH_MS` 定在 **5s**，见下节。

**验证**（真链路，无头 Chrome + CDP，脚本 `desktop/.workbuddy/tmp/verify-kline-warm-cdp.mjs`）：
Gate 永续 BTC_USDT，8 个 chip：冷启 0.37s 首屏 15m → 1.98s 起每 1.5s 一个周期，11.5s 铺完 1m/5m/30m/1h/4h/1d/7d，
**15m 全程只被首屏取过一次**；第二轮每个周期 **60.0~60.2s** 后重暖（`WAIT_MS=80000` 那次实测）；
点「1m」→ **没有整段请求**（命中缓存）、只出现 `limit=1` 的末根轮询。8 条断言全过。
纯逻辑用例：`.workbuddy/tmp/verify-kline-warm.mjs`（12 条，含退避/并列/容量/不截短历史）。

⚠️ 脚本坑：`const URL = ...` 会**遮蔽全局 `URL` 类** ⇒ `new URL(u)` 抛错被自己的 try/catch 吞掉，
现象是「一条请求都没记到」。常量改名 `PAGE_URL` 即可。

## 切周期双段式加载（2026-11-21 晚，推翻「缓存先上屏」）

**要求**（用户原话）：切周期若还要加载最新，不该直接展示已缓存的 K 线图，应该先「加载中」，最新这段回来才展示
—— 整个周期的 K 线加载是**双段式**。

**旧行为为什么不行**：命中缓存就同帧上屏，几十秒前那段先铺上去、随后静默换成最新，图在眼皮底下自己变一次，
末几根还与旁边的最新价对不上；而「同帧上屏」本来是给「切周期慢」配的解药，预热之后已经不需要它顶着了。

**改法**（只动桌面端。Android 一直是这套：`displayCandles` 在 `rawBase != baseOf(selected)` 时返回空列表 ⇒
`ChartLoading` 骨架 + 遮罩，数据回来才落图）：
- `ChartView` 取数 effect 里 `fresh = cached != null && isKlineFresh(klineKey)`：**只有 fresh 才把缓存放上屏**，
  否则 `setCandles([])` + `setLoad({ loading: true })`（画布走 `n === 0` 的骨架分支）；
- `KLINE_FRESH_MS` 60s → **5s**（≈ 两个实时节拍）：5s 内来回对比两个周期仍零等待、零请求，更旧的缓存不再顶前面；
- 预热调度用**自己的** `klineWarm.WARM_FRESH_MS = 60s`，两者已解耦（别为了切换把预热也改小，会变成每 5s 全刷一遍）；
- 缓存从此只当**退路**：请求失败 / 回来是空数组 → `setCandles(cached)`，没有缓存才弹「重新加载」空态；
  旧 catch 里那句 `if (!alive || cached != null) return` 会把遮罩**永久留住**（loading 从不撤），一并修掉；
- 加载态里 2s 实时帧不会污染：`applyLive` 遇到 `prev.length === 0` 直接 return。

**代价（用户已知情）**：每次切周期都等一次往返，实测遮罩 ~0.3~0.6s（1m/limit=200，币安）。换来的是「看到的一定是最新」。

**验收**：`desktop/.workbuddy/tmp/verify-two-phase-load-cdp.mjs` 13 条全过 —— 切 1m 先遮罩再上图、期间发 `1m/200`；
5s 内点回 15m 无遮罩无整段请求；隔 6s 再切同一周期又先遮罩。截图 `two-phase-0-loading.png`（骨架+转圈，无蜡烛）。
纯逻辑 `verify-kline-warm.mjs` 同步改成断言 5s 窗口 + 预热 60s 另算。

⚠️ CDP 桩的坑：`Page.addScriptToEvaluateOnNewDocument` 在 document_start 跑时 `document.documentElement` 可能是 null，
`observe(...)` 抛 TypeError 会**连带跳过后面装 fillRect 钩子那段**，现象是 `fills`/`loadingSeen` 永远 0
（断言全在假通过/假失败）。观察根写 `document.documentElement || document`，两个 try 分开。

## 周期数据只有一个来源：`lib/klineStore`（2026-11-21）

**起因**（用户两句话）：
① 「现在每个周期都有缓存，均线分析是不是可以基于这些缓存？周期和均线应该统一数据来源。
   均线分析刷新时，刷新的数据图表上是否也可以用？」
② 「指标取数、副图取数应该都从这个缓存取」。

**改前是两条（实为五条）独立的取数链**：图表 `fetchKlines(fastBars 200~330)`、均线面板
`fetchKlines(analysisWindow 500~1000)` 每 60s 扫整条周期条、周期预热 7 个周期、迷你走势
`fetchKlines('1h', 24)`、持仓量副图 `fetchOpenInterest` 每 10s 整段重拉。面板那 8 个请求里，
7 个正是预热刚暖过的 —— 同一份行情反复拉。

**现在**：`loadKlines({ market, symbol, source, interval, want, freshMs, notify })`
- 命中条件（`klineCache.canServeFromCache`，纯函数）：有数据 + **根数 ≥ want** + 没超 `freshMs`；
- `want` 各自声明：图表 `fastBars`(200)、面板 `analysisWindow`(500)、迷你走势 24；
  缓存够长就直接给（长的给短的用安全 —— 尾部对齐、末尾就是最新），**短的自己截尾**
  （`useSparks` 必须 `bars.slice(-24)`，否则拿到 500 根、走势图形状就变了）；
- `freshMs` 两档，别混：图表 5s（`KLINE_FRESH_MS`，末几根让 2s 链路追）、面板 0（「刷新」必须真取）；
- 同 key **in-flight 去重**（`flying.want >= want` 搭车，不够就等它落地再取一次）；
- 请求 `limit = max(want, 缓存已有长度)`，绝不拿 200 根去换 500 根；
- 写回后 `notify: true`（面板传）→ 图表订阅 `subscribeKlines`，对**当前周期静默合并**
  （`mergeRefreshedKlines`，不盖遮罩、不动翻页历史；prev 为空时不插队）。

**`rememberKlines` 改成「只增不减」**：同一 key 现在有三个写者（首屏 200 / 补齐后的历史 / 面板 500），
谁后写谁说话会把长的那份砍成短的。短的进来只换重叠段，更老的历史原样留着。
`MAX_ENTRIES` 16 → **32**：面板一轮就把整条周期条灌进来，16 格会被它挤掉图表最近用的那几个。

**持仓量副图**：`loadOpenInterest`（`lib/klineStore` 里独立的一份 Map + inFlight，
key = kline 口径 + `|oi`，`OI_FRESH_MS = 10s`）。OI 是独立接口、不吃 K 线缓存；10s 新鲜度
省的不是稳态轮询，而是**切周期/标的回来那一下**与并发去重。

**⚠️ 2s 实时轮询那一发（`fetchKlines(..., 1)`）绝不能走 store**：它只要「最新一根」，
走统一入口会命中缓存、拿回整段（`bars[0]` 是最老那根 ⇒ 图上直接画错），而且每 2s 写缓存 + 通知订阅。
源码里留了注释钉住这件事。

**验收**（`desktop/.workbuddy/tmp/verify-unified-store-cdp.mjs`，23 条全过）：
打开面板 → 8 个周期各 1 条 `limit=500`；关掉面板 5s 内切周期 → **零请求、零遮罩**
（缓存是刚取的最新一段，不违反双段式）；面板重扫期间图不出遮罩、不变空；迷你走势照常；
持仓量直调两次 `sameRef === true`（命中缓存）。
纯逻辑 `verify-kline-store.mjs` 24 条（命中三条件 / 只增不减 / 订阅通知 / merge 口径）。
回归：双段式 13、蜡烛共线 5、价签悬浮 17、预热 13 —— 全绿。

**⚠️ 这一轮最大的坑不在业务代码里**：CDP 脚本突然「零输出 + SIGTERM」，看着像 node 炸了。
真因是 `spawn(chrome)` **继承了父进程的 stdout**，Chrome 不退出 ⇒ 管道永不 EOF ⇒
`node x.mjs | tail` 一直等到超时被工具杀掉。`cdp-lib.mjs` 的 spawn 现在带 `stdio: 'ignore'`
并在 `close()` 里 kill。以后再遇到「脚本零输出」，先怀疑管道/子进程，别怀疑业务。

## 均线分析的线：默认无价签、不告警、对齐不再需要人点（2026-11-26）

同一轮需求的双端落地（Android 侧见 `android.md` 同日同名小节）。桌面端没换存储 —— `PriceLine`
早带 `origin` 身份，改的是**默认值**与**动作语义**。

- **默认值按来源分**：`lineBadgeVisible(line)` —— 系统线（`origin != null`）默认**不露价签**，
  手画线默认露。`addPriceLine(..., alert = false, ...)`：从面板画出来的线**不告警**。
- **`bindPriceLine` 不再接收 `alert`**（原来签名里有一个 alert 参数，每次收编都把
  「要不要响」重置一遍 —— 这就是「点对齐把我关掉的告警又打开」的病灶）。现在它只改
  `price` / `origin` / `note`。**对齐只改价位，`showBadge` 与 `alert` 是用户的选择，一律保留。**
  ⚠️ 真实 bug：收编一条**原来手画**的线时，`showBadge` 隐式值会跟着身份翻转（手画默认露 →
  系统默认不露）⇒ 价签凭空消失。修法是把**当时**的显隐钉成显式值再翻身份
  （`if (l.showBadge == null && l.origin == null) next.showBadge = lineBadgeVisible(l)`）。
- **`LevelLineDid` 去掉 `'align'`**：`applyLevelLine` 只剩三态 —— 已画过 → `remove`（**直接删**）、
  价位上已有手画线 → `adopt`（收编）、否则 → `add`。按钮文案随之收敛成 `画线 / 删除划线`，
  状态文案 `图上未画线 / 图上已画 <价格>`（去掉了「偏离 xx%」）。
- **对齐全自动**：`ChartView` 的 `onLevels` → `alignLevelLines(lines, kind, levels)`，每轮取数回来
  调一次，面板**不需要**再给用户一个「对齐」按钮。
- **面板行标记分红黄两档**（`theme.css`）：`.ema-row.on` 红（挂了告警会响）+ 左缘红条；
  `.ema-row.mark` 黄（只是记号，**默认落这里**）—— 不铺底、只留 3px 黄条；`.sel` 仍是淡黄底 +
  accent 内描边。TSX 里按 `line.alert` 二选一。红这一档专留给会响的线，语义与图上一致。
- **手动开关**：选中线的动作条上本来就有「告警 / 取消告警」与价签两枚 chip（`setPriceLineAlert`
  / `setLineBadge`），默认关只是默认值变了，入口不动。
- **校验**：`tsc --noEmit` 通过；6 组 node 断言（默认值、收编保留 alert、价签钉住、删除语义、
  身份认领、备注保留）全过。

## 水平线去掉两端抓点：任意位置按下就拖（2026-11-26）

> ❗**2026-11-27 定版收窄**：「无抓点、任意位置可拖」保留，但**只对已选中那条生效** —— 合进来的
> 0.1.76（2026-11-25 用户「不管什么线，都要先选中才能编辑」）把「按下即抓」整条退回了。
> 所以下面这段里的「按下即抓、松手不动就是纯选中」现在读作「**选中之后**按下即拖」；
> 未选中时按下只做选中、这一下继续拖画布。`PRICE_BODY_GRAB_PX` 与 `grabPriceOffset` 都没变。

用户：「桌面端的水平线应该去掉抓点，任意位置都应该可以拖拽。如果 app 端有这个问题，也一起修改。」
这是一次**明确的设计反转**，覆盖 2026-11-21 的决定（当时用户报「上下移动图表，直线穿过的位置变了」，
于是把改价入口收成两端各一枚半径 7px 的圆点，线身只负责选中）。

- 删掉 `hitPriceHandle` / `PRICE_HANDLE_INSET` / `PRICE_HANDLE_HIT_PX`；改用
  `PRICE_BODY_GRAB_PX = 8`（与直线线身同值）的命中带 —— `hitLine(y)` 现在同时是「选中」和
  「按住拖」的判据，按下即抓、松手不动就是纯选中。
- **顺序变了**：直线端点 → 直线线身 → 水平线。交叉处让直线先挑（它那边有两档语义）。
- 新增 `grabPriceOffset`：抓取带有 8px，指针落不到线心，按下那一刻记下「线比指尖高多少价」，
  逐帧加回去 —— 线只跟位移走，第一帧不跳到指尖（早先抓圆点时同样跳，只是半径小看不出来）。
- **选中态改由对称外发光表示**（`SEL_HALO_ALPHA = 0.22` / `SEL_HALO_WIDTH = 5`），
  与 App 的 `LINE_SELECTED_HALO_ALPHA` 同一口径：不换色（红/黄是语义）、不加粗（会把对价带偏，
  11-15 踩过），只加一道对称的柔光。删掉圆点后总得留个「选中了谁」的信号。
- ⚠️ 2026-11-21 那个误抓风险**没有消失，是被接受了**：线横贯全宽，抓取带就是一条横切画布的走廊，
  竖向平移图表时起手压在线上附近 4px 内仍会改成拖线。日后要收敛就缩带宽，别把把手加回来。
- 验证：`verify-hline-drag.mjs`（CDP + 真构建产物）**15/15 通过** —— 线中段竖拖改价、原把手位置
  （左端 12px）也能拖、只点不拖不动、离线 40px 竖拖只平移图表、锁上拖不动、源码里把手代码清零。
  注：改价时量程不动，所以线的像素 y 严格跟着 `dy` 走，脚本可以累积推算下一次该按哪儿。

## 画线三档配色：普通＝中性（黑/近白）、选中＝黄、告警＝红（2026-11-26）

用户：「水平线、直线改为黑色，选中状态统一为黄色，告警线统一为红色。双端都改」
追问后定下两条口径：①**黑色按主题自适应** —— 深色主题纸色是 `#0a0c11`，纯黑压上去等于线消失，
所以深色用近白；②**选中压过告警**（正在操作的那一条先看见黄，取消选中立刻回红）。

- 新 token `--line-plain`（两套主题各一值：浅色 `#14161a`、深色 `#ecedef`，数值与 App 的
  `Ink` / `InkLight` 完全一致）；`--line-mark` 的语义**收窄成「选中黄」**，不再是「普通画线黄」。
- `Palette` 加 `plain` 字段；水平线、两点直线、划线价签、备注牌四处取色统一成
  `picked ? p.line : line.alert ? p.down : p.plain`。桌面端的 `TrendLine` 没有 alert 字段，
  所以直线实际只有「普通 / 选中」两档。
- 备注牌与右轴价签 **牌底 = 线色**，字色 `picked ? onAccent : paper`（黄底配深字、中性/红底配纸色字）。
  旧写法「告警红底纸色字、普通黄底深字」作废。
- 选中仍保留那道对称外发光（`SEL_HALO_*`），但它已退成辅助信号 —— 主信号是线色。
- 面板 `.ema-row.mark::before` 从 `--accent` 改 `--muted`：黄这一档专给「选中」，
  否则「面板黄＝已画、图上黄＝选中」两套说法打架。
- 验证：`.workbuddy/tmp/verify-line-colors.mjs`（CDP + 真构建产物 + **读画布像素**）
  **19/19 通过** —— 浅色普通线 rgb(20,21,25)、选中 rgb(241,187,9)、挂告警后取消选中
  rgb(224,47,68)、再选中又回黄；深色普通线 rgb(236,236,239)、选中 rgb(246,187,14)、
  直线 rgb(236,237,239)。脚本采多个 x 取众数，避开均线/蜡烛压线；判据用「色相档位」而非精确值，
  抗锯齿也不误判。踩坑：`about:blank` 是 opaque origin，碰 localStorage 直接 `SecurityError`，
  要**先导航到同源再 setItem**；`.interval-bar` 这个类名指标栏与划线区共用，`at(-1)` 常拿到指标栏。

## 画线可切虚线：线型是用户的选择，与颜色正交（2026-11-26，双端）

用户：「支持将实线设置为虚线，双端都支持」。

- **字段**：`PriceLine.dashed?: boolean` / `TrendLine.dashed?: boolean`，**缺省 = 实线**
  （只有显式 true 才落字段，改回实线就删字段 —— 与 `note` 同一套「空值不落字段」口径）。
  ⚠️ `parseLineStore` / `finiteLine` 都是**白名单解析**，加字段必须同步改解析，否则刷新就丢。
- **setter**：`setLineDashed` / `setTrendDashed`（纯函数）→ `useDrawings` 的
  `setPriceLineDashed` / `setTrendLineDashed` → 划线区编辑条多一枚 chip「虚线」
  （文本 + `aria-pressed`，与「价签」同一口径：文案是状态名，不是动作名）。
- **绘制**：`DRAW_DASH = [8, 5]`（CSS px）。发光与线身用**同一个 dash** —— 虚线下面垫一条
  实心柔光，看着还是实线。每条线画完 `setLineDash([])` 复位，别渗给最新价那条。
- ⚠️ **6/4 试过，1 倍屏读不出断开**：1.5px 线本身抗锯齿，空隙被两端半透明吃掉一半，
  实测真空只剩 2px，4 倍放大才看得清。改 8/5 后真空 3px、覆盖率 0.78，正常大小就是虚线。
  **这条只能靠截图/像素验证，看代码看不出来。**
- 验证：`.workbuddy/tmp/verify-line-dash.mjs` **14/14** —— 实线覆盖率 1.000 → 虚线 0.782、
  断口 79 处、刷新后仍虚、再点「虚线」恢复实线且存档里字段消失。
  ❗判据必须看 **alpha**：画布是透明的（底色来自 CSS），空格子读出来是 `rgba(0,0,0,0)`，
  只判 RGB 会把它当纯黑，虚线的空隙全被自己填平（第一版就是这么假通过的：coverage 0.973）。

### 十字光标进右侧「未来区」（2026-12-02）
- 视窗右侧留白（`rightOffset`，默认 3 根、上限 75% 屏宽）本来就是「未来的槽」，此前
  被两处夹取挡死：`chartMath.indexAt` 把横坐标夹回末根、`cross.onBar` 又挡住竖线与时间标。
- 新纯函数 **`barIndexAt(v, fraction, barCount)`** = `xOf(i)=(i-start+0.5)*slot` 的严格反式，
  **两端不夹**；`crossRef` 加 `future`：`index = clamp(round(bar), rs, re)`，
  `onBar = index <= n-1`、`future = index > n-1`。`indexAt` 保留（读数与命中仍按真实 K 线）。
- 未来槽：竖线照画；时间标 `timeAtIndex(list, index, ivMs)` 外推 + 前缀 `PREDICT_PREFIX`
  = `预测 `、底色 `p.label`（`--muted`）；价格标与顶部 OHLC 不动（未来区仍读最新一根）。
- ⚠️ 验收脚本里的像素判据**不能拿「ink@0.7 混纸色」的精确值去对**：1.5px 线落在分数像素上
  会抗锯齿摊成两列半强度，精确值全部漏判。改用「沿 ink→paper 轴的投影 t∈[0.25,1.05] 且
  三通道一致」，并用**同列基线差值**（多 >=30% 覆盖率）判「竖线出现」—— 右缘那几枚价签
  本来就在该列占 ~10%，绝对阈值会假失败。
- 验证：`.workbuddy/tmp/verify-crosshair-future.mjs` 6/6（0.10→0.50、mutedRun=94、
  真实 K 线 inkRun=69）；放大图确认文案「预测 12-02 10:00」。

## 划线默认形态（2026-12-03）
- **缺省 = 虚线 + 不挂价签**：手画的水平线 / 两点直线、均线分析代画的线，口径完全一致。
- `PriceLine.dashed` / `TrendLine.dashed`：**字段缺失 = 虚线**，显式 `false` = 用户改回实线；
  判断一律 `line.dashed !== false`（KlineCanvas 两处 setLineDash、ChartView 的 selectedDashed）。
  `setLineDashed` / `setTrendDashed` 也跟着反过来：改虚线删字段、改实线存 false。
- `lineBadgeVisible(line)` = `line.showBadge === true`。按 origin / 自动备注名分档那套
  （`AUTO_NOTE` 正则、「用户线显示、系统线隐藏」）已整档删除；`bindPriceLine` 收编时
  不再钉 `showBadge`（默认是常量，不会因为换身份自己翻面）。
- 存量存档**不需要迁移**：语义一翻，老线（没有这两个字段）自然读成虚线 + 无价签。

## 主图不画横向网格线（2026-12-03，画布纯白）
- `KlineCanvas` 主图不再用 `gridLines(mainR)` 铺横线；`drawSkeleton` 里那一份也一起删了
  （骨架有横条、数据一到横条消失 ⇒ 每次切周期闪一下方格纸），骨架只剩副图分隔线；
  `SKELETON_RANGE` 常量随之删除。
- 代价（写进代码注释了）：主图**价位参照只剩右缘浮动价签**（最新价 / 极值 / 十字光标 / 划线价位牌）——
  右轴固定档位数字 2026-11-15 就已经不画了，所以删网格后图上没有任何固定刻度。
- `.chart-canvas` 显式 `background: var(--surface)`（浅色主题 = 纯白 #fff），
  不再靠「canvas 透明、底下卡片透上来」。
- `p.grid` 现在只服务**副图分隔线 / 零轴**（区块边界，不是方格纸）；副图刻度
  `gridLines(range,2)` 取首尾两条照旧。
- Android 未跟改（用户点名桌面端）。

## K 线皮肤级改造（2026-12-05，不换库、只动绘制层与布局）
- 用户嫌「视觉土/糊 + 布局密度不合理」，路线拍板「先给皮肤级改造」（不迁 klinecharts/lightweight-charts，
  交互层 2200 行零改动）。
- **副图高度不再有常量**：`SUB_PANE_H` 删档 → `paneHeight(availH) = clamp(90, round(availH×16%), 150)`
  （首帧 availH≤0 回退 110）。`ChartHeights` 新增 `paneH` 字段，副图所有 `k × 每块高` 走 `gh.paneH`，
  **别再 import 已删除的 SUB_PANE_H**。
- 涨跌色 = 币安现役 **#0ecb81 / #f6465d**，两套主题同色相；改色时 theme.css 里 flash-up/down、
  ema-on(-hover)、.sr-retry 的 rgba 派生要一起动（这些是散落的硬编码 rgba，不是 var 引用）。
- 绘制细节：draw 开头 `lineJoin/lineCap='round'`（只影响描边）；刻度字体 11px（原 10）、
  `READOUT_LINE` 14（原 12）；十字光标 1px/α0.9（原 0.5/0.7）；量柱 α0.55（原 0.8，币安口径量柱淡一档）。
- 回归脚本：`.workbuddy/tmp/chartSkin-verify.mjs`（chartHeights 纯函数）、`verify-chart-skin.mjs` /
  `verify-chart-skin-sub.mjs`（无头 Chrome 断言新色上屏 + 不溢出 + 量柱半透明），留着可跑。
- 遗留可选项（用户没点）：MA/EMA 调色板、空心蜡烛、切换动画。

## 读数牌鼠标跟随（2026-12-05，不再常驻右上角）
- K 线详情读数牌（开/高/低/收/涨幅 + MA/EMA 行）改为**跟随指针的悬浮窗**：指针离开画布整块消失
  （旧「常在、离开读最新一根」口径作废）；悬停列读那根 / 未来槽读最新（只认横坐标口径不变）。
- 位置：指针右上（x±14 / 上~10px），快出右缘翻左、快出顶缘翻下，再 clamp 回绘图区。
  可见性口径 = `cross && index∈[rs,re]`（与十字光标竖线同口径）。副图读数（各副图左上角）不跟。
- 回归：`.workbuddy/tmp/verify-readout-follow.mjs`（pointermove 派发 + alpha 200~233 垫子扫描）。
- **纵线没有 K 线就不出牌**（同日追加）：可见性条件 = `cross && cross.onBar && index∈[rs,re]`
  —— 未来槽/留白不展示（读「最新一根」与光标位置对不上，用户点名去掉）。

## 均线分析参与预热（2026-12-05）
- 预热根数升级：ChartView 新增 `warmWant = max(fastBars, initialBars, analysisWindow(MA 目录))`，
  预热不再只暖 200 根 —— 面板要 500~1000 根，短缓存永远命中不了（klineStore.want 判据）。
- 面板取数分档（MaAnalysisPanel）：手动「刷新」= freshMs 0（真取，点了没动会被当成坏了）；
  打开 / 切配置 / 自动刷新 = freshMs WARM_FRESH_MS（60s，吃预热缓存）。开面板从 11.5s → 0.6s。
- 周期集合无需扩：面板范围 = 周期条 × 目录，与预热天然同源。
- 回归：`.workbuddy/tmp/verify-ma-warm.mjs`（对比冷/热出表耗时 + 手动刷新完成）。

## 详情 Tab 总闸 + 右键取消选中 + 划线黄指针（2026-12-08，未发版 dev 验收中）
- **主图详情牌改 Tab 总闸**：不按 Tab 一律不显示；按住 Tab 悬停真实蜡烛列读对应根、
  否则读最新 K。2026-12-05 的「悬停即显示 / Tab 优先强制最新 K」两条口径**全部作废**。
  判据唯一出处 = `chartLayout.readoutSource(tabHeld, cross, rs, re, n)` → `'hover'|'latest'|null`；
  KlineCanvas 的 plateAnchor 按 source 二分支（hover 锚指针、latest 锚末根+最新价）。
  **副图读数带不跟总闸、保持常驻**（用户拍板）。断言 `.workbuddy/tmp/2026-12-08-detail-tab/verify-readout-source.mjs`。
- **右键 = 退一步**：`onContextMenu` 在挡浏览器菜单之外追加「取消选中」（与 Esc 同口径）；
  画一半直线的右键撤销保留，两动作合并一次 draw。
- **划线时指针变黄**：`CursorKind` 三形态 `''|'on-line'|'drawing'`；工具态（含直线预览期）
  pointermove 一律 `drawing`；`applyCursor` 切 `.chart-canvas.is-drawing` 类；
  theme.css 黄箭头位图（同默认箭头路径，fill `%23f7b90c`=--line-mark，热点 2 1）。
  画完/Esc/右键收回工具即回默认箭头。
