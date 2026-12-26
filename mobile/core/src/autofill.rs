//! The vault as the autofill screen sees it: the copy on the phone, opened to read logins and nothing else. It has no
//! network and never rewrites the copy; the only thing it writes is the shared count of wrong passwords.

use std::path::PathBuf;

use zeroize::Zeroizing;

use crate::session::{AppError, FingerprintBlob, VaultApp};
use crate::view::LoginChoice;

pub struct Autofill {
    app: VaultApp,
}

impl Autofill {
    pub fn new(dir: PathBuf) -> Autofill {
        Autofill { app: VaultApp::read_only(dir) }
    }

    pub fn has_copy(&self) -> bool {
        self.app.has_copy()
    }

    /// Seconds still to wait after wrong passwords.
    pub fn wait_s(&self, now_ms: u64) -> u64 {
        self.app.status(now_ms).wait_s
    }

    /// Set up in the app; here it is only used.
    pub fn fingerprint_blob(&self) -> Option<FingerprintBlob> {
        self.app.fingerprint_blob()
    }

    pub fn unlock_password(&mut self, password: &str, now_ms: u64) -> Result<(), AppError> {
        self.app.unlock(password, now_ms).map(drop)
    }

    /// With the vault key the phone's secure hardware released after a fingerprint.
    pub fn unlock_key(&mut self, key: &[u8], now_ms: u64) -> Result<(), AppError> {
        let since = self.app.epoch();
        self.app.unlock_with_key(key, since, now_ms).map(drop)
    }

    /// Every login, without its password.
    pub fn logins(&self) -> Result<Vec<LoginChoice>, AppError> {
        self.app.logins()
    }

    /// The logins saved for a website, without their passwords.
    pub fn logins_for(&self, web_domain: &str) -> Result<Vec<LoginChoice>, AppError> {
        self.app.logins_for(web_domain)
    }

    /// The username or password of one login. Any other entry or field is refused.
    pub fn value(&self, id: &str, field: &str) -> Result<Zeroizing<String>, AppError> {
        if !matches!(field, "username" | "password") || !self.logins()?.iter().any(|l| l.id == id) {
            return Err(AppError::NotFound);
        }
        self.app.value(id, field)
    }
}
