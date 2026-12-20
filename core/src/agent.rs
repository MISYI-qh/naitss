use crate::action::{parse_decision, Action};
use crate::error::{Error, Result};
use crate::prompt::SYSTEM_PROMPT;
use crate::provider::{Llm, Message, Role};
use crate::safety::{check, Verdict};
use crate::screen::Screen;
use std::sync::atomic::{AtomicBool, Ordering};

/// Sisi Android: membaca layar dan menjalankan aksi.
pub trait Device {
    fn observe(&mut self) -> Result<Screen>;
    fn perform(&mut self, action: &Action, screen: &Screen) -> Result<()>;
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Status {
    Observing,
    Thinking,
    Acting,
    Blocked,
    Finished,
}

#[derive(Debug, Clone, PartialEq)]
pub enum CursorKind {
    Tap,
    Swipe { to_x: i32, to_y: i32 },
    Type,
}

/// Peristiwa untuk overlay: tombol muka (status) dan kursor.
#[derive(Debug, Clone, PartialEq)]
pub enum Event {
    Status(Status),
    Thought(String),
    Cursor { x: i32, y: i32, kind: CursorKind },
    Typing(String),
    Message(String),
}

/// Sisi pengguna: konfirmasi, pertanyaan, dan notifikasi ke overlay.
pub trait UserChannel {
    fn confirm(&mut self, reason: &str, action: &Action) -> bool;
    fn ask(&mut self, question: &str) -> Option<String>;
    fn notify(&mut self, event: Event);
}

#[derive(Debug, Clone, PartialEq)]
pub enum Outcome {
    Done(String),
    StepLimit,
    Cancelled,
    Stuck,
}

pub struct Agent {
    pub max_steps: usize,
    pub max_nodes: usize,
}

impl Default for Agent {
    fn default() -> Self {
        Agent { max_steps: 30, max_nodes: 120 }
    }
}

struct Entry {
    msg: Message,
    screen: bool,
}

/// Susun riwayat: hanya 2 layar terakhir yang utuh, sisanya diringkas agar hemat token.
fn build_messages(entries: &[Entry]) -> Vec<Message> {
    let total = entries.iter().filter(|e| e.screen).count();
    let mut seen = 0usize;
    entries
        .iter()
        .map(|e| {
            if e.screen {
                seen += 1;
                if total - seen >= 2 {
                    return Message { role: Role::User, content: "(layar lama dihilangkan)".into() };
                }
            }
            e.msg.clone()
        })
        .collect()
}

fn cursor_for(action: &Action, screen: &Screen) -> Option<Event> {
    match action {
        Action::Tap { node } => screen.find(*node).map(|n| {
            let (x, y) = n.bounds.center();
            Event::Cursor { x, y, kind: CursorKind::Tap }
        }),
        Action::TapXy { x, y } => Some(Event::Cursor { x: *x, y: *y, kind: CursorKind::Tap }),
        Action::Type { node: Some(id), .. } => screen.find(*id).map(|n| {
            let (x, y) = n.bounds.center();
            Event::Cursor { x, y, kind: CursorKind::Type }
        }),
        Action::Swipe { x1, y1, x2, y2, .. } => Some(Event::Cursor {
            x: *x1,
            y: *y1,
            kind: CursorKind::Swipe { to_x: *x2, to_y: *y2 },
        }),
        _ => None,
    }
}

impl Agent {
    pub fn run<L: Llm, D: Device, U: UserChannel>(
        &self,
        task: &str,
        llm: &L,
        device: &mut D,
        user: &mut U,
        cancel: &AtomicBool,
    ) -> Result<Outcome> {
        let system = format!("{SYSTEM_PROMPT}\n\nOWNER'S TASK: {task}");
        let mut entries: Vec<Entry> = Vec::new();
        let mut note = String::new();
        let (mut parse_fail, mut dev_fail, mut repeats) = (0u32, 0u32, 0u32);
        let mut last: Option<(u64, Action)> = None;

        for _ in 0..self.max_steps {
            if cancel.load(Ordering::Relaxed) {
                return Ok(Outcome::Cancelled);
            }
            user.notify(Event::Status(Status::Observing));
            let screen = device.observe()?;

            let mut content = String::new();
            if !note.is_empty() {
                content.push_str(&format!("NOTE: {note}\n\n"));
                note.clear();
            }
            content.push_str(&format!(
                "APP: {}\nSCREEN:\n{}",
                screen.package,
                screen.render(self.max_nodes)
            ));
            entries.push(Entry { msg: Message::user(content), screen: true });

            user.notify(Event::Status(Status::Thinking));
            let raw = llm.complete(&system, &build_messages(&entries))?;
            entries.push(Entry { msg: Message::assistant(raw.clone()), screen: false });

            let decision = match parse_decision(&raw) {
                Ok(d) => {
                    parse_fail = 0;
                    d
                }
                Err(e) => {
                    parse_fail += 1;
                    if parse_fail >= 3 {
                        return Err(e);
                    }
                    note = "Your last reply was not a single valid JSON object. Reply with JSON only.".into();
                    continue;
                }
            };
            if !decision.thought.is_empty() {
                user.notify(Event::Thought(decision.thought.clone()));
            }
            let action = decision.action;

            // Deteksi buntu: layar sama + aksi sama berulang.
            let key = (screen.fingerprint(), action.clone());
            if last.as_ref() == Some(&key) {
                repeats += 1;
                if repeats >= 2 {
                    user.notify(Event::Message("Naitss berhenti: langkah berulang tanpa hasil.".into()));
                    return Ok(Outcome::Stuck);
                }
            } else {
                repeats = 0;
            }
            last = Some(key);

            match &action {
                Action::Done { summary } => {
                    user.notify(Event::Status(Status::Finished));
                    user.notify(Event::Message(summary.clone()));
                    return Ok(Outcome::Done(summary.clone()));
                }
                Action::Ask { question } => match user.ask(question) {
                    Some(ans) => {
                        note = format!("Owner's answer: {ans}");
                        continue;
                    }
                    None => return Ok(Outcome::Cancelled),
                },
                _ => {}
            }

            match check(&action, &screen) {
                Verdict::Deny(reason) => {
                    user.notify(Event::Status(Status::Blocked));
                    note = format!("Action blocked: {reason}. Use \"ask\" or pick another approach.");
                    continue;
                }
                Verdict::Confirm(reason) => {
                    if !user.confirm(&reason, &action) {
                        note = "The owner declined this action. Do not retry it; ask what to do instead.".into();
                        continue;
                    }
                }
                Verdict::Allow => {}
            }

            user.notify(Event::Status(Status::Acting));
            if let Some(ev) = cursor_for(&action, &screen) {
                user.notify(ev);
            }
            if let Action::Type { text, .. } = &action {
                user.notify(Event::Typing(text.clone()));
            }
            match device.perform(&action, &screen) {
                Ok(()) => {
                    dev_fail = 0;
                    note = format!("Last action ({}) was executed.", action.describe());
                }
                Err(e) => {
                    dev_fail += 1;
                    if dev_fail >= 3 {
                        return Err(Error::Device(format!("gagal berulang: {e}")));
                    }
                    note = format!("Last action failed: {e}. Try a different approach.");
                }
            }
        }
        Ok(Outcome::StepLimit)
    }
}
