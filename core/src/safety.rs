use crate::action::Action;
use crate::screen::Screen;

#[derive(Debug, Clone, PartialEq)]
pub enum Verdict {
    Allow,
    /// Butuh persetujuan pengguna dulu.
    Confirm(String),
    /// Diblokir; agen harus mencari cara lain atau bertanya.
    Deny(String),
}

const SENSITIVE: &[&str] = &[
    "kirim", "send", "bayar", "pay", "transfer", "hapus", "delete", "remove", "beli", "buy",
    "checkout", "order", "pesan sekarang", "konfirmasi", "confirm", "logout", "keluar", "post",
    "posting", "unggah", "upload", "submit", "setuju", "agree", "izinkan", "allow", "instal",
    "install", "reset",
];

fn sensitive(label: &str) -> bool {
    let l = label.to_lowercase();
    SENSITIVE.iter().any(|w| l.contains(w))
}

pub fn check(action: &Action, screen: &Screen) -> Verdict {
    match action {
        Action::Tap { node } => match screen.find(*node) {
            None => Verdict::Deny(format!("elemen [{node}] tidak ada di layar")),
            Some(n) if sensitive(&n.label()) => {
                Verdict::Confirm(format!("menekan \"{}\"", n.label()))
            }
            Some(_) => Verdict::Allow,
        },
        Action::TapXy { x, y } => {
            let hit = screen
                .nodes()
                .into_iter()
                .find(|n| n.clickable && n.bounds.contains(*x, *y) && sensitive(&n.label()));
            match hit {
                Some(n) => Verdict::Confirm(format!("menekan \"{}\"", n.label())),
                None => Verdict::Allow,
            }
        }
        Action::Type { node: Some(id), .. } => match screen.find(*id) {
            None => Verdict::Deny(format!("elemen [{id}] tidak ada di layar")),
            Some(n) if n.password => {
                Verdict::Deny("kolom kata sandi: minta pengguna mengisinya sendiri".into())
            }
            Some(_) => Verdict::Allow,
        },
        _ => Verdict::Allow,
    }
}
