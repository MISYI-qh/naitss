use crate::error::{Error, Result};
use serde::{Deserialize, Serialize};

fn default_swipe_ms() -> u32 {
    300
}

/// Aksi yang boleh dilakukan agen di HP.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(tag = "action", rename_all = "snake_case")]
pub enum Action {
    Tap { node: u32 },
    TapXy { x: i32, y: i32 },
    Type {
        text: String,
        #[serde(default)]
        node: Option<u32>,
    },
    Swipe {
        x1: i32,
        y1: i32,
        x2: i32,
        y2: i32,
        #[serde(default = "default_swipe_ms")]
        ms: u32,
    },
    Back,
    Home,
    OpenApp { package: String },
    Wait { ms: u32 },
    Ask { question: String },
    Done { summary: String },
}

impl Action {
    pub fn describe(&self) -> String {
        match self {
            Action::Tap { node } => format!("ketuk elemen [{node}]"),
            Action::TapXy { x, y } => format!("ketuk titik ({x}, {y})"),
            Action::Type { text, .. } => format!("ketik \"{text}\""),
            Action::Swipe { .. } => "geser layar".to_string(),
            Action::Back => "kembali".to_string(),
            Action::Home => "ke layar utama".to_string(),
            Action::OpenApp { package } => format!("buka {package}"),
            Action::Wait { ms } => format!("tunggu {ms} ms"),
            Action::Ask { question } => format!("tanya: {question}"),
            Action::Done { summary } => format!("selesai: {summary}"),
        }
    }
}

/// Keputusan satu langkah dari model: pikiran singkat + satu aksi.
#[derive(Debug, Clone, Deserialize)]
pub struct Decision {
    #[serde(default)]
    pub thought: String,
    #[serde(flatten)]
    pub action: Action,
}

/// Ambil objek JSON pertama yang seimbang dari teks (model kadang membungkusnya dengan ```).
pub fn extract_json(text: &str) -> Option<&str> {
    let start = text.find('{')?;
    let bytes = text.as_bytes();
    let (mut depth, mut in_str, mut esc) = (0i32, false, false);
    for (i, &b) in bytes.iter().enumerate().skip(start) {
        if in_str {
            if esc {
                esc = false;
            } else if b == b'\\' {
                esc = true;
            } else if b == b'"' {
                in_str = false;
            }
            continue;
        }
        match b {
            b'"' => in_str = true,
            b'{' => depth += 1,
            b'}' => {
                depth -= 1;
                if depth == 0 {
                    return Some(&text[start..=i]);
                }
            }
            _ => {}
        }
    }
    None
}

pub fn parse_decision(text: &str) -> Result<Decision> {
    let json = extract_json(text).ok_or_else(|| Error::Parse("tidak ada objek JSON".into()))?;
    Ok(serde_json::from_str(json)?)
}
