package com.trexolab.notiq.vault.autofill

/** The Rust core, called directly: the app's web view and Tauri need not be running (src-tauri/src/autofill.rs). */
object Core {
    init {
        System.loadLibrary("notiq_vault_lib")
    }

    /** Whether the offline vault copy is in `dataDir`. */
    external fun hasCopy(dataDir: String): Boolean
}
