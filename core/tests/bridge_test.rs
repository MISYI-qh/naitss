use naitss_core::bridge::{event_to_json, run_json, screen_from_json, Bridge};
use naitss_core::{CursorKind, Event, Status};
use serde_json::Value;
use std::cell::RefCell;
use std::collections::VecDeque;
use std::sync::atomic::AtomicBool;

const SCREEN: &str = r#"{"package":"com.test","root":{"id":0,"class":"android.widget.FrameLayout","bounds":[0,0,1080,2400],
 "children":[{"id":1,"class":"android.widget.Button","text":"Cari","bounds":[100,200,300,300],"clickable":true},
             {"id":2,"class":"android.widget.Button","text":"Kirim","bounds":[100,400,300,500],"clickable":true}]}}"#;

fn openai(content: &str) -> String {
    serde_json::json!({"choices":[{"message":{"content": content}}]}).to_string()
}

struct Mock {
    llm: RefCell<VecDeque<String>>,
    performed: RefCell<Vec<String>>,
    events: RefCell<Vec<String>>,
    http_requests: RefCell<Vec<String>>,
    allow: bool,
}
impl Mock {
    fn new(replies: &[&str], allow: bool) -> Self {
        Mock {
            llm: RefCell::new(replies.iter().map(|r| openai(r)).collect()),
            performed: RefCell::default(),
            events: RefCell::default(),
            http_requests: RefCell::default(),
            allow,
        }
    }
}
impl Bridge for Mock {
    fn observe(&self) -> Result<String, String> {
        Ok(SCREEN.into())
    }
    fn perform(&self, a: &str) -> Result<(), String> {
        self.performed.borrow_mut().push(a.into());
        Ok(())
    }
    fn confirm(&self, _r: &str, _a: &str) -> bool {
        self.allow
    }
    fn ask(&self, _q: &str) -> Option<String> {
        None
    }
    fn notify(&self, e: &str) {
        self.events.borrow_mut().push(e.into());
    }
    fn http(&self, r: &str) -> Result<String, String> {
        self.http_requests.borrow_mut().push(r.into());
        self.llm.borrow_mut().pop_front().ok_or_else(|| "habis".to_string())
    }
}

fn cfg() -> &'static str {
    r#"{"provider":"openai","api_key":"K","model":"m"}"#
}

#[test]
fn layar_json_dibaca_benar() {
    let s = screen_from_json(SCREEN).unwrap();
    assert_eq!(s.package, "com.test");
    assert_eq!(s.find(1).unwrap().text, "Cari");
    assert_eq!(s.find(1).unwrap().bounds.center(), (200, 250));
}

#[test]
fn event_jadi_json() {
    let v: Value = serde_json::from_str(&event_to_json(&Event::Cursor {
        x: 1,
        y: 2,
        kind: CursorKind::Swipe { to_x: 3, to_y: 4 },
    }))
    .unwrap();
    assert_eq!(v["type"], "cursor");
    assert_eq!(v["kind"], "swipe");
    assert_eq!(v["to_y"], 4);
    let v: Value = serde_json::from_str(&event_to_json(&Event::Status(Status::Thinking))).unwrap();
    assert_eq!(v["value"], "thinking");
}

#[test]
fn alur_penuh_lewat_jembatan() {
    let m = Mock::new(&[r#"{"thought":"cari","action":"tap","node":1}"#, r#"{"action":"done","summary":"beres"}"#], true);
    let out: Value = serde_json::from_str(&run_json(cfg(), "tes", &m, &AtomicBool::new(false))).unwrap();
    assert_eq!(out["outcome"], "done");
    assert_eq!(out["summary"], "beres");
    assert_eq!(m.performed.borrow().as_slice(), [r#"{"action":"tap","node":1}"#]);
    assert!(m.events.borrow().iter().any(|e| e.contains(r#""kind":"tap""#) && e.contains(r#""x":200"#)));
    // permintaan HTTP memuat kunci dan URL penyedia
    let req: Value = serde_json::from_str(&m.http_requests.borrow()[0]).unwrap();
    assert_eq!(req["url"], "https://api.openai.com/v1/chat/completions");
    assert_eq!(req["headers"][1][1], "Bearer K");
}

#[test]
fn konfirmasi_ditolak_lewat_jembatan() {
    let m = Mock::new(&[r#"{"action":"tap","node":2}"#, r#"{"action":"done","summary":"batal"}"#], false);
    let out: Value = serde_json::from_str(&run_json(cfg(), "tes", &m, &AtomicBool::new(false))).unwrap();
    assert_eq!(out["outcome"], "done");
    assert!(m.performed.borrow().is_empty());
}

#[test]
fn konfigurasi_salah_dilaporkan() {
    let m = Mock::new(&[], true);
    for c in [
        "bukan json",
        r#"{"provider":"xyz","api_key":"K","model":"m"}"#,
        r#"{"provider":"openai","api_key":" ","model":"m"}"#,
    ] {
        let out: Value = serde_json::from_str(&run_json(c, "tes", &m, &AtomicBool::new(false))).unwrap();
        assert_eq!(out["outcome"], "error", "{c}");
    }
}

#[test]
fn galat_jaringan_jadi_hasil_error() {
    let m = Mock::new(&[], true); // http() akan gagal: antrean kosong
    let out: Value = serde_json::from_str(&run_json(cfg(), "tes", &m, &AtomicBool::new(false))).unwrap();
    assert_eq!(out["outcome"], "error");
    assert!(out["message"].as_str().unwrap().contains("jaringan"));
}
