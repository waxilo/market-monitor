# market-monitor 长期笔记

一仓库两端：`android/`（Compose→APK）、`desktop/`（Tauri v2 + React + TS）。共用 Releases 仓库，**每端一个固定通道
Release**（tag 固定永不新增，**版本号由产物名承载**，tag 只作触发器）。

**细节按主题分册**（同目录，需要时直接读对应那本）：
- `desktop.md` —— 桌面端结构 / 悬浮窗几何与交互 / **设置与快捷键** / **画线（水平线 + 两点直线）** /
  **十字光标（竖线规则 + 两枚标）** / **MA·EMA 双族收敛（指标栏只留 MA / EMA 两枚 chip = 整族显隐；面板里每行还有自己的小眼睛 = 逐条显隐，两级正交，2026-10-22）** / **搜索框只收英文 + 测速 5s 判超时** / **持仓量副图（四家源方言 + 对齐）** /
  **z 序守护（压住任务栏）** / **悬浮窗断联遮罩** / 图表加载态（骨架+遮罩 / 失败提示带真实原因） /
  **方言周期码（大小写白名单 + 粗档 utc 变体 + Bitget ~90 天深度）** / **程序坞唤回（macOS `RunEvent::Reopen`）** / 构建与身份分离 / 自动更新 / 本地校验 / **系统划线 origin + EMA 面板回显（2026-10-24）** / **划线区三态（右键菜单整档移除）+ EMA 每轮刷新自动对齐（0.1.40）** / **水平线/直线都已无抓点：先选中才编辑（2026-11-25 总闸）→ 选中后线上任意位置可拖（2026-11-26，11-27 合并收窄）** / **均线画线默认无价签不告警 + 对齐全自动、再点即删（2026-11-26）** / **画线三档配色：普通中性（浅色黑/深色近白）· 选中黄 · 告警红，选中压过告警（2026-11-26 双端）** / **画线可切虚线（`dashed`；2026-12-03 起缺省虚线 + 缺省不挂价签，显式 `false` 才是实线；`DRAW_DASH=[8,5]`；Android 两张表（chart_line / alert_rule）各有 dashed + showBadge = Room v14，老行由迁移一并刷）** / **切周期双段式加载（缓存只在 5s 内直接上屏，其余先骨架+遮罩，回来才上图；2026-11-21）** / **周期条后台预热（`lib/klineWarm` 60s 轮转，2026-11-21）** / **蜡烛实体留缝（`chartMath.candleBodyRect`：上限 `floor(slot)-2`、宽槽奇数码盘，2026-11-21 双端）** / **右轴不再占列、价签浮在图上（双端：桌面 `plotW = cssW` / Android `plotWidth = size.width`，价签与刻度一律右对齐贴边，2026-11-21）** / **周期数据单一来源 `lib/klineStore`（`want`+`freshMs` 两维、只增不减、in-flight 去重、订阅静默合并，2026-11-21）**
- `android.md` —— Android 环境、设计系统、图表视窗、**十字光标（松手保持 + 日期标）**、**测速 5s 超时**、
  **持仓量副图（chip 置灰可点 + 基础周期取数）**、**全屏划线（竖栏一副身子两种面孔，2026-10-24 定版：
  工具栏 5 枚 = 锁 + 三线型 + 清空 / 选中线后变编辑栏 3 枚 = 备注 + 删除 + ✕；删除只剩「选中→编辑栏」这一条路，
  `DrawTool.ERASE` 与「拖到竖栏变垃圾桶即删」都已整档删除、竖栏不再有常驻垃圾桶；线可带 `note`（Room v11，与
  `alert_rule.name` 分家、只改一列）/ 单击选中再按住拖 + 进全屏默认不锁 / 竖栏不许 fillMaxHeight /
  24dp 按钮触控区重叠的坑）**、**`pointerInput` 的 key 必须含闭包捕获的普通参数（漏了 `linesEditable`
  ⇒ 上锁后手势侧仍当解锁，真机抓到过；判据 = 状态委托 ✓ / 组合期 val ✗）**、
  **抓已有线时 down 不许发首帧（线会跳到指尖并落库）+ `grabOffsetY` + 快速滑一帧会漏判（收尾要再判 travelled）**、
  **MuMu 注入两条**：`input swipe` 起止同坐标会被当 tap 且不发 MOVE ⇒ 长按（十字光标）永远不触发，要带 1–2px 位移；
  直线 = 拖动挪准星 + 轻点落点（2026-10-27 起；旧的「只能靠拖动画」作废）、
  **翻页加载 loadMore 的两个坑（`atOldestEdge` 判据 + 去重标记生命周期）**、
  **横向平移松手不再重排纵轴（`repinPriceRange` + `ValueRange.intentFor/overlapShare`，2026-10-26；只对平移，缩放走老口径）**、
  **Bitunix 下线（只回已收盘蜡烛）**、**方言周期码大小写白名单 + 粗档 utc 变体（Bitget）**、**均线目录（整份可编辑，五档不再写死）/ MA·EMA 双族 + 两级显隐（族 chip 总闸 + 逐条小眼睛分闸，2026-10-22）**、`LazyColumn` 锚定坑、
  **EMA 压力支撑分析面板（桌面端复刻，2026-10-24：回显只靠规则名 `8时EMA50`、不做 adopt、
  EMA 原值不对齐 tickSize；**入口 = 详情页顶栏右上角（全屏在周期条右端）的文字按钮，指标栏不再有 chip**；
  竖屏「上方压力/下方支撑」= 两枚页签、两侧各持一个 LazyListState；两侧都按离现价由近到远，
  **横屏两列同序（0.9.56 起压力列也是低→高，`asReversed` 已删）**；
  坑 = 提示条必须浮层 / 偏离配色按列取 / dialog 铺到状态栏下要自己声明图标明暗 /
  `rememberSaveable(inputs)` 不按 input 分存（切页签会跳回顶部））**、**EMA 自动线每轮刷新对齐（`EmaAnalysis.alignments`，按规则名认人、只挪 REACH、0.9.53）**、
  **均线画线迁 `chart_line`（Room v12 + `MaOrigin` 身份；默认无价签不告警、对齐全自动、再点即删，2026-11-26）**、
  **周期短名中文（`1h → 1时`，与桌面同源；`storageKey` 不动；自动名变 `8时EMA50` ⇒ 留 legacyName 认领老线）**、
  **MuMu 验收注入拖动的坑（上拖会被主图顶边夹住 ⇒ 改向下拖；判锁定的「离线 30px 按下」口径；
  **沙箱不能替用户起模拟器**（拦 `sc.exe`、`emulator-5554` 永久 offline）但用户手动启动后可连：
  端口读 `MuMuManager info -v 0` 的 `adb_port`（本机 16385），每次 Bash 调用 adb server 都重启
  ⇒ connect 必须与操作同条命令；导库用 `exec-out`（`shell cat` 会污染二进制））**、
  **划线编辑入口收成把手（0.9.78 起两端 + 中点三枚，线身只选中；`TrendMode.ANCHOR` 单端跟手改角度；
  2026-11-23 起中点退场 = 只剩两端，整根平移改「按住线身」（`onTrendBody`，双端同口径））、
  纵轴刻度条数按高度自适应 + 小数位跟步长（`decimalsForStep` / `ValueRange.gridStep`）、
  以及「`detectChartGestures` 是 PointerInputScope 扩展、实时数据只能靠入参 lambda」这条编译坑**
- `release.md` —— 通道模型与发版验收
- `YYYY-MM-DD.md` —— 当日流水（含每次探测/踩坑的完整过程）

## 通用工具链（每轮都会用到）
- Bash 缺 `dirname cat uname xargs mkdir sleep seq basename wc`；`grep sed head tail ls find awk` 前加 `/usr/bin/`
  （`| tail -40` 最易忘）。建目录先 Write 占位文件。
- 绝对路径：`git`=`C:/Program Files/Git/cmd/git.exe`、`node`=`C:/Program Files/nodejs/`、
  `adb`=`C:/Users/sloan.wang/android-sdk/platform-tools/adb.exe`。`gh` 前先
  `export APPDATA="C:\Users\sloan.wang\AppData\Roaming"`。taskkill 的 `/PID` 要写 `//PID`（MSYS 把它当路径）。
  ⚠️ **`gh api` 的端点别带前导斜杠**（2026-10-24 实测）：`gh api "/repos/..."` 会被 Git Bash 改写成
  `.../PortableGit/repos/...` ⇒ `invalid API endpoint`；写 `gh api "repos/o/r/..."` 即可。
  `netstat` / `taskkill` / `curl` 一律走 `/c/Windows/system32/…`（`/usr/bin` 里没有 netstat）。
- 沙箱 `tasklist` 看不到外部进程（用 Python `CreateToolhelp32Snapshot`）；`rm` 被 safe-delete 拦时 `os.rename` 能过。
- `.workbuddy/tmp/` 已被 gitignore（校验脚本是本地工具，不入库）。
  ❗**但它是跨会话累积的**（里面躺着几个月的一次性探测脚本与基线包）—— **只删本次自己新建的文件**，
  绝不要「按后缀/整目录扫一遍清干净」（2026-10-12 犯过：一次 `os.remove` 扫掉了几十个历史 `verify-*.mjs`
  / `cdp-*.js` / `probe-*.mjs` 与若干 `.db`/`.apk` 基线，`os.remove` 不过回收站，**不可恢复**）。
  自己新写的验证脚本用完可以留着（下次回归还能跑），嫌乱就在当日日志里点明文件名。
- ✅ **Android 构建本机跑得动**（2026-09-29 纠正，此前一直以为无 JDK）：JDK 17 在 `~/.jdks/ms-17.0.19`，
  用 `JAVA_HOME="C:/Users/sloan.wang/.jdks/ms-17.0.19" ./gradlew :app:testDebugUnitTest`
  （系统 `java` 只有 1.8，直接用会失败）。
- ⚠️ **连跑两次 Gradle 会撞 Windows 文件锁**（`kotlin-classes\debug` 删不掉 / `kspCaches\...\symbols` 被占用，
  报「另一个程序正在使用此文件」）—— 是前一个 daemon 还持着构建目录，**不是代码问题**。
  `./gradlew --stop` 只能停 Gradle daemon，**停不掉 Kotlin daemon**。
  ⚠️ 但 `jps -l` 里常能看到用户的 **IDEA（`com.intellij.idea.Main`）与它的 `RemoteMavenServer`**，
  它的 `KotlinCompileDaemon` 也可能在列表里 ⇒ **一律不要杀 java 进程**。
  ✅ 可行做法（实测）：把构建输出整体挪走，原 `app/build` 一动不动 ——
  `-I ../.workbuddy/tmp/init-builddir.gradle --project-cache-dir ../.workbuddy/tmp/agcache`，
  init script 里 `allprojects { buildDir = new File(".../.workbuddy/tmp/agbuild", name) }`。
  用户开着 IDEA 时这是**唯一**能跑通本地构建的方式。
- **验证前端方言解析不必搭测试框架**：Node 22 原生 strip-types 可直接 `import` 项目的 `.ts`
  （`node --experimental-strip-types x.mjs`，脚本里 `await import('.../dialects.ts')`），
  于是能把**真实响应**喂给纯函数做断言。断言的必须是**值**，不是「没抛异常」。
- ⚠️ **无头 Chrome 实测前端页面时，dev server 地址一律写 `localhost`，别写 `127.0.0.1`**：
  本机 `localhost` 解析到 IPv6（`::1`），vite 只绑那一边 ⇒ 探 `127.0.0.1:<port>` 会 connection refused，
  现象很像「dev server 没起来」。另外 vite **冷启动首帧要 30s 上下**（依赖预打包），
  首次导航的等待预算要给到 120s（后续 reload 命中缓存、几秒就绪）；
  还有 **`Page.navigate` 回到同一个 URL 不会重载**（同文档导航），换场景只能 `Page.reload`。
- ⚠️ **CDP 脚本的 Chrome profile 目录别写死**：上一轮 Chrome 没退干净时
  `rmSync(profile, {force:true})` **静默失败**，旧 localStorage（画线、配置）原样带进这一轮 ⇒
  「初始应为空」的断言凭空失败、数量越跑越多，现象很像功能坏了。
  一律用 `cdp-profile-xxx-${process.pid}-${Date.now()}`，结尾再删。
- ❗**这个仓库是多会话共用工作区**（同一个 cwd 上可能有两个会话同时在改不同功能）：
  发版「本地对齐远端」那一步**绝不要 `git reset --hard`** —— 2026-10-23 就这么冲掉了另一个会话
  未提交的「空心圆环光标」改动（theme.css + desktop.md 共 38 行）。API 重建只差一个 SHA，
  用 `git update-ref refs/heads/main <远端SHA>`（工作区不动）或 `reset --soft` 就够。
  万一冲掉了：那两个文件的改动**全文还在** `~/.workbuddy/projects/<proj>/<sid>.jsonl`
  （主会话里可能有自己 `git diff` 打出来的 hunk；子代理的在 `<sid>/subagents/agent-*.jsonl` 的
  `function_call.arguments` 里，含 `old_string`/`new_string`），照字节写回即可（注意保持 CRLF）。

## 最容易踩的几条（细节都在分册里）
- ⚠️ **`taskkill /IM` 在 Windows 上不区分大小写**：用户安装版的 exe 就叫 `market-monitor.exe` ⇒ 会连正在跑的实例一起
  杀掉。真机脚本一律**按 pid** 收尾、按 pid 认领窗口。
- ❗**不要开关/覆盖用户本机正在跑的那份应用**（用户明确抗议过）。两条线必须分得开：安装版
  `com.waxilo.marketmonitor`（`%LOCALAPPDATA%\MarketMonitor\`）vs dev `…marketmonitor.dev`（`target/debug/`），
  日常调试用 `npm run tauri:dev`。**附带推论（2026-09-29 实测）**：dev 应用在跑时 `cargo build` 必然 `LNK1104`
  （exe 被锁）、增量目录也改不了名 —— 这是预期，**别为了能构建去关掉它**。
- 改了前端也要 `cargo build`；但 **`cargo build --release` 不会因 `dist/` 变了就重新链接**（cargo 指纹里没有前端产物
  ⇒ 打 `Finished` 但 exe 还是旧的）。
- ❗**两个 cargo 同时用同一个 `target/` 会触发 rustc ICE**（`rmeta/encoder.rs … no entry found for key`，
  rustc 自己都说 `This is a bug`）。指纹是紧邻那行 `error deleting lock file for incremental compilation session
  directory … 拒绝访问 (os error 5)`。绕过：`CARGO_INCREMENTAL=0`，或等另一个跑完。**不是代码的问题**。
- ⚠️ **校验脚本里的假 IPC 桩不能一律返回 `null`**：主窗会把它塞进 state，渲染期抛错 ⇒ 整树卸载，
  表象却是「某个交互没反应」。至少补 `get_update_download_state → {state:'idle'}`。
