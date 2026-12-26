package com.trexolab.notiq.vault.autofill

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.FragmentActivity
import com.trexolab.notiq.vault.R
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
    /** The fingerprint unlock's stored data (iv, key), when it is on. */
    private var finger: Pair<String, String>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        // Nothing of another app may sit over the unlock screen or the list.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) window.setHideOverlayWindows(true)
        sheet()

        val info = try {
            Core.start(dataDir.absolutePath)?.let(::JSONObject)
        } catch (e: Throwable) {
            null
        }
        if (info == null) return message("Notiq couldn't be opened here.")
        if (!info.getBoolean("hasCopy")) return message("Open Notiq and get your vault onto this phone first.")
        if (!info.isNull("iv")) finger = info.getString("iv") to info.getString("data")
        passwordScreen(info.optLong("waitS"))
        if (savedInstanceState == null) fingerprint()
    }

    /** A sheet at the bottom, over the app being filled. A tap above it closes it. */
    private fun sheet() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val top = dp(20).toFloat()
            background = GradientDrawable().apply {
                setColor(color(R.color.notiq_surface))
                cornerRadii = floatArrayOf(top, top, top, top, 0f, 0f, 0f, 0f)
            }
            isClickable = true
            filterTouchesWhenObscured = true
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        val behind = FrameLayout(this).apply {
            setBackgroundColor(color(R.color.notiq_scrim))
            filterTouchesWhenObscured = true
            setOnClickListener { finish() }
            addView(screen, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        }
        // The sheet stays above the keyboard and the system's bars.
        ViewCompat.setOnApplyWindowInsetsListener(behind) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            view.setPadding(bars.left, bars.top, bars.right, keyboard)
            screen.setPadding(dp(20), dp(20), dp(20), dp(16) + if (keyboard > 0) 0 else bars.bottom)
            insets
        }
        setContentView(behind)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun color(id: Int) = ContextCompat.getColor(this, id)

    private fun spaced(top: Int, height: Int = LinearLayout.LayoutParams.WRAP_CONTENT) =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height).apply { topMargin = dp(top) }

    private fun text(value: String, size: Float = 14f, muted: Boolean = true) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color(if (muted) R.color.notiq_muted else R.color.notiq_text))
    }

    private fun input(hint: String, type: Int) = EditText(this).apply {
        this.hint = hint
        inputType = type
        setTextColor(color(R.color.notiq_text))
        setHintTextColor(color(R.color.notiq_muted))
        setPadding(dp(14), 0, dp(14), 0)
        background = GradientDrawable().apply {
            setColor(color(R.color.notiq_bg))
            setStroke(dp(1), color(R.color.notiq_line))
            cornerRadius = dp(12).toFloat()
        }
    }

    /** Leaving the screen locks. (The fingerprint prompt doesn't leave it.) */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            Core.lock()
            finish()
        }
    }

    private fun header(title: String = "Unlock Notiq") {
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
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(ImageView(this).apply { setImageResource(R.mipmap.ic_launcher) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        bar.addView(
            text(title, 19f, muted = false).apply { typeface = Typeface.DEFAULT_BOLD },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(12) },
        )
        bar.addView(text("\u2715", 18f).apply {
            gravity = Gravity.CENTER
            contentDescription = "Close"
            filterTouchesWhenObscured = true
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        screen.addView(bar)
        screen.addView(text(about), spaced(10))
    }

    /** The website to match: named by a trusted browser, on an https page. */
    private fun site() = intent.getStringExtra(DOMAIN)?.takeIf { intent.getBooleanExtra(HTTPS, false) }

    private fun message(text: String) {
        header()
        screen.addView(text(text, 16f, muted = false), spaced(16))
    }

    private enum class Look { FILLED, TONAL, TEXT }

    private fun button(label: String, look: Look = Look.FILLED, onTap: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        stateListAnimator = null
        setTextColor(color(when (look) { Look.FILLED -> R.color.notiq_accent_text; Look.TONAL -> R.color.notiq_text; Look.TEXT -> R.color.notiq_accent }))
        background = GradientDrawable().apply {
            setColor(when (look) { Look.FILLED -> color(R.color.notiq_accent); Look.TONAL -> color(R.color.notiq_accent_soft); Look.TEXT -> 0 })
            cornerRadius = dp(26).toFloat()
        }
        filterTouchesWhenObscured = true
        setOnClickListener { onTap() }
        screen.addView(this, spaced(12, dp(52)))
    }

    private fun passwordScreen(waitS: Long) {
        header()
        val field = input("Master password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val note = text(if (waitS > 0) "Wait $waitS seconds, then try again." else "")
        if (finger != null) button("Use fingerprint") { if (!busy) fingerprint() }
        screen.addView(field, spaced(12, dp(52)))
        button("Unlock and continue", if (finger == null) Look.FILLED else Look.TONAL) {
            val typed = field.text
            if (busy || typed.isEmpty()) return@button
            val encoded = Charsets.UTF_8.encode(CharBuffer.wrap(typed))
            val password = ByteArray(encoded.remaining()).also { encoded.get(it) }
            if (encoded.hasArray()) encoded.array().fill(0)
            typed.clear()
            note.text = "Unlocking…"
            open(password, note) { Core.unlockPassword(it) }
        }
        screen.addView(note, spaced(8))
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

    private fun fingerprint() {
        val (iv, data) = finger ?: return
        val strong = BiometricManager.Authenticators.BIOMETRIC_STRONG
        // A key that no longer works is left for the app to clear: this screen changes nothing.
        val cipher = VaultKeyStore.openCipher(iv) ?: return
        val note = text("")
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
        header("Choose a login")
        if (site != null) {
            if (all.isEmpty()) screen.addView(text("No login is saved for this website.", muted = false), spaced(12))
            button("Search all logins", Look.TEXT) { list(everything = true) }
            if (all.isEmpty()) return
        } else {
            if (site() != null) screen.addView(text("All logins. Choose one only if it belongs to this website."), spaced(12))
            if (all.isEmpty()) return screen.addView(text("There are no logins in this vault.", muted = false), spaced(12))
        }
        val shown = ArrayList(all)
        val adapter = object : ArrayAdapter<Login>(this, 0, shown) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View = loginRow(shown[position])
        }
        val search = input("Search", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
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
        screen.addView(search, spaced(12, dp(48)))
        // As tall as its rows, up to a part of the screen: the app behind stays in sight.
        val height = minOf(dp(64) * all.size, resources.displayMetrics.heightPixels * 2 / 5)
        screen.addView(ListView(this).apply {
            this.adapter = adapter
            filterTouchesWhenObscured = true
            setOnItemClickListener { _, _, at, _ -> chosen(shown[at]) }
        }, spaced(8, height))
    }

    private fun loginRow(login: Login) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(64)
        addView(text(login.title.take(1).uppercase(), 16f, muted = false).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(color(R.color.notiq_accent_soft))
                cornerRadius = dp(12).toFloat()
            }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        val words = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        words.addView(text(login.title, 16f, muted = false))
        if (login.username.isNotEmpty()) words.addView(text(login.username, 13f))
        addView(words, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(14) })
    }

    private fun chosen(login: Login) {
        val unknown = idExtra(UNKNOWN)
        if (unknown == null) {
            fill(listOfNotNull(idExtra(USERNAME)?.to("username"), idExtra(PASSWORD)?.to("password")), login)
            return
        }
        // The app doesn't say what this box is for.
        header()
        screen.addView(text("$login\n\nWhat goes in this box?", 16f, muted = false), spaced(16))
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
