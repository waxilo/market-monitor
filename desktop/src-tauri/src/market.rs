//! 行情取数的宿主侧 HTTP 通道。
//!
//! 桌面端最初只取 Gate，是因为只有它能在 webview 里直接 `fetch`（响应带
//! `Access-Control-Allow-Origin`）。多数据源之后这条不成立：实测 Aster、币安合约、
//! OKX、Bybit、Bitget、MEXC 的响应里都没有放行头，webview 的 fetch 一概读不到 ——
//! 取数统一改走宿主侧 reqwest（与更新下载同一条 TLS 栈，`system-proxy` 跟随系统代理，
//! 行为与浏览器一致；数据源弹窗里也可改成强制直连），前端只拿回状态码与响应体。
//!
//! 这里刻意只做「发请求」：各家的 URL 构造与响应归一化在前端的 lib/dialects.ts
//! （对应 App 的 data/remote/dialect），Rust 侧不感知任何盘口协议。

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

use serde::Serialize;

/// 与更新下载同一个 UA：个别盘口对空 UA 的请求直接 403。
const USER_AGENT: &str = "market-monitor-desktop";
/// 连接阶段 6s 就够下结论：探测盘口可不可达主要卡在这一步（被网络层丢包的域名
/// 会一直等下去），6s 的结论对用户比 30s 的「准确」有用。
const CONNECT_TIMEOUT: Duration = Duration::from_secs(6);
/// 单次请求总时限：K 线一次 300 根，慢网直连也得给够。
const REQUEST_TIMEOUT: Duration = Duration::from_secs(20);
/// 传输层失败后重建客户端的冷却：一直失败时别每一拍都重建，但也不能不清。
const CLIENT_RESET_COOLDOWN: Duration = Duration::from_secs(3);

#[derive(Debug, Serialize)]
pub struct MarketResponse {
    status: u16,
    body: String,
    /// 429/418 时服务端给的冷却秒数（币安会带这个头）。前端据此决定冷却多久，
    /// 而不是自己猜一个 —— 猜短了会在封禁期继续发请求，币安会把封禁一路往后推。
    retry_after_secs: Option<u64>,
    /// 币安系的分钟已用权重（`x-mbx-used-weight-1m`）。接近上限时前端主动收手。
    used_weight_1m: Option<u32>,
}

/// 用户是否选择「强制直连」（false = 跟随系统代理）。
static DIRECT_CONNECTION: AtomicBool = AtomicBool::new(false);

fn build_client() -> reqwest::Client {
    let mut builder = reqwest::Client::builder()
        .user_agent(USER_AGENT)
        .connect_timeout(CONNECT_TIMEOUT)
        .timeout(REQUEST_TIMEOUT);
    if DIRECT_CONNECTION.load(Ordering::Relaxed) {
        builder = builder.no_proxy();
    }
    builder
        .build()
        .expect("构造行情 HTTP 客户端失败")
}

/// 更新检查与下载共用这一口径（见 update.rs）。
pub(crate) fn direct_connection() -> bool {
    DIRECT_CONNECTION.load(Ordering::Relaxed)
}

/// 切换「跟随系统代理 / 强制直连」，并立刻重建客户端。
///
/// 只改标志不重建是不够的：池子里已有的连接是经代理建起来的，会被继续复用，
/// 用户看到的就是「开关拨了但没效果」。这里不走 [reset_client] 的冷却 —— 主动操作必须立即生效。
#[tauri::command]
pub fn set_direct_connection(enabled: bool) {
    if DIRECT_CONNECTION.swap(enabled, Ordering::SeqCst) == enabled {
        return;
    }
    let mut slot = slot().lock().unwrap_or_else(|poisoned| poisoned.into_inner());
    slot.client = build_client();
    slot.generation = slot.generation.wrapping_add(1);
    slot.last_reset = Some(Instant::now());
}

/// 行情 HTTP 客户端 + 重建代次。
///
/// 客户端必须**可重建**：reqwest 的连接池会把上一次网络路径上的连接留着复用，
/// 而关掉 VPN / 换代理之后这些连接只会一直超时（隧道断了但 socket 没有 RST，
/// 池子仍认为它们可用）。池子不换掉就永远出不来 —— 旧版的表现正是
/// 「关掉 VPN 后必须重启应用」。系统代理同样是在建客户端时读的，重建会顺带跟上新配置。
struct ClientSlot {
    client: reqwest::Client,
    /// 同一批并发请求都会带着同一个代次失败，只该有第一个负责重建。
    generation: u64,
    last_reset: Option<Instant>,
}

fn slot() -> &'static Mutex<ClientSlot> {
    static SLOT: OnceLock<Mutex<ClientSlot>> = OnceLock::new();
    SLOT.get_or_init(|| {
        Mutex::new(ClientSlot {
            client: build_client(),
            generation: 0,
            last_reset: None,
        })
    })
}

/// 取当前客户端与它的代次（`reqwest::Client` 内部是 Arc，clone 很便宜）。
fn client() -> (reqwest::Client, u64) {
    let slot = slot().lock().unwrap_or_else(|poisoned| poisoned.into_inner());
    (slot.client.clone(), slot.generation)
}

/// 这条路刚刚不通：把旧连接池整批丢掉，下一次请求重建连接（也重新读系统代理）。
fn reset_client(generation: u64) {
    let mut slot = slot().lock().unwrap_or_else(|poisoned| poisoned.into_inner());
    if slot.generation != generation {
        return;
    }
    if let Some(last) = slot.last_reset {
        if last.elapsed() < CLIENT_RESET_COOLDOWN {
            return;
        }
    }
    slot.client = build_client();
    slot.generation = slot.generation.wrapping_add(1);
    slot.last_reset = Some(Instant::now());
}

/// 只有「这条路不通」才算：超时、连不上、发出去没收回来、响应体读断。
/// 业务错误（4xx/5xx）不算 —— 服务器答了，池子是好的，重建反而白丢连接。
fn is_path_failure(error: &reqwest::Error) -> bool {
    error.is_timeout() || error.is_connect() || error.is_request() || error.is_body()
}

/// 探测结果要在弹窗里逐行显示，网络栈原文（`error sending request for url …`）
/// 一行放不下也没法照做 —— 归纳成两三个字的结论。
fn short_error(err: &reqwest::Error) -> String {
    if err.is_timeout() {
        return "连接超时".to_string();
    }
    let text = err.to_string();
    let lower = text.to_ascii_lowercase();
    if lower.contains("dns") || lower.contains("lookup address") {
        return "域名解析失败".to_string();
    }
    if lower.contains("certificate") || lower.contains("tls") || lower.contains("ssl") {
        return "TLS 握手失败".to_string();
    }
    if err.is_connect() {
        return "连接失败".to_string();
    }
    text
}

/// 发一次行情请求，原样带回状态码与响应体。
///
/// `timeout_ms` 为请求级时限（测速用：「5 秒不响应即判超时」）；不传则用客户端的 20s。
///
/// 非 2xx 不在这里判错：「服务器答了」本身也是连通性证据，探测行要显示 `HTTP 403`
/// 这种具体结论；数据请求与非 2xx 的取舍由前端按用途决定。
#[tauri::command]
pub async fn market_request(
    method: String,
    url: String,
    body: Option<String>,
    timeout_ms: Option<u64>,
) -> Result<MarketResponse, String> {
    // 数据源清单是内置的，正常到不了这里；挡一下被注入的明文请求
    if !url.starts_with("https://") {
        return Err("只允许 https 请求".to_string());
    }
    let (client, generation) = client();
    let mut request = if method.eq_ignore_ascii_case("POST") {
        client
            .post(&url)
            .header(reqwest::header::CONTENT_TYPE, "application/json")
            .body(body.unwrap_or_default())
    } else {
        client.get(&url)
    };
    // 测速的请求级时限：5 秒不响应即判超时。数据请求不传，仍走客户端的 20s。
    if let Some(ms) = timeout_ms {
        request = request.timeout(Duration::from_millis(ms));
    }
    let response = request.send().await.map_err(|e| {
        if is_path_failure(&e) {
            reset_client(generation);
        }
        short_error(&e)
    })?;
    let status = response.status().as_u16();
    let retry_after_secs = header_u64(response.headers(), "retry-after");
    let used_weight_1m = header_u64(response.headers(), "x-mbx-used-weight-1m")
        .and_then(|v| u32::try_from(v).ok());
    let body = response.text().await.map_err(|e| {
        if is_path_failure(&e) {
            reset_client(generation);
        }
        short_error(&e)
    })?;
    Ok(MarketResponse {
        status,
        body,
        retry_after_secs,
        used_weight_1m,
    })
}

/// 只认纯数字（币安给的是秒数）；`retry-after` 允许 HTTP-date 写法，那种格式在这里
/// 折成 None，由前端用保底时长 —— 宁可保守多等一会儿，也不要在封禁期继续打。
fn header_u64(headers: &reqwest::header::HeaderMap, name: &str) -> Option<u64> {
    headers
        .get(name)?
        .to_str()
        .ok()?
        .trim()
        .parse::<u64>()
        .ok()
}

#[cfg(test)]
mod tests {
    use super::*;

    /// 非 https 直接拒绝，不发请求（挡注入的兜底，不依赖网络）。
    #[test]
    fn rejects_plaintext_urls() {
        let err = tauri::async_runtime::block_on(market_request(
            "GET".to_string(),
            "http://api.gateio.ws/api/v4/spot/tickers".to_string(),
            None,
            None,
        ))
        .unwrap_err();
        assert!(err.contains("https"), "{err}");
    }

    /// 一批并发请求带着同一代次失败时只重建一次；冷却期内不再重建。
    #[test]
    fn client_reset_is_per_generation_and_throttled() {
        let (_, generation) = client();
        reset_client(generation);
        let (_, after_first) = client();
        assert_ne!(after_first, generation, "第一次失败应该换掉连接池");

        // 同一代次的其它并发失败：重建已经发生过了，不该再建一个
        reset_client(generation);
        assert_eq!(client().1, after_first, "旧代次的失败不该再重建");

        // 新一代次的又一次失败：冷却期内仍然不重建（一直不通时别每拍都建）
        reset_client(after_first);
        assert_eq!(client().1, after_first, "冷却期内不应重建");
    }
}
