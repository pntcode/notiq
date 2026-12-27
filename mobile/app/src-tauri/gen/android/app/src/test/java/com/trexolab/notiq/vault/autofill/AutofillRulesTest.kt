package com.trexolab.notiq.vault.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillRulesTest {
    private val chrome = "F0FD6C5B410F25CB25C3B53346C8972FAE30F8EE7411DF910480AD6B2D60DB83"

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02X".format(it) }

    @Test
    fun aBrowserNeedsBothItsNameAndItsCertificate() {
        assertTrue(isTrustedBrowser("com.android.chrome") { _, certificate -> hex(certificate) == chrome })
        assertFalse(isTrustedBrowser("com.android.chrome") { _, _ -> false })
        assertFalse(isTrustedBrowser("com.evil.browser") { _, _ -> true })
    }

    private fun box(id: String, kind: Kind, domain: String?, focused: Boolean = false, scheme: String? = "https") =
        Box(id, kind, focused, false, domain, scheme)

    @Test
    fun aFrameFromAnotherSiteIsNotFilled() {
        val page = listOf(
            box("user", Kind.USERNAME, "shop.example"),
            box("frame-pass", Kind.PASSWORD, "ads.evil", focused = true),
        )
        val inFrame = pickBoxes(page)!!
        assertEquals("ads.evil", inFrame.domain)
        assertEquals("frame-pass", inFrame.password)
        assertNull(inFrame.username)
    }

    @Test
    fun anHttpFrameOfTheSameSiteIsKeptApart() {
        val picked = pickBoxes(listOf(
            box("user", Kind.USERNAME, "a.example", focused = true),
            box("pass", Kind.PASSWORD, "a.example", scheme = "http"),
        ))!!
        assertEquals("https", picked.scheme)
        assertNull(picked.password)
    }

    @Test
    fun theTextBoxBeforeThePasswordIsTheUsername() {
        val picked = pickBoxes(listOf(box("first", Kind.TEXT, null), box("pass", Kind.PASSWORD, null)))!!
        assertEquals("first", picked.username)
        assertNull(pickBoxes(listOf(box("search", Kind.TEXT, null, focused = true))))
    }
}
