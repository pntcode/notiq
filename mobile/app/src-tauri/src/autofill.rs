//! What Android's autofill screen calls directly (`autofill/Core.kt`), without the web view or Tauri running.
//! One open vault at most, read only (`notiq_core::autofill`). Nothing here logs; errors are fixed words.

use std::sync::{Mutex, MutexGuard, PoisonError};

use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jbyteArray, jstring};
use jni::JNIEnv;
use notiq_core::autofill::Autofill;
use notiq_core::session::AppError;
use notiq_core::vault_db::now_ms;
use serde_json::json;
use zeroize::Zeroizing;

static SESSION: Mutex<Option<Autofill>> = Mutex::new(None);

fn session() -> MutexGuard<'static, Option<Autofill>> {
    SESSION.lock().unwrap_or_else(PoisonError::into_inner)
}

/// A panic must not cross into Java: it reads as "nothing".
fn guard<T>(nothing: T, f: impl FnOnce() -> Option<T>) -> T {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(f)).ok().flatten().unwrap_or(nothing)
}

fn text(env: &mut JNIEnv, value: &JString) -> Option<String> {
    env.get_string(value).ok().map(String::from)
}

fn give(env: &mut JNIEnv, value: &str) -> Option<jstring> {
    env.new_string(value).ok().map(|s| s.into_raw())
}

fn word(result: Result<(), AppError>) -> String {
    match result {
        Ok(()) => String::new(),
        Err(AppError::WrongPassword) => "wrong".into(),
        Err(AppError::Wait(seconds)) => format!("wait:{seconds}"),
        Err(AppError::NoCopy) => "nocopy".into(),
        Err(AppError::NoFingerprint) => "nofinger".into(),
        Err(_) => "failed".into(),
    }
}

/// Starts over, locked. Returns what the screen needs to know before an unlock.
#[no_mangle]
pub extern "system" fn Java_com_trexolab_notiq_vault_autofill_Core_start<'a>(mut env: JNIEnv<'a>, _class: JClass<'a>, data_dir: JString<'a>) -> jstring {
    guard(std::ptr::null_mut(), move || {
        let fill = Autofill::new(text(&mut env, &data_dir)?.into());
        let finger = fill.fingerprint_blob();
        let info = json!({
            "hasCopy": fill.has_copy(),
            "waitS": fill.wait_s(now_ms()),
            "iv": finger.as_ref().map(|f| &f.iv),
            "data": finger.as_ref().map(|f| &f.data),
        });
        *session() = Some(fill);
        give(&mut env, &info.to_string())
    })
}

/// "" when it opened.
fn unlock(env: &mut JNIEnv, secret: &JByteArray, open: impl FnOnce(&mut Autofill, &[u8]) -> Result<(), AppError>) -> Option<jstring> {
    let secret = Zeroizing::new(env.convert_byte_array(secret).ok()?);
    let result = open(session().as_mut()?, &secret);
    give(env, &word(result))
}

#[no_mangle]
pub extern "system" fn Java_com_trexolab_notiq_vault_autofill_Core_unlockPassword<'a>(mut env: JNIEnv<'a>, _class: JClass<'a>, password: JByteArray<'a>) -> jstring {
    guard(std::ptr::null_mut(), move || {
        unlock(&mut env, &password, |fill, bytes| {
            let password = std::str::from_utf8(bytes).map_err(|_| AppError::WrongPassword)?;
            fill.unlock_password(password, now_ms())
        })
    })
}

#[no_mangle]
pub extern "system" fn Java_com_trexolab_notiq_vault_autofill_Core_unlockKey<'a>(mut env: JNIEnv<'a>, _class: JClass<'a>, key: JByteArray<'a>) -> jstring {
    guard(std::ptr::null_mut(), move || unlock(&mut env, &key, |fill, key| fill.unlock_key(key, now_ms())))
}

/// The logins of a website (all for a null domain) as JSON (id, title, username), or null while locked.
#[no_mangle]
pub extern "system" fn Java_com_trexolab_notiq_vault_autofill_Core_logins<'a>(mut env: JNIEnv<'a>, _class: JClass<'a>, web_domain: JString<'a>) -> jstring {
    guard(std::ptr::null_mut(), move || {
        let domain = if web_domain.is_null() { None } else { Some(text(&mut env, &web_domain)?) };
        let logins = match domain {
            Some(domain) => session().as_ref()?.logins_for(&domain).ok()?,
            None => session().as_ref()?.logins().ok()?,
        };
        give(&mut env, &serde_json::to_string(&logins).ok()?)
    })
}

/// A login's "username" or "password" as UTF-8, or null.
#[no_mangle]
pub extern "system" fn Java_com_trexolab_notiq_vault_autofill_Core_value<'a>(mut env: JNIEnv<'a>, _class: JClass<'a>, id: JString<'a>, field: JString<'a>) -> jbyteArray {
    guard(std::ptr::null_mut(), move || {
        let (id, field) = (text(&mut env, &id)?, text(&mut env, &field)?);
        let value = session().as_ref()?.value(&id, &field).ok()?;
        env.byte_array_from_slice(value.as_bytes()).ok().map(|a| a.into_raw())
    })
}

/// Drops the key and the database.
#[no_mangle]
pub extern "system" fn Java_com_trexolab_notiq_vault_autofill_Core_lock<'a>(_env: JNIEnv<'a>, _class: JClass<'a>) {
    guard((), || {
        *session() = None;
        Some(())
    })
}
