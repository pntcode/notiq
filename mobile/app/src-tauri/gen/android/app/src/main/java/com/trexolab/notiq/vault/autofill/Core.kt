package com.trexolab.notiq.vault.autofill

/** The Rust core, called directly: the app's web view and Tauri need not be running (src-tauri/src/autofill.rs). */
object Core {
    init {
        System.loadLibrary("notiq_vault_lib")
    }

    /** Starts over, locked. JSON: hasCopy, waitS, and iv/data when fingerprint unlock is set up. */
    external fun start(dataDir: String): String?

    /** "" when it opened, else "wrong", "wait:<seconds>", "nocopy", "nofinger" or "failed". */
    external fun unlockPassword(password: ByteArray): String?

    external fun unlockKey(key: ByteArray): String?

    /** JSON list of id, title, username: those of the website, or all for null. Null while locked. */
    external fun logins(webDomain: String?): String?

    /** "username" or "password" of a login, as UTF-8. */
    external fun value(id: String, field: String): ByteArray?

    external fun lock()
}
