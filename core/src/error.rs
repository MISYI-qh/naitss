use std::fmt;

#[derive(Debug)]
pub enum Error {
    Http(String),
    Provider(String),
    Parse(String),
    Device(String),
}

pub type Result<T> = std::result::Result<T, Error>;

impl fmt::Display for Error {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Error::Http(m) => write!(f, "jaringan: {m}"),
            Error::Provider(m) => write!(f, "penyedia AI: {m}"),
            Error::Parse(m) => write!(f, "format jawaban: {m}"),
            Error::Device(m) => write!(f, "perangkat: {m}"),
        }
    }
}

impl std::error::Error for Error {}

impl From<serde_json::Error> for Error {
    fn from(e: serde_json::Error) -> Self {
        Error::Parse(e.to_string())
    }
}
