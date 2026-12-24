use thiserror::Error;

pub type Result<T> = std::result::Result<T, CoreError>;

#[derive(Debug, Error)]
pub enum CoreError {
    #[error("refused to contact non-local address {0} — this app only ever speaks to devices on your LAN")]
    NonLocalAddressRejected(String),

    #[error("invalid input: {0}")]
    InvalidInput(String),

    #[error("device {0} did not respond in time")]
    Timeout(String),

    #[error("device {0} is not configured yet (missing local key/token)")]
    MissingCredentials(String),

    #[error("protocol error: {0}")]
    Protocol(String),

    #[error("decryption/authentication failed for device {0} — local key or token is likely wrong")]
    CryptoFailure(String),

    #[error("i/o error: {0}")]
    Io(#[from] std::io::Error),

    #[error("serialization error: {0}")]
    Serde(#[from] serde_json::Error),

    #[error("config store error: {0}")]
    Config(String),
}
