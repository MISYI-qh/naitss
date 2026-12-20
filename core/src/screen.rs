use std::collections::hash_map::DefaultHasher;
use std::hash::{Hash, Hasher};

#[derive(Debug, Clone, Copy, Default, PartialEq)]
pub struct Bounds {
    pub left: i32,
    pub top: i32,
    pub right: i32,
    pub bottom: i32,
}

impl Bounds {
    pub fn center(&self) -> (i32, i32) {
        ((self.left + self.right) / 2, (self.top + self.bottom) / 2)
    }
    pub fn contains(&self, x: i32, y: i32) -> bool {
        x >= self.left && x <= self.right && y >= self.top && y <= self.bottom
    }
}

#[derive(Debug, Clone, Default)]
pub struct Node {
    pub id: u32,
    pub class: String,
    pub text: String,
    pub desc: String,
    pub bounds: Bounds,
    pub clickable: bool,
    pub editable: bool,
    pub scrollable: bool,
    pub password: bool,
    pub children: Vec<Node>,
}

impl Node {
    pub fn label(&self) -> String {
        if !self.text.is_empty() {
            self.text.clone()
        } else {
            self.desc.clone()
        }
    }

    fn interesting(&self) -> bool {
        !self.text.is_empty()
            || !self.desc.is_empty()
            || self.clickable
            || self.editable
            || self.scrollable
    }
}

#[derive(Debug, Clone)]
pub struct Screen {
    pub package: String,
    pub root: Node,
}

fn collect<'a>(n: &'a Node, out: &mut Vec<&'a Node>) {
    out.push(n);
    for c in &n.children {
        collect(c, out);
    }
}

impl Screen {
    pub fn nodes(&self) -> Vec<&Node> {
        let mut v = Vec::new();
        collect(&self.root, &mut v);
        v
    }

    pub fn find(&self, id: u32) -> Option<&Node> {
        self.nodes().into_iter().find(|n| n.id == id)
    }

    /// Teks ringkas untuk model: hanya elemen yang bermakna, lengkap dengan id.
    pub fn render(&self, max_nodes: usize) -> String {
        let all = self.nodes();
        let mut out = String::new();
        let mut shown = 0usize;
        for n in all.iter().filter(|n| n.interesting()) {
            if shown >= max_nodes {
                out.push_str("... (elemen lain dipotong)\n");
                break;
            }
            let class = n.class.rsplit('.').next().unwrap_or("View");
            let mut flags = Vec::new();
            if n.clickable {
                flags.push("klik");
            }
            if n.editable {
                flags.push("isian");
            }
            if n.scrollable {
                flags.push("gulir");
            }
            if n.password {
                flags.push("sandi");
            }
            let mut line = format!("[{}] {}", n.id, class);
            if !n.text.is_empty() {
                line.push_str(&format!(" \"{}\"", clip(&n.text, 80)));
            }
            if !n.desc.is_empty() {
                line.push_str(&format!(" desc=\"{}\"", clip(&n.desc, 60)));
            }
            if !flags.is_empty() {
                line.push_str(&format!(" ({})", flags.join(",")));
            }
            out.push_str(&line);
            out.push('\n');
            shown += 1;
        }
        if out.is_empty() {
            out.push_str("(layar kosong atau tidak terbaca)\n");
        }
        out
    }

    pub fn fingerprint(&self) -> u64 {
        let mut h = DefaultHasher::new();
        self.package.hash(&mut h);
        self.render(usize::MAX).hash(&mut h);
        h.finish()
    }
}

fn clip(s: &str, max: usize) -> String {
    if s.chars().count() <= max {
        s.replace('\n', " ")
    } else {
        let t: String = s.chars().take(max).collect();
        format!("{}...", t.replace('\n', " "))
    }
}
