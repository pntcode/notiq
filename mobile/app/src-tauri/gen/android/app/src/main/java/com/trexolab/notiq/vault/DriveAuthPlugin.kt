package com.trexolab.notiq.vault

import android.accounts.Account
import android.accounts.AccountManager
import com.google.android.gms.common.AccountPicker
import android.app.Activity
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import app.tauri.annotation.ActivityCallback
import app.tauri.annotation.Command
import app.tauri.annotation.InvokeArg
import app.tauri.annotation.TauriPlugin
import app.tauri.plugin.Invoke
import app.tauri.plugin.JSObject
import app.tauri.plugin.Plugin
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope

/**
 * Asks Android for a short-lived token for the app's hidden Drive folder, and for nothing else.
 *
 * Only the app's Rust code calls this (the web view has no permission for the plugin). The token is handed back and
 * not kept: nothing here stores it, logs it or sends a request with it. The same goes for the chosen account's name.
 */
@InvokeArg
class AuthorizeArgs {
  var account: String? = null
  /** The app asks by itself: never put Google's screen up. */
  var silent: Boolean = false
}

@TauriPlugin
class DriveAuthPlugin(private val activity: Activity) : Plugin(activity) {
  /**
   * "Sign in with Google": the sheet with each account's photo. It always asks, so another account can be picked after
   * disconnecting. Only the account's name is read from the answer; the ID token in it is dropped.
   *
   * It needs the Cloud project's web client id (`google_web_client_id`). Without one, or when the sheet can't be
   * shown, the plain account picker is used.
   */
  @Command
  fun chooseAccount(invoke: Invoke) {
    val clientId = activity.getString(R.string.google_web_client_id)
    if (clientId.isEmpty()) return pickAccount(invoke)
    val option = GetGoogleIdOption.Builder()
      .setServerClientId(clientId)
      .setFilterByAuthorizedAccounts(false)
      .setAutoSelectEnabled(false)
      .build()
    CredentialManager.create(activity).getCredentialAsync(
      activity,
      GetCredentialRequest.Builder().addCredentialOption(option).build(),
      null,
      ContextCompat.getMainExecutor(activity),
      object : CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
        override fun onResult(result: GetCredentialResponse) {
          val name = try {
            GoogleIdTokenCredential.createFrom(result.credential.data).id
          } catch (e: Exception) {
            return pickAccount(invoke)
          }
          invoke.resolve(JSObject().apply { put("account", name) })
        }

        override fun onError(e: GetCredentialException) {
          // Closed by the person: chosen nothing. Anything else: the picker.
          if (e is GetCredentialCancellationException) invoke.resolve(JSObject().apply { put("account", "") })
          else pickAccount(invoke)
        }
      },
    )
  }

  private fun pickAccount(invoke: Invoke) {
    val options = AccountPicker.AccountChooserOptions.Builder()
      .setAllowableAccountsTypes(listOf(GOOGLE))
      .setAlwaysShowAccountPicker(true)
      .build()
    val intent = AccountPicker.newChooseAccountIntent(options)
    startActivityForResult(invoke, intent, "chosen")
  }

  @ActivityCallback
  fun chosen(invoke: Invoke, result: ActivityResult) {
    val name = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
    // No name: the list was closed without choosing.
    invoke.resolve(JSObject().apply { put("account", if (result.resultCode == Activity.RESULT_OK) name ?: "" else "") })
  }

  @Command
  fun authorize(invoke: Invoke) {
    val args = invoke.parseArgs(AuthorizeArgs::class.java)
    val account = args.account
    val builder = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_APP_DATA)))
    if (!account.isNullOrEmpty()) builder.setAccount(Account(account, GOOGLE))
    val request = builder.build()
    Identity.getAuthorizationClient(activity).authorize(request)
      .addOnSuccessListener { result ->
        val consent = result.pendingIntent
        if (result.hasResolution() && args.silent) {
          invoke.reject("authorization was not given")
        } else if (result.hasResolution() && consent != null) {
          startIntentSenderForResult(invoke, IntentSenderRequest.Builder(consent.intentSender).build(), "consented")
        } else {
          answer(invoke, result)
        }
      }
      .addOnFailureListener { e -> invoke.reject("authorization failed ${(e as? ApiException)?.statusCode ?: ""}") }
  }

  @ActivityCallback
  fun consented(invoke: Invoke, result: ActivityResult) {
    try {
      answer(invoke, Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(result.data))
    } catch (e: ApiException) {
      invoke.reject("authorization was not given ${e.statusCode}")
    }
  }

  private fun answer(invoke: Invoke, result: AuthorizationResult) {
    val token = result.accessToken
    if (token == null) {
      invoke.reject("no access token")
    } else {
      invoke.resolve(JSObject().apply { put("token", token) })
    }
  }

  private companion object {
    const val GOOGLE = "com.google"
    const val DRIVE_APP_DATA = "https://www.googleapis.com/auth/drive.appdata"
  }
}
