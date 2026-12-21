//! Inti agen Naitss. Tidak bergantung pada Android: perangkat, jaringan, dan
//! antarmuka pengguna masuk lewat trait, sehingga seluruh logika bisa dites di PC.
pub mod action;
pub mod agent;
pub mod bridge;
pub mod error;
#[cfg(feature = "http")]
pub mod http;
pub mod prompt;
pub mod provider;
pub mod safety;
pub mod screen;

pub use action::{Action, Decision};
pub use agent::{Agent, CursorKind, Device, Event, Outcome, Status, UserChannel};
pub use error::{Error, Result};
pub use provider::{HttpClient, Llm, LlmClient, Message, ProviderConfig, ProviderKind, Request, Role};
pub use screen::{Bounds, Node, Screen};
