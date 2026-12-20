use naitss_core::action::{extract_json, parse_decision};
use naitss_core::*;
use std::cell::RefCell;
use std::collections::VecDeque;
use std::sync::atomic::AtomicBool;

struct ScriptedLlm {
    replies: RefCell<VecDeque<String>>,
}
impl ScriptedLlm {
    fn new(r: &[&str]) -> Self {
        ScriptedLlm { replies: RefCell::new(r.iter().map(|s| s.to_string()).collect()) }
    }
}
impl Llm for ScriptedLlm {
    fn complete(&self, _s: &str, _m: &[Message]) -> Result<String> {
        self.replies.borrow_mut().pop_front().ok_or_else(|| Error::Provider("skrip habis".into()))
    }
}

struct FakeDevice {
    screen: Screen,
    performed: Vec<Action>,
}
impl Device for FakeDevice {
    fn observe(&mut self) -> Result<Screen> {
        Ok(self.screen.clone())
    }
    fn perform(&mut self, a: &Action, _s: &Screen) -> Result<()> {
        self.performed.push(a.clone());
        Ok(())
    }
}

struct FakeUser {
    allow: bool,
    confirms: usize,
    events: Vec<Event>,
}
impl UserChannel for FakeUser {
    fn confirm(&mut self, _r: &str, _a: &Action) -> bool {
        self.confirms += 1;
        self.allow
    }
    fn ask(&mut self, _q: &str) -> Option<String> {
        Some("jawaban".into())
    }
    fn notify(&mut self, e: Event) {
        self.events.push(e);
    }
}

fn node(id: u32, class: &str, text: &str, clickable: bool) -> Node {
    Node {
        id,
        class: class.into(),
        text: text.into(),
        clickable,
        bounds: Bounds { left: 0, top: id as i32 * 100, right: 200, bottom: id as i32 * 100 + 50 },
        ..Default::default()
    }
}

fn screen_with(children: Vec<Node>) -> Screen {
    Screen {
        package: "com.test.app".into(),
        root: Node { id: 0, class: "android.widget.FrameLayout".into(), children, ..Default::default() },
    }
}

fn run(
    replies: &[&str],
    screen: Screen,
    allow: bool,
    max_steps: usize,
) -> (Result<Outcome>, FakeDevice, FakeUser) {
    let llm = ScriptedLlm::new(replies);
    let mut dev = FakeDevice { screen, performed: vec![] };
    let mut user = FakeUser { allow, confirms: 0, events: vec![] };
    let agent = Agent { max_steps, max_nodes: 50 };
    let cancel = AtomicBool::new(false);
    let out = agent.run("tes", &llm, &mut dev, &mut user, &cancel);
    (out, dev, user)
}

#[test]
fn tap_lalu_selesai() {
    let s = screen_with(vec![node(1, "android.widget.Button", "Cari", true)]);
    let (out, dev, user) = run(
        &[r#"{"thought":"tekan cari","action":"tap","node":1}"#, r#"{"action":"done","summary":"ok"}"#],
        s,
        true,
        10,
    );
    assert_eq!(out.unwrap(), Outcome::Done("ok".into()));
    assert_eq!(dev.performed, vec![Action::Tap { node: 1 }]);
    assert_eq!(user.confirms, 0);
    assert!(user.events.iter().any(|e| matches!(e, Event::Cursor { x: 100, y: 125, kind: CursorKind::Tap })));
}

#[test]
fn tombol_sensitif_minta_konfirmasi_dan_ditolak() {
    let s = screen_with(vec![node(1, "android.widget.Button", "Kirim", true)]);
    let (out, dev, user) = run(
        &[r#"{"action":"tap","node":1}"#, r#"{"action":"done","summary":"batal"}"#],
        s,
        false,
        10,
    );
    assert!(matches!(out.unwrap(), Outcome::Done(_)));
    assert!(dev.performed.is_empty());
    assert_eq!(user.confirms, 1);
}

#[test]
fn tombol_sensitif_disetujui_dijalankan() {
    let s = screen_with(vec![node(1, "android.widget.Button", "Kirim", true)]);
    let (_, dev, user) = run(
        &[r#"{"action":"tap","node":1}"#, r#"{"action":"done","summary":"terkirim"}"#],
        s,
        true,
        10,
    );
    assert_eq!(dev.performed, vec![Action::Tap { node: 1 }]);
    assert_eq!(user.confirms, 1);
}

#[test]
fn kolom_sandi_diblokir() {
    let mut pw = node(1, "android.widget.EditText", "", false);
    pw.editable = true;
    pw.password = true;
    let s = screen_with(vec![pw]);
    let (out, dev, _) = run(
        &[r#"{"action":"type","text":"rahasia","node":1}"#, r#"{"action":"done","summary":"minta user"}"#],
        s,
        true,
        10,
    );
    assert!(matches!(out.unwrap(), Outcome::Done(_)));
    assert!(dev.performed.is_empty());
}

#[test]
fn pulih_dari_jawaban_bukan_json() {
    let s = screen_with(vec![]);
    let (out, _, _) = run(&["maaf saya bingung", r#"```json
{"action":"done","summary":"ok"}
```"#], s, true, 10);
    assert_eq!(out.unwrap(), Outcome::Done("ok".into()));
}

#[test]
fn gagal_parse_tiga_kali_jadi_error() {
    let (out, _, _) = run(&["a", "b", "c"], screen_with(vec![]), true, 10);
    assert!(out.is_err());
}

#[test]
fn aksi_berulang_di_layar_sama_dianggap_buntu() {
    let s = screen_with(vec![node(1, "android.widget.Button", "Cari", true)]);
    let tap = r#"{"action":"tap","node":1}"#;
    let (out, dev, _) = run(&[tap, tap, tap, tap, tap], s, true, 10);
    assert_eq!(out.unwrap(), Outcome::Stuck);
    assert_eq!(dev.performed.len(), 2);
}

#[test]
fn batas_langkah() {
    let s = screen_with(vec![]);
    let (out, _, _) = run(
        &[
            r#"{"action":"swipe","x1":1,"y1":1,"x2":1,"y2":2}"#,
            r#"{"action":"swipe","x1":1,"y1":1,"x2":1,"y2":3}"#,
            r#"{"action":"swipe","x1":1,"y1":1,"x2":1,"y2":4}"#,
        ],
        s,
        true,
        3,
    );
    assert_eq!(out.unwrap(), Outcome::StepLimit);
}

#[test]
fn dibatalkan_pengguna() {
    let llm = ScriptedLlm::new(&[]);
    let mut dev = FakeDevice { screen: screen_with(vec![]), performed: vec![] };
    let mut user = FakeUser { allow: true, confirms: 0, events: vec![] };
    let cancel = AtomicBool::new(true);
    let out = Agent::default().run("tes", &llm, &mut dev, &mut user, &cancel).unwrap();
    assert_eq!(out, Outcome::Cancelled);
}

#[test]
fn ekstrak_json_dengan_kurung_di_dalam_string() {
    let t = r#"hasil: {"action":"type","text":"a } b { c"} sisanya"#;
    assert_eq!(extract_json(t).unwrap(), r#"{"action":"type","text":"a } b { c"}"#);
    let d = parse_decision(t).unwrap();
    assert_eq!(d.action, Action::Type { text: "a } b { c".into(), node: None });
}

// ---- klien provider ----

fn cfg(kind: ProviderKind) -> ProviderConfig {
    ProviderConfig { kind, api_key: "KUNCI".into(), model: "m1".into() }
}

#[test]
fn bentuk_request_tiap_provider() {
    let msgs = [Message::user("halo"), Message::assistant("hai")];

    let r = provider::build_request(
        &cfg(ProviderKind::OpenAiCompatible { base_url: "https://api.example.com/v1/".into() }),
        "SYS",
        &msgs,
    );
    assert_eq!(r.url, "https://api.example.com/v1/chat/completions");
    assert!(r.headers.contains(&("Authorization".into(), "Bearer KUNCI".into())));
    assert!(r.body.contains(r#""role":"system""#));

    let r = provider::build_request(&cfg(ProviderKind::Anthropic), "SYS", &msgs);
    assert_eq!(r.url, "https://api.anthropic.com/v1/messages");
    assert!(r.headers.contains(&("x-api-key".into(), "KUNCI".into())));
    assert!(r.body.contains(r#""system":"SYS""#));

    let r = provider::build_request(&cfg(ProviderKind::Gemini), "SYS", &msgs);
    assert!(r.url.ends_with("/models/m1:generateContent"));
    assert!(r.body.contains(r#""role":"model""#));
}

#[test]
fn baca_respons_tiap_provider() {
    let oa = ProviderKind::OpenAiCompatible { base_url: String::new() };
    assert_eq!(
        provider::parse_response(&oa, r#"{"choices":[{"message":{"content":"x"}}]}"#).unwrap(),
        "x"
    );
    assert_eq!(
        provider::parse_response(&ProviderKind::Anthropic, r#"{"content":[{"type":"text","text":"a"},{"type":"text","text":"b"}]}"#).unwrap(),
        "ab"
    );
    assert_eq!(
        provider::parse_response(&ProviderKind::Gemini, r#"{"candidates":[{"content":{"parts":[{"text":"g"}]}}]}"#).unwrap(),
        "g"
    );
    let err = provider::parse_response(&ProviderKind::Anthropic, r#"{"error":{"message":"kunci salah"}}"#);
    assert!(matches!(err, Err(Error::Provider(m)) if m == "kunci salah"));
}
