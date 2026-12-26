package com.trexolab.notiq.vault.autofill

/**
 * The browsers whose word about "which website is this" is taken: package name and SHA-256 of the signing certificate,
 * both. From Google's list, https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json (release builds only).
 * Any other app can claim to show any website, so its claim is ignored.
 */
private val BROWSERS = mapOf(
    "com.android.chrome" to "F0:FD:6C:5B:41:0F:25:CB:25:C3:B5:33:46:C8:97:2F:AE:30:F8:EE:74:11:DF:91:04:80:AD:6B:2D:60:DB:83",
    "org.mozilla.firefox" to "A7:8B:62:A5:16:5B:44:94:B2:FE:AD:9E:76:A2:80:D2:2D:93:7F:EE:62:51:AE:CE:59:94:46:B2:EA:31:9B:04",
    "com.brave.browser" to "9C:2D:B7:05:13:51:5F:DB:FB:BC:58:5B:3E:DF:3D:71:23:D4:DC:67:C9:4F:FD:30:63:61:C1:D7:9B:BF:18:AC",
    "com.microsoft.emmx" to "01:E1:99:97:10:A8:2C:27:49:B4:D5:0C:44:5D:C8:5D:67:0B:61:36:08:9D:0A:76:6A:73:82:7C:82:A1:EA:C9",
)

/** `signedWith` asks Android whether the installed app carries that certificate. */
internal fun isTrustedBrowser(app: String, signedWith: (String, ByteArray) -> Boolean): Boolean {
    val certificate = BROWSERS[app] ?: return false
    return signedWith(app, certificate.split(':').map { it.toInt(16).toByte() }.toByteArray())
}
