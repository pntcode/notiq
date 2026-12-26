package com.trexolab.notiq.vault.autofill

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Base64
import android.view.View
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.trexolab.notiq.vault.VaultKeyStore
import org.json.JSONArray
import org.json.JSONObject
import java.nio.CharBuffer
import kotlin.concurrent.thread

/**
 * Unlock, pick a login, fill. Nothing is chosen for the person: they tap one, from the logins saved for the website (in
 * a trusted browser on an https page) or, on asking, from all of them. The vault is
 * open only while this screen is in front, and nothing here logs or keeps what passes through.
 */
@RequiresApi(Build.VERSION_CODES.O)
class AutofillActivity : FragmentActivity() {
    private class Login(val id: String, val title: String, val username: String) {
        override fun toString() = if (username.isEmpty()) title else "$title\n$username"
    }

    private lateinit var screen: LinearLayout
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // Nothing of another app may sit over the unlock screen or the list.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window.setHideOverlayWindows(true)
        screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            fitsSystemWindows = true
            filterTouchesWhenObscured = true
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        setContentView(screen)

        val info = try {
            Core.start(dataDir.absolutePath)?.let(::JSONObject)
        } catch (e: Throwable) {
            null
        }
        if (info == null) return message("Notiq couldn't be opened here.")
        if (!info.getBoolean("hasCopy")) return message("Open Notiq and get your vault onto this phone first.")
        passwordScreen(info.optLong("waitS"))
        if (savedInstanceState == null && !info.isNull("iv")) fingerprint(info.getString("iv"), info.getString("data"))
    }

    /** Leaving the screen locks. (The fingerprint prompt doesn't leave it.) */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            Core.lock()
            finish()
        }
    }

    private fun header() {
        screen.removeAllViews()
        // Which app is asking: the name it shows can be anything, so the package is shown with it.
        val asking = intent.getStringExtra(APP).orEmpty()
        val name = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(asking, 0)).toString()
        } catch (e: Exception) {
            ""
        }
        val domain = intent.getStringExtra(DOMAIN)
        val about = when {
            site() != null -> "Website: ${site()}\nin $name"
            domain != null -> "Website: $domain\nin $name\n\nThis page isn't https, so Notiq doesn't match it. Choose a login only if you are sure."
            intent.getBooleanExtra(BROWSER, false) -> "Filling into: $name\n\nThe browser didn't say which website this is. Choose a login only if it is the right one."
            else -> "Filling into: $name\n$asking\n\nNotiq doesn't check this app or any website it shows. Choose a login only if it is the right one."
        }
        screen.addView(TextView(this).apply { text = about })
    }

    /** The website to match: named by a trusted browser, on an https page. */
    private fun site() = intent.getStringExtra(DOMAIN)?.takeIf { intent.getBooleanExtra(HTTPS, false) }

    private fun message(text: String) {
        header()
        screen.addView(TextView(this).apply { this.text = "\n$text" })
    }

    private fun button(label: String, onTap: () -> Unit) = Button(this).apply {
        text = label
        filterTouchesWhenObscured = true
        setOnClickListener { onTap() }
        screen.addView(this)
    }

    private fun passwordScreen(waitS: Long) {
        header()
        val field = EditText(this).apply {
            hint = "Master password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val note = TextView(this).apply { if (waitS > 0) text = "Wait $waitS seconds, then try again." }
        screen.addView(field)
        button("Unlock") {
            val typed = field.text
            if (busy || typed.isEmpty()) return@button
            val encoded = Charsets.UTF_8.encode(CharBuffer.wrap(typed))
            val password = ByteArray(encoded.remaining()).also { encoded.get(it) }
            if (encoded.hasArray()) encoded.array().fill(0)
            typed.clear()
            note.text = "Unlocking…"
            open(password, note) { Core.unlockPassword(it) }
        }
        screen.addView(note)
    }

    /** Off the main thread: the password check is slow on purpose. The secret is wiped afterwards. */
    private fun open(secret: ByteArray, note: TextView, unlock: (ByteArray) -> String?) {
        busy = true
        thread {
            val result = try {
                unlock(secret)
            } catch (e: Throwable) {
                null
            } finally {
                secret.fill(0)
            }
            runOnUiThread {
                busy = false
                if (isFinishing) {
                    Core.lock()
                    return@runOnUiThread
                }
                when {
                    result == "" -> list()
                    result == "wrong" -> note.text = "Wrong password."
                    result?.startsWith("wait:") == true -> note.text = "Wait ${result.substring(5)} seconds, then try again."
                    else -> note.text = "Couldn't unlock. Open Notiq and try there."
                }
            }
        }
    }

    private fun fingerprint(iv: String, data: String) {
        val strong = BiometricManager.Authenticators.BIOMETRIC_STRONG
        // A key that no longer works is left for the app to clear: this screen changes nothing.
        val cipher = VaultKeyStore.openCipher(iv) ?: return
        val note = TextView(this)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val key = try {
                    result.cryptoObject!!.cipher!!.doFinal(Base64.decode(data, Base64.NO_WRAP))
                } catch (e: Exception) {
                    return
                }
                screen.addView(note)
                open(key, note) { Core.unlockKey(it) }
            }
        }
        val prompt = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Notiq")
            .setNegativeButtonText("Use master password")
            .setAllowedAuthenticators(strong)
            .setConfirmationRequired(false)
            .build()
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback).authenticate(prompt, BiometricPrompt.CryptoObject(cipher))
    }

    private fun list(everything: Boolean = false) {
        val site = site().takeUnless { everything }
        val json = Core.logins(site) ?: return message("Couldn't read the vault.")
        val rows = JSONArray(json)
        val all = (0 until rows.length()).map { rows.getJSONObject(it).let { r -> Login(r.getString("id"), r.getString("title"), r.getString("username")) } }
        header()
        if (site != null) {
            if (all.isEmpty()) screen.addView(TextView(this).apply { text = "\nNo login is saved for this website." })
            button("Show all logins") { list(everything = true) }
            if (all.isEmpty()) return
        } else {
            if (site() != null) screen.addView(TextView(this).apply { text = "\nAll logins. Choose one only if it belongs to this website." })
            if (all.isEmpty()) return screen.addView(TextView(this).apply { text = "\nThere are no logins in this vault." })
        }
        val shown = ArrayList(all)
        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, shown)
        val search = EditText(this).apply {
            hint = "Search"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val wanted = s.toString().trim()
                shown.clear()
                shown.addAll(all.filter { it.title.contains(wanted, true) || it.username.contains(wanted, true) })
                adapter.notifyDataSetChanged()
            }
        })
        screen.addView(search)
        screen.addView(ListView(this).apply {
            this.adapter = adapter
            filterTouchesWhenObscured = true
            setOnItemClickListener { _, _, at, _ -> chosen(shown[at]) }
        })
    }

    private fun chosen(login: Login) {
        val unknown = idExtra(UNKNOWN)
        if (unknown == null) {
            fill(listOfNotNull(idExtra(USERNAME)?.to("username"), idExtra(PASSWORD)?.to("password")), login)
            return
        }
        // The app doesn't say what this box is for.
        header()
        screen.addView(TextView(this).apply { text = "\n$login\n\nWhat goes in this box?" })
        button("Fill username") { fill(listOf(unknown to "username"), login) }
        button("Fill password") { fill(listOf(unknown to "password"), login) }
    }

    private fun fill(boxes: List<Pair<AutofillId, String>>, login: Login) {
        val row = RemoteViews(packageName, android.R.layout.simple_list_item_1)
        row.setTextViewText(android.R.id.text1, "Notiq")
        var filled = 0
        @Suppress("DEPRECATION")
        val dataset = Dataset.Builder(row)
        for ((id, field) in boxes) {
            val bytes = Core.value(login.id, field) ?: continue
            if (bytes.isNotEmpty()) {
                @Suppress("DEPRECATION")
                dataset.setValue(id, AutofillValue.forText(String(bytes, Charsets.UTF_8)))
                filled++
            }
            bytes.fill(0)
        }
        if (filled > 0) setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset.build()))
        Core.lock()
        finish()
    }

    @Suppress("DEPRECATION")
    private fun idExtra(name: String): AutofillId? = intent.getParcelableExtra(name)

    companion object {
        const val APP = "notiq.app"
        const val USERNAME = "notiq.username"
        const val PASSWORD = "notiq.password"
        const val UNKNOWN = "notiq.unknown"
        const val BROWSER = "notiq.browser"
        const val DOMAIN = "notiq.domain"
        const val HTTPS = "notiq.https"
    }
}
