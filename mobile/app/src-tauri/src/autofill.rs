//! What Android's autofill screen calls directly (`autofill/Core.kt`), without the web view or Tauri running.

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, JNI_FALSE};
use jni::JNIEnv;
use notiq_core::session::VaultApp;

#[no_mangle]
pub extern "system" fn Java_com_trexolab_notiq_vault_autofill_Core_hasCopy<'a>(mut env: JNIEnv<'a>, _class: JClass<'a>, data_dir: JString<'a>) -> jboolean {
    // A panic must not cross into Java.
    std::panic::catch_unwind(move || {
        let Ok(dir) = env.get_string(&data_dir) else { return JNI_FALSE };
        VaultApp::new(String::from(dir).into()).has_copy() as jboolean
    })
    .unwrap_or(JNI_FALSE)
}
