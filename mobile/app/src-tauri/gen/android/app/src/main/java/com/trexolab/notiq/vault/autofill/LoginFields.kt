package com.trexolab.notiq.vault.autofill

import android.app.assist.AssistStructure
import android.os.Build
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import androidx.annotation.RequiresApi

/**
 * The username and password boxes on the screen being filled, all of one website (`domain` and `scheme`, null when
 * the app names none). `unknown` is the focused box of an app that says nothing about its boxes (Flutter apps): only
 * the person knows which of the two goes in it.
 */
internal class LoginFields<T>(val username: T?, val password: T?, val unknown: T?, val domain: String?, val scheme: String?)

/** One text box as the screen describes it. */
internal class Box<T>(val id: T, val kind: Kind, val focused: Boolean, val saysNothing: Boolean, val domain: String? = null, val scheme: String? = null)

private const val MAX_NODES = 2000
private const val MAX_DEPTH = 60

/** Only the boxes of the focused box's website are filled: a frame from another site on the page gets nothing. */
internal fun <T> pickBoxes(boxes: List<Box<T>>): LoginFields<T>? {
    val focus = boxes.firstOrNull { it.focused } ?: boxes.firstOrNull { it.kind != Kind.TEXT } ?: return null
    var username: T? = null
    var password: T? = null
    // The last plain text box before the password is taken as the username when nothing says which it is.
    var textBefore: T? = null
    for (box in boxes) {
        if (box.domain != focus.domain || box.scheme != focus.scheme) continue
        when (box.kind) {
            Kind.PASSWORD -> if (password == null) {
                password = box.id
                if (username == null) username = textBefore
            }
            Kind.USERNAME -> if (username == null) username = box.id
            Kind.TEXT -> textBefore = box.id
        }
    }
    val unknown = if (username == null && password == null && focus.focused && focus.saysNothing) focus.id else null
    if (username == null && password == null && unknown == null) return null
    return LoginFields(username, password, unknown, focus.domain, focus.scheme)
}

@RequiresApi(Build.VERSION_CODES.O)
internal fun findLoginFields(structure: AssistStructure): LoginFields<AutofillId>? {
    val boxes = ArrayList<Box<AutofillId>>()
    var seen = 0

    // Another app made this tree: its size and depth are limited. A box belongs to the nearest website named above it.
    fun walk(node: AssistStructure.ViewNode, depth: Int, domain: String?, scheme: String?) {
        if (++seen > MAX_NODES || depth > MAX_DEPTH) return
        val own = node.webDomain?.takeIf { it.isNotEmpty() }
        val here = own ?: domain
        val how = if (own == null) scheme else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) node.webScheme else null
        val id = node.autofillId
        if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT) {
            boxes.add(Box(id, kindOf(node), node.isFocused, saysNothing(node), here, how))
        }
        for (i in 0 until node.childCount) walk(node.getChildAt(i), depth + 1, here, how)
    }
    for (i in 0 until structure.windowNodeCount) walk(structure.getWindowNodeAt(i).rootViewNode, 0, null, null)

    return pickBoxes(boxes)
}

// A real Android text box always has an input type, and a web page's box has its HTML: a search or chat box is not
// taken for one of these.
@RequiresApi(Build.VERSION_CODES.O)
private fun saysNothing(node: AssistStructure.ViewNode) =
    node.inputType == 0 && node.htmlInfo == null && node.autofillHints.isNullOrEmpty() && node.hint == null

internal enum class Kind { USERNAME, PASSWORD, TEXT }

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
