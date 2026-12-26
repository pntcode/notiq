package com.trexolab.notiq.vault.autofill

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.annotation.RequiresApi
import com.trexolab.notiq.vault.BuildConfig

/**
 * Step 0 test screen: shows that the Rust core answers here and fills made-up text. No unlock and no vault data yet,
 * so it does that in a debug build only.
 */
@RequiresApi(Build.VERSION_CODES.O)
class AutofillActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (!BuildConfig.DEBUG) return finish()

        val core = try {
            if (Core.hasCopy(dataDir.absolutePath)) "Rust core: chal raha hai, vault copy mili"
            else "Rust core: chal raha hai, vault copy nahi hai"
        } catch (e: Throwable) {
            "Rust core load nahi hua (" + e.javaClass.simpleName + ")"
        }
        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            filterTouchesWhenObscured = true
        }
        screen.addView(TextView(this).apply { text = core + "\n\nApp: " + intent.getStringExtra(APP) })
        fun button(label: String, onTap: () -> Unit) = screen.addView(Button(this).apply {
            text = label
            filterTouchesWhenObscured = true
            setOnClickListener { onTap() }
        })
        val unknown = idExtra(UNKNOWN)
        if (unknown == null) {
            button("Test text bharo") { fill(listOfNotNull(idExtra(USERNAME)?.to(TEST_USER), idExtra(PASSWORD)?.to(TEST_PASSWORD))) }
        } else {
            // The app doesn't say what this box is for.
            button("Test username bharo") { fill(listOf(unknown to TEST_USER)) }
            button("Test password bharo") { fill(listOf(unknown to TEST_PASSWORD)) }
        }
        setContentView(screen)
    }

    private fun fill(values: List<Pair<AutofillId, String>>) {
        val row = RemoteViews(packageName, android.R.layout.simple_list_item_1)
        row.setTextViewText(android.R.id.text1, "Notiq test")
        @Suppress("DEPRECATION")
        val dataset = Dataset.Builder(row).apply {
            values.forEach { (id, value) -> setValue(id, AutofillValue.forText(value)) }
        }.build()
        setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset))
        finish()
    }

    @Suppress("DEPRECATION")
    private fun idExtra(name: String): AutofillId? = intent.getParcelableExtra(name)

    companion object {
        const val APP = "notiq.app"
        const val USERNAME = "notiq.username"
        const val PASSWORD = "notiq.password"
        const val UNKNOWN = "notiq.unknown"
        private const val TEST_USER = "notiq-test-user"
        private const val TEST_PASSWORD = "notiq-test-password"
    }
}
