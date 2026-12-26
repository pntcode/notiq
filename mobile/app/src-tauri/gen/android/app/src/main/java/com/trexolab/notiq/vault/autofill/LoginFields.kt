package com.trexolab.notiq.vault.autofill

import android.app.assist.AssistStructure
import android.os.Build
import android.text.InputType
import android.util.Log
import android.view.View
import android.view.autofill.AutofillId
import androidx.annotation.RequiresApi
import com.trexolab.notiq.vault.BuildConfig

/**
 * The username and password boxes on the screen being filled. `unknown` is the focused box of an app that says nothing
 * about its boxes (Flutter apps): only the person knows which of the two goes in it.
 */
class LoginFields(val username: AutofillId?, val password: AutofillId?, val unknown: AutofillId? = null)

private const val MAX_NODES = 2000
private const val MAX_DEPTH = 60

@RequiresApi(Build.VERSION_CODES.O)
fun findLoginFields(structure: AssistStructure): LoginFields? {
    var username: AutofillId? = null
    var password: AutofillId? = null
    // The last plain text box before the password is taken as the username when nothing says which it is.
    var textBefore: AutofillId? = null
    var unknown: AutofillId? = null
    var seen = 0

    // Another app made this tree: its size and depth are limited.
    fun walk(node: AssistStructure.ViewNode, depth: Int) {
        if (++seen > MAX_NODES || depth > MAX_DEPTH) return
        val id = node.autofillId
        // Debug builds only, to see why a form wasn't recognised: what a box says about itself, never what is in it.
        if (BuildConfig.DEBUG && id != null && node.autofillType != View.AUTOFILL_TYPE_NONE) {
            Log.d("NotiqFill", "box type=${node.autofillType} input=${node.inputType} hints=${node.autofillHints?.toList()} hint=${node.hint} name=${node.idEntry} class=${node.className}")
        }
        if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT) {
            if (node.isFocused && saysNothing(node)) unknown = id
            when (kindOf(node)) {
                Kind.PASSWORD -> if (password == null) {
                    password = id
                    if (username == null) username = textBefore
                }
                Kind.USERNAME -> if (username == null) username = id
                Kind.TEXT -> textBefore = id
            }
        }
        for (i in 0 until node.childCount) walk(node.getChildAt(i), depth + 1)
    }
    for (i in 0 until structure.windowNodeCount) walk(structure.getWindowNodeAt(i).rootViewNode, 0)

    return when {
        username != null || password != null -> LoginFields(username, password)
        unknown != null -> LoginFields(null, null, unknown)
        else -> null
    }
}

// A real Android text box always has an input type, and a web page's box has its HTML: a search or chat box is not
// taken for one of these.
@RequiresApi(Build.VERSION_CODES.O)
private fun saysNothing(node: AssistStructure.ViewNode) =
    node.inputType == 0 && node.htmlInfo == null && node.autofillHints.isNullOrEmpty() && node.hint == null

private enum class Kind { USERNAME, PASSWORD, TEXT }

private val USERNAME_WORDS = listOf("email", "e-mail", "username", "user name")

@RequiresApi(Build.VERSION_CODES.O)
private fun kindOf(node: AssistStructure.ViewNode): Kind {
    val hints = node.autofillHints?.map { it.lowercase() }.orEmpty()
    val html = node.htmlInfo?.attributes?.associate { it.first.lowercase() to it.second.lowercase() }.orEmpty()
    val type = node.inputType
    val variation = type and InputType.TYPE_MASK_VARIATION
    val kind = type and InputType.TYPE_MASK_CLASS
    val secret = (kind == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
        || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        || (kind == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    // Flutter apps often give no input type and no autofill hint: only the placeholder or the view's name says.
    val label = listOfNotNull(node.hint, node.idEntry, html["name"], html["id"]).joinToString(" ").lowercase()
    if (secret || html["type"] == "password" || hints.any { it.contains("password") }
        || label.contains("password") || label.contains("passcode")) return Kind.PASSWORD
    val named = html["autocomplete"] == "username" || html["type"] == "email"
        || USERNAME_WORDS.any { label.contains(it) }
        || hints.any { it.contains("username") || it.contains("email") }
        || (kind == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS))
    return if (named) Kind.USERNAME else Kind.TEXT
}
