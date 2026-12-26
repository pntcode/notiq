package com.trexolab.notiq.vault

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import app.tauri.annotation.Command
import app.tauri.annotation.InvokeArg
import app.tauri.annotation.TauriPlugin
import app.tauri.plugin.Channel
import app.tauri.plugin.Invoke
import app.tauri.plugin.JSObject
import app.tauri.plugin.Plugin

@InvokeArg
class WatchArgs {
  lateinit var onBackground: Channel
}

@InvokeArg
class BarsArgs {
  var light: Boolean = true
}

/** What only Android knows: the app leaving the screen, the room the system's bars take, and the bars' icon colour. */
@TauriPlugin
class DevicePlugin(private val activity: Activity) : Plugin(activity) {
  private var background: Channel? = null

  @Command
  fun watch(invoke: Invoke) {
    background = invoke.parseArgs(WatchArgs::class.java).onBackground
    invoke.resolve()
  }

  // Not visible any more: another app, the home screen, or the screen switched off. (A dialog over the app, such as
  // the fingerprint prompt, does not come here.)
  override fun onStop(activity: AppCompatActivity) {
    background?.send(JSObject())
  }

  /** Whether the app is on the screen now (asked after one of its own system screens has covered it). */
  @Command
  fun visible(invoke: Invoke) {
    activity.runOnUiThread {
      val now = (activity as? AppCompatActivity)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == true
      invoke.resolve(JSObject().apply { put("visible", now) })
    }
  }

  /** Whether this build offers autofill on this phone, and whether Notiq is the one chosen. */
  @Command
  fun autofill(invoke: Invoke) {
    val manager = autofillManager()
    invoke.resolve(JSObject().apply {
      put("available", manager != null)
      put("on", manager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.hasEnabledAutofillServices())
    })
  }

  /** Android's own screen for choosing the autofill service: only the person can choose. */
  @Command
  fun autofillSettings(invoke: Invoke) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && autofillManager() != null) {
      try {
        activity.startActivity(Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:${activity.packageName}")))
      } catch (e: ActivityNotFoundException) {
        invoke.reject("failed")
        return
      }
    }
    invoke.resolve()
  }

  private fun autofillManager(): AutofillManager? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !activity.resources.getBoolean(R.bool.autofill_ready)) return null
    return activity.getSystemService(AutofillManager::class.java)?.takeIf { it.isAutofillSupported }
  }

  /** The space the status bar, the gesture bar, a notch or the keyboard cover, in the page's own pixels. */
  @Command
  fun insets(invoke: Invoke) {
    activity.runOnUiThread {
      val all = ViewCompat.getRootWindowInsets(activity.window.decorView)
      val bars = all?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
      val keyboard = all?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
      val density = activity.resources.displayMetrics.density
      invoke.resolve(JSObject().apply {
        put("top", ((bars?.top ?: 0) / density).toDouble())
        put("bottom", (maxOf(bars?.bottom ?: 0, keyboard) / density).toDouble())
        put("left", ((bars?.left ?: 0) / density).toDouble())
        put("right", ((bars?.right ?: 0) / density).toDouble())
      })
    }
  }

  /** Dark icons on a light page and the other way round, also when the app's theme differs from the phone's. */
  @Command
  fun bars(invoke: Invoke) {
    val light = invoke.parseArgs(BarsArgs::class.java).light
    activity.runOnUiThread {
      val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
      controller.isAppearanceLightStatusBars = light
      controller.isAppearanceLightNavigationBars = light
      invoke.resolve()
    }
  }
}
