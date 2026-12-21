//! Klien HTTP nyata (HTTPS lewat rustls). Aktif dengan `--features http`.
use crate::error::{Error, Result};
use crate::provider::{HttpClient, Request};
use std::io::Read;
use std::time::Duration;

pub struct UreqClient {
    agent: ureq::Agent,
}

impl UreqClient {
    pub fn new(timeout_secs: u64) -> Self {
        let agent = ureq::AgentBuilder::new()
            .timeout(Duration::from_secs(timeout_secs))
            .build();
        UreqClient { agent }
    }
}

impl Default for UreqClient {
    fn default() -> Self {
        Self::new(60)
    }
}

fn read_body(resp: ureq::Response) -> Result<String> {
    let mut s = String::new();
    resp.into_reader()
        .take(4 * 1024 * 1024)
        .read_to_string(&mut s)
        .map_err(|e| Error::Http(e.to_string()))?;
    Ok(s)
}

impl HttpClient for UreqClient {
    fn post_json(&self, req: &Request) -> Result<String> {
        let mut r = self.agent.post(&req.url);
        for (k, v) in &req.headers {
            r = r.set(k, v);
        }
        match r.send_string(&req.body) {
            Ok(resp) => read_body(resp),
            Err(ureq::Error::Status(code, resp)) => {
                let body = read_body(resp).unwrap_or_default();
                // Penyedia AI mengirim galat berbentuk JSON ({"error": {...}}):
                // teruskan agar pesan aslinya (mis. kunci salah) sampai ke pengguna.
                if body.trim_start().starts_with('{') && body.contains("\"error\"") {
                    Ok(body)
                } else {
                    let short: String = body.chars().take(200).collect();
                    Err(Error::Http(format!("HTTP {code}: {short}")))
                }
            }
            Err(e) => Err(Error::Http(e.to_string())),
        }
    }
}
