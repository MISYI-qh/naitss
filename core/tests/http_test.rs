#![cfg(feature = "http")]
use naitss_core::http::UreqClient;
use naitss_core::*;
use std::io::{Read, Write};
use std::net::TcpListener;
use std::thread;

/// Server HTTP tiruan: membalas satu permintaan dengan status dan badan tertentu,
/// lalu mengembalikan permintaan mentah yang diterimanya.
fn serve_once(status: &str, body: &str) -> (String, thread::JoinHandle<String>) {
    let listener = TcpListener::bind("127.0.0.1:0").unwrap();
    let url = format!("http://{}", listener.local_addr().unwrap());
    let reply = format!(
        "HTTP/1.1 {status}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
        body.len()
    );
    let h = thread::spawn(move || {
        let (mut s, _) = listener.accept().unwrap();
        let mut buf = vec![0u8; 16384];
        let mut got = Vec::new();
        loop {
            let n = s.read(&mut buf).unwrap();
            got.extend_from_slice(&buf[..n]);
            let text = String::from_utf8_lossy(&got);
            if let Some(i) = text.find("\r\n\r\n") {
                let len: usize = text[..i]
                    .lines()
                    .find_map(|l| l.to_lowercase().strip_prefix("content-length:").map(|v| v.trim().parse().unwrap()))
                    .unwrap_or(0);
                if got.len() >= i + 4 + len {
                    break;
                }
            }
            if n == 0 {
                break;
            }
        }
        s.write_all(reply.as_bytes()).unwrap();
        String::from_utf8_lossy(&got).to_string()
    });
    (url, h)
}

fn client(base: String) -> LlmClient<UreqClient> {
    LlmClient {
        cfg: ProviderConfig {
            kind: ProviderKind::OpenAiCompatible { base_url: base },
            api_key: "KUNCI".into(),
            model: "m1".into(),
        },
        http: UreqClient::new(10),
    }
}

#[test]
fn permintaan_sampai_dan_jawaban_dibaca() {
    let (url, h) = serve_once("200 OK", r#"{"choices":[{"message":{"content":"{\"action\":\"back\"}"}}]}"#);
    let out = client(url).complete("SYS", &[Message::user("halo")]).unwrap();
    assert_eq!(out, r#"{"action":"back"}"#);
    let raw = h.join().unwrap().to_lowercase();
    assert!(raw.starts_with("post /chat/completions"));
    assert!(raw.contains("authorization: bearer kunci"));
    assert!(raw.contains("\"model\":\"m1\""));
}

#[test]
fn galat_penyedia_diteruskan_sebagai_pesan_asli() {
    let (url, _h) = serve_once("401 Unauthorized", r#"{"error":{"message":"kunci salah"}}"#);
    let err = client(url).complete("SYS", &[Message::user("halo")]).unwrap_err();
    assert!(matches!(err, Error::Provider(m) if m == "kunci salah"));
}

#[test]
fn galat_non_json_jadi_galat_jaringan() {
    let (url, _h) = serve_once("502 Bad Gateway", "<html>bad gateway</html>");
    let err = client(url).complete("SYS", &[Message::user("halo")]).unwrap_err();
    assert!(matches!(err, Error::Http(m) if m.starts_with("HTTP 502")));
}
