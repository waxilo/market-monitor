import { useCallback, useEffect, useRef, useState } from 'react';
import { listen } from '@tauri-apps/api/event';
import { IS_TAURI } from '../lib/tauri';
import {
  AUTO_INSTALL_HOUR,
  CHECK_INTERVAL_MS,
  checkUpdate,
  fetchAppVersion,
  fetchDownloadState,
  installUpdate,
  localDay,
  markAutoInstallFired,
  markChecked,
  openUrl,
  readAutoInstall,
  readAutoInstallFired,
  readLastCheck,
  readMirror,
  readReadyDismissed,
  startDownload,
  writeAutoInstall,
  writeMirror,
  writeReadyDismissed,
  type DownloadState,
  type UpdateInfo,
} from '../lib/update';

/** 一次检查的结果：ok=false 表示检查本身失败（含静默检查的网络错误）。 */
export type CheckOutcome = { ok: true; info: UpdateInfo | null } | { ok: false };

/**
 * 更新中心的前端控制器。
 *
 * 状态放在 App 级而不是更新弹窗里：弹窗关掉再打开（甚至主窗收进托盘）都得看到
 * 同一份「检查结果 / 下载进度」；下载与校验本身在 Rust 侧跑，与界面无生命周期耦合。
 *
 * **自动下载**：一查到新版本就立刻在后台开下，不用用户点「下载更新」——
 * 下载与验签都在 Rust 侧，主窗收进托盘也照样跑完。代价是下载这件事变得**没有声音**，
 * 所以完成时必须有人提示（`ready` → 主窗右下角那条提示条），否则包默默躺在内存里，
 * 用户永远停在旧版本上。
 */
export function useUpdate() {
  const [version, setVersion] = useState('');
  const [mirror, setMirror] = useState(readMirror);
  const [info, setInfo] = useState<UpdateInfo | null>(null);
  const [checking, setChecking] = useState(false);
  const [checked, setChecked] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [download, setDownload] = useState<DownloadState>({ state: 'idle' });
  /** 本轮下载是不是自动发起的 —— 只影响文案，不影响行为。 */
  const [auto, setAuto] = useState(false);
  const [dismissed, setDismissed] = useState(readReadyDismissed);
  /** 每天凌晨 5 点自动安装更新的开关。 */
  const [autoInstall, setAutoInstall] = useState(readAutoInstall);

  useEffect(() => {
    if (IS_TAURI) void fetchAppVersion().then(setVersion);
  }, []);

  useEffect(() => {
    if (!IS_TAURI) return;
    void fetchDownloadState().then(setDownload);
    const unlisten = listen<DownloadState>('update-download', (event) => setDownload(event.payload));
    return () => {
      void unlisten.then((off) => off());
    };
  }, []);

  /** 检查的结果：ok=false 表示检查本身失败（含静默检查的网络错误）。 */
  const check = useCallback(
    async (silent: boolean): Promise<CheckOutcome> => {
      if (!IS_TAURI) {
        if (!silent) setError('浏览器预览不检查更新');
        return { ok: false };
      }
      if (!silent) {
        setError(null);
        setInfo(null);
        setChecked(false);
      }
      setChecking(true);
      try {
        const result = await checkUpdate(mirror);
        setInfo(result);
        setChecked(true);
        setError(null);
        markChecked();
        // ⚠️ 下载状态是**回读**的，不是猜的：同一个包重复检查时 Rust 会保留已下好的字节
        // （见 `update.rs::check_effect`）。前端要是自己重置成 idle，按钮就退回「下载更新」，
        // 点下去 Rust 只回一个 no-op —— 界面从此卡在「没下过」的错误认知里。
        setDownload(await fetchDownloadState());
        return { ok: true, info: result };
      } catch (e) {
        // 静默检查不打扰用户，但失败不当成「已是最新」——check 结果保持未知
        if (!silent) setError(String(e));
        return { ok: false };
      } finally {
        setChecking(false);
      }
    },
    [mirror],
  );

  const startupChecked = useRef(false);
  useEffect(() => {
    if (!IS_TAURI || startupChecked.current) return;
    startupChecked.current = true;
    if (Date.now() - readLastCheck() < CHECK_INTERVAL_MS) return;
    void check(true);
  }, [check]);

  /** 已经为哪个版本自动开过一次下载（同一版本不重复触发）。 */
  const autoStarted = useRef<string | null>(null);
  useEffect(() => {
    if (!IS_TAURI || !info) return;
    // 只在「还没开始下」时才自动开：正在下 / 已下好 / 上次失败等用户重试，都不该被覆盖。
    if (download.state !== 'idle') return;
    if (autoStarted.current === info.latestVersion) return;
    autoStarted.current = info.latestVersion;
    setAuto(true);
    void startDownload(mirror).catch((e) => {
      // 自动下载失败**不出声**：面板里有失败态和「重试下载」，启动时被一个红字打断看盘
      // 比晚装一版烦人得多。这里只把状态落成 failed，让按钮变成「重试下载」。
      setDownload({ state: 'failed', message: String(e) });
    });
  }, [info, mirror, download.state]);

  // ── 每天凌晨 5 点自动安装 ────────────────────────────────────────────

  const toggleAutoInstall = useCallback((on: boolean) => {
    setAutoInstall(on);
    writeAutoInstall(on);
  }, []);

  /** 轮询等下载出结果（done / failed），超时按 failed 回。自动安装专用。 */
  const waitDownloadSettled = useCallback(async (): Promise<DownloadState> => {
    const deadline = Date.now() + 45 * 60 * 1000;
    for (;;) {
      const state = await fetchDownloadState();
      if (state.state === 'done' || state.state === 'failed') return state;
      if (Date.now() > deadline) {
        return { state: 'failed', message: '凌晨自动安装等待下载超时' };
      }
      await new Promise((resolve) => setTimeout(resolve, 3000));
    }
  }, []);

  /** 同一天的失败记录：窗口内限流重试（间隔 ≥15 分钟、一天最多 3 次失败）。 */
  const failStreak = useRef({ day: '', count: 0, at: 0 });
  const installJobRunning = useRef(false);

  useEffect(() => {
    if (!IS_TAURI || !autoInstall) return;

    const run = async () => {
      const now = new Date();
      // 只在 05:00–05:59 这个窗口里触发；错过整点（比如应用 5:20 才打开）也能补上
      if (now.getHours() !== AUTO_INSTALL_HOUR) return;
      const day = localDay(now);
      // 当天已成功触发过就不再来；失败过就按限流规则等下一轮
      if (readAutoInstallFired() === day) return;
      const fail = failStreak.current;
      if (fail.day === day && (fail.count >= 3 || now.getTime() - fail.at < 15 * 60 * 1000)) {
        return;
      }
      if (installJobRunning.current) return;
      installJobRunning.current = true;
      try {
        const outcome = await check(true);
        if (!outcome.ok) throw new Error('检查更新失败');
        if (outcome.info == null) {
          // 已是最新：记下「今天装过了」，别在窗口里每 30 秒查一遍通道
          markAutoInstallFired(day);
          failStreak.current = { day: '', count: 0, at: 0 };
          return;
        }
        let state = await fetchDownloadState();
        if (state.state !== 'done') {
          // Rust 对「在途 / 已下好」是 no-op，重复调无害；日常的自动下载
          // （info 一到就开下）多半已经把任务跑起来了，这里只是兜底。
          await startDownload(mirror);
          state = await waitDownloadSettled();
        }
        if (state.state !== 'done') {
          throw new Error(state.state === 'failed' ? state.message : '下载未完成');
        }
        markAutoInstallFired(day);
        failStreak.current = { day: '', count: 0, at: 0 };
        // 起安装器并优雅退出，装完自动把应用拉回来 —— 用户不需要在场
        await installUpdate();
      } catch {
        // 安静失败：与「自动下载失败不出声」同一口径。限流后窗口内再试，
        // 全部失败就等明天 —— 明天还有 24 小时后的新窗口。
        failStreak.current = { day, count: failStreak.current.count + 1, at: Date.now() };
      } finally {
        installJobRunning.current = false;
      }
    };

    const timer = setInterval(() => void run(), 30_000);
    void run();
    return () => clearInterval(timer);
  }, [autoInstall, mirror, check, waitDownloadSettled]);

  const beginDownload = useCallback(async () => {
    setError(null);
    setAuto(false); // 用户自己点的，文案就别再说是自动的
    try {
      await startDownload(mirror);
    } catch (e) {
      setError(String(e));
    }
  }, [mirror]);

  const install = useCallback(async () => {
    setError(null);
    try {
      await installUpdate();
    } catch (e) {
      setError(String(e));
    }
  }, []);

  const openPage = useCallback(async () => {
    if (!info) return;
    try {
      await openUrl(info.pageUrl);
    } catch (e) {
      setError(String(e));
    }
  }, [info]);

  const changeMirror = useCallback((key: string) => {
    setMirror(key);
    writeMirror(key);
    // 换了源，上一次的检查结果就不作数（manifest 都可能不是同一份），
    // 但**已下好的包不动**：加速站只决定「从哪下」，不改变包的身份
    // —— Rust 侧按 版本 + 下载地址 + 签名 认包，换站不会被认成另一个包。
    setInfo(null);
    setChecked(false);
    setError(null);
  }, []);

  /** 已下载并通过签名校验、可以装的那个版本号（没有就是空串）。 */
  const readyVersion = download.state === 'done' && info ? info.latestVersion : '';
  const ready = readyVersion !== '' && readyVersion !== dismissed;

  const dismissReady = useCallback(() => {
    if (!readyVersion) return;
    writeReadyDismissed(readyVersion);
    setDismissed(readyVersion);
  }, [readyVersion]);

  return {
    version,
    mirror,
    changeMirror,
    info,
    checking,
    checked,
    error,
    download,
    auto,
    autoInstall,
    toggleAutoInstall,
    readyVersion,
    ready,
    dismissReady,
    check,
    beginDownload,
    install,
    openPage,
  };
}

export type UpdateController = ReturnType<typeof useUpdate>;
