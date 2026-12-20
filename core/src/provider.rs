use crate::error::{Error, Result};
use serde_json::{json, Value};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Role {
    User,
    Assistant,
}

#[derive(Debug, Clone, PartialEq)]
pub struct Message {
    pub role: Role,
    pub content: String,
}

impl Message {
    pub fn user(c: impl Into<String>) -> Self {
        Message { role: Role::User, content: c.into() }
    }
    pub fn assistant(c: impl Into<String>) -> Self {
        Message { role: Role::Assistant, content: c.into() }
    }
}

#[derive(Debug, Clone, PartialEq)]
pub enum ProviderKind {
    /// OpenAI, OpenRouter, DeepSeek, Kimi, Qwen, Groq, dll. (format /chat/completions)
    OpenAiCompatible { base_url: String },
    Anthropic,
    Gemini,
}

#[derive(Debug, Clone)]
pub struct ProviderConfig {
    pub kind: ProviderKind,
    pub api_key: String,
    pub model: String,
}

#[derive(Debug, Clone, PartialEq)]
pub struct Request {
    pub url: String,
    pub headers: Vec<(String, String)>,
    pub body: String,
}

/// Pengirim HTTP. Di Android diisi dari sisi platform (atau klien Rust); di tes diisi tiruan.
pub trait HttpClient {
    fn post_json(&self, req: &Request) -> Result<String>;
}

pub trait Llm {
    fn complete(&self, system: &str, messages: &[Message]) -> Result<String>;
}

fn hdr(k: &str, v: &str) -> (String, String) {
    (k.to_string(), v.to_string())
}

pub fn build_request(cfg: &ProviderConfig, system: &str, messages: &[Message]) -> Request {
    match &cfg.kind {
        ProviderKind::OpenAiCompatible { base_url } => {
            let mut msgs = vec![json!({"role": "system", "content": system})];
            for m in messages {
                let role = if m.role == Role::User { "user" } else { "assistant" };
                msgs.push(json!({"role": role, "content": m.content}));
            }
            Request {
                url: format!("{}/chat/completions", base_url.trim_end_matches('/')),
                headers: vec![
                    hdr("Content-Type", "application/json"),
                    hdr("Authorization", &format!("Bearer {}", cfg.api_key)),
                ],
                body: json!({"model": cfg.model, "messages": msgs, "temperature": 0}).to_string(),
            }
        }
        ProviderKind::Anthropic => {
            let msgs: Vec<Value> = messages
                .iter()
                .map(|m| {
                    let role = if m.role == Role::User { "user" } else { "assistant" };
                    json!({"role": role, "content": m.content})
                })
                .collect();
            Request {
                url: "https://api.anthropic.com/v1/messages".to_string(),
                headers: vec![
                    hdr("Content-Type", "application/json"),
                    hdr("x-api-key", &cfg.api_key),
                    hdr("anthropic-version", "2023-06-01"),
                ],
                body: json!({"model": cfg.model, "max_tokens": 1024, "system": system, "messages": msgs})
                    .to_string(),
            }
        }
        ProviderKind::Gemini => {
            let contents: Vec<Value> = messages
                .iter()
                .map(|m| {
                    let role = if m.role == Role::User { "user" } else { "model" };
                    json!({"role": role, "parts": [{"text": m.content}]})
                })
                .collect();
            Request {
                url: format!(
                    "https://generativelanguage.googleapis.com/v1beta/models/{}:generateContent",
                    cfg.model
                ),
                headers: vec![
                    hdr("Content-Type", "application/json"),
                    hdr("x-goog-api-key", &cfg.api_key),
                ],
                body: json!({
                    "systemInstruction": {"parts": [{"text": system}]},
                    "contents": contents,
                    "generationConfig": {"temperature": 0}
                })
                .to_string(),
            }
        }
    }
}

fn api_error(v: &Value) -> Option<String> {
    v.get("error").map(|e| {
        e.get("message")
            .and_then(|m| m.as_str())
            .map(str::to_string)
            .unwrap_or_else(|| e.to_string())
    })
}

pub fn parse_response(kind: &ProviderKind, raw: &str) -> Result<String> {
    let v: Value = serde_json::from_str(raw)?;
    if let Some(msg) = api_error(&v) {
        return Err(Error::Provider(msg));
    }
    let text = match kind {
        ProviderKind::OpenAiCompatible { .. } => v["choices"][0]["message"]["content"]
            .as_str()
            .map(str::to_string),
        ProviderKind::Anthropic => v["content"].as_array().map(|parts| {
            parts
                .iter()
                .filter_map(|p| p["text"].as_str())
                .collect::<Vec<_>>()
                .join("")
        }),
        ProviderKind::Gemini => v["candidates"][0]["content"]["parts"].as_array().map(|parts| {
            parts
                .iter()
                .filter_map(|p| p["text"].as_str())
                .collect::<Vec<_>>()
                .join("")
        }),
    };
    match text {
        Some(t) if !t.is_empty() => Ok(t),
        _ => Err(Error::Provider("respons kosong atau formatnya tidak dikenal".into())),
    }
}

pub struct LlmClient<H: HttpClient> {
    pub cfg: ProviderConfig,
    pub http: H,
}

impl<H: HttpClient> Llm for LlmClient<H> {
    fn complete(&self, system: &str, messages: &[Message]) -> Result<String> {
        let req = build_request(&self.cfg, system, messages);
        let raw = self.http.post_json(&req)?;
        parse_response(&self.cfg.kind, &raw)
    }
}
