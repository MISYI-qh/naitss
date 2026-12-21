//! Jembatan JSON antara inti Rust dan platform (Kotlin lewat JNI).
//!
//! Seluruh lalu lintas berupa string JSON, jadi lapisan JNI cukup tipis dan
//! seluruh logika konversi bisa dites di PC tanpa Android.
//!
//! Format layar yang dikirim platform:
//! `{"package":"..","root":{"id":0,"class":"..","text":"","desc":"","bounds":[l,t,r,b],
//!   "clickable":false,"editable":false,"scrollable":false,"password":false,"children":[..]}}`
use crate::action::Action;
use crate::agent::{Agent, CursorKind, Device, Event, Outcome, Status, UserChannel};
use crate::error::{Error, Result};
use crate::provider::{HttpClient, LlmClient, ProviderConfig, ProviderKind, Request};
use crate::screen::{Bounds, Node, Screen};
use serde::Deserialize;
use serde_json::{json, Value};
use std::sync::atomic::AtomicBool;

/// Yang harus disediakan platform. `Err(String)` = pesan galat untuk agen.
pub trait Bridge {
    /// Baca layar saat ini; kembalikan JSON layar.
    fn observe(&self) -> std::result::Result<String, String>;
    /// Jalankan aksi (JSON aksi). Platform memetakan id elemen dari layar terakhir.
    fn perform(&self, action_json: &str) -> std::result::Result<(), String>;
    /// Minta persetujuan pengguna.
    fn confirm(&self, reason: &str, action_json: &str) -> bool;
    /// Tanya pengguna; `None` jika dibatalkan.
    fn ask(&self, question: &str) -> Option<String>;
    /// Kabar untuk overlay (tombol muka dan kursor).
    fn notify(&self, event_json: &str);
    /// Kirim satu permintaan HTTP (JSON `{"url","headers":[[k,v]],"body"}`), kembalikan badan respons.
    fn http(&self, request_json: &str) -> std::result::Result<String, String>;
}

#[derive(Deserialize)]
struct NodeJson {
    #[serde(default)]
    id: u32,
    #[serde(default)]
    class: String,
    #[serde(default)]
    text: String,
    #[serde(default)]
    desc: String,
    #[serde(default)]
    bounds: [i32; 4],
    #[serde(default)]
    clickable: bool,
    #[serde(default)]
    editable: bool,
    #[serde(default)]
    scrollable: bool,
    #[serde(default)]
    password: bool,
    #[serde(default)]
    children: Vec<NodeJson>,
}

#[derive(Deserialize)]
struct ScreenJson {
    #[serde(default)]
    package: String,
    root: NodeJson,
}

fn node_from(j: NodeJson) -> Node {
    Node {
        id: j.id,
        class: j.class,
        text: j.text,
        desc: j.desc,
        bounds: Bounds { left: j.bounds[0], top: j.bounds[1], right: j.bounds[2], bottom: j.bounds[3] },
        clickable: j.clickable,
        editable: j.editable,
        scrollable: j.scrollable,
        password: j.password,
        children: j.children.into_iter().map(node_from).collect(),
    }
}

pub fn screen_from_json(s: &str) -> Result<Screen> {
    let j: ScreenJson = serde_json::from_str(s)?;
    Ok(Screen { package: j.package, root: node_from(j.root) })
}

pub fn event_to_json(e: &Event) -> String {
    let v = match e {
        Event::Status(s) => {
            let name = match s {
                Status::Observing => "observing",
                Status::Thinking => "thinking",
                Status::Acting => "acting",
                Status::Blocked => "blocked",
                Status::Finished => "finished",
            };
            json!({"type": "status", "value": name})
        }
        Event::Thought(t) => json!({"type": "thought", "text": t}),
        Event::Cursor { x, y, kind } => match kind {
            CursorKind::Tap => json!({"type": "cursor", "x": x, "y": y, "kind": "tap"}),
            CursorKind::Type => json!({"type": "cursor", "x": x, "y": y, "kind": "type"}),
            CursorKind::Swipe { to_x, to_y } => {
                json!({"type": "cursor", "x": x, "y": y, "kind": "swipe", "to_x": to_x, "to_y": to_y})
            }
        },
        Event::Typing(t) => json!({"type": "typing", "text": t}),
        Event::Message(t) => json!({"type": "message", "text": t}),
    };
    v.to_string()
}

struct BridgeDevice<'a, B: Bridge>(&'a B);
impl<B: Bridge> Device for BridgeDevice<'_, B> {
    fn observe(&mut self) -> Result<Screen> {
        let s = self.0.observe().map_err(Error::Device)?;
        screen_from_json(&s)
    }
    fn perform(&mut self, action: &Action, _screen: &Screen) -> Result<()> {
        let j = serde_json::to_string(action)?;
        self.0.perform(&j).map_err(Error::Device)
    }
}

struct BridgeUser<'a, B: Bridge>(&'a B);
impl<B: Bridge> UserChannel for BridgeUser<'_, B> {
    fn confirm(&mut self, reason: &str, action: &Action) -> bool {
        let j = serde_json::to_string(action).unwrap_or_default();
        self.0.confirm(reason, &j)
    }
    fn ask(&mut self, question: &str) -> Option<String> {
        self.0.ask(question)
    }
    fn notify(&mut self, event: Event) {
        self.0.notify(&event_to_json(&event));
    }
}

struct BridgeHttp<'a, B: Bridge>(&'a B);
impl<B: Bridge> HttpClient for BridgeHttp<'_, B> {
    fn post_json(&self, req: &Request) -> Result<String> {
        let headers: Vec<Value> = req.headers.iter().map(|(k, v)| json!([k, v])).collect();
        let j = json!({"url": req.url, "headers": headers, "body": req.body}).to_string();
        self.0.http(&j).map_err(Error::Http)
    }
}

#[derive(Deserialize)]
struct RunConfig {
    provider: String,
    #[serde(default)]
    base_url: Option<String>,
    api_key: String,
    model: String,
    #[serde(default)]
    max_steps: Option<usize>,
}

fn error_json(msg: &str) -> String {
    json!({"outcome": "error", "message": msg}).to_string()
}

/// Titik masuk tunggal untuk platform. Mengembalikan JSON hasil:
/// `{"outcome":"done","summary":..}` | `"step_limit"` | `"cancelled"` | `"stuck"` | `{"outcome":"error","message":..}`
pub fn run_json<B: Bridge>(config_json: &str, task: &str, bridge: &B, cancel: &AtomicBool) -> String {
    let cfg: RunConfig = match serde_json::from_str(config_json) {
        Ok(c) => c,
        Err(e) => return error_json(&format!("konfigurasi tidak valid: {e}")),
    };
    let kind = match cfg.provider.as_str() {
        "anthropic" => ProviderKind::Anthropic,
        "gemini" => ProviderKind::Gemini,
        "openai" | "openai_compatible" => ProviderKind::OpenAiCompatible {
            base_url: cfg.base_url.clone().unwrap_or_else(|| "https://api.openai.com/v1".into()),
        },
        other => return error_json(&format!("penyedia tidak dikenal: {other}")),
    };
    if cfg.api_key.trim().is_empty() {
        return error_json("API key kosong");
    }
    let llm = LlmClient {
        cfg: ProviderConfig { kind, api_key: cfg.api_key, model: cfg.model },
        http: BridgeHttp(bridge),
    };
    let mut device = BridgeDevice(bridge);
    let mut user = BridgeUser(bridge);
    let agent = Agent { max_steps: cfg.max_steps.unwrap_or(30), ..Default::default() };
    match agent.run(task, &llm, &mut device, &mut user, cancel) {
        Ok(Outcome::Done(s)) => json!({"outcome": "done", "summary": s}).to_string(),
        Ok(Outcome::StepLimit) => json!({"outcome": "step_limit"}).to_string(),
        Ok(Outcome::Cancelled) => json!({"outcome": "cancelled"}).to_string(),
        Ok(Outcome::Stuck) => json!({"outcome": "stuck"}).to_string(),
        Err(e) => error_json(&e.to_string()),
    }
}
