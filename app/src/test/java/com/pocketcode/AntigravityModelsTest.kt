package com.pocketcode

import com.pocketcode.ui.AgUnlocker
import com.pocketcode.ui.AntigravityCli
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AntigravityModelsTest {
    @Test
    fun parsesSlugAndName() {
        val out = listOf(
            "Fetching available models...",
            "gemini-3.8-flash-high\tGemini 3.8 Flash (High)",
            "  gemini-3.8-pro-low  \t  Gemini 3.8 Pro (Low)  ",
            "Error: Please sign in to view available models.",
        ).joinToString("\n")
        val models = AntigravityCli.parseModels(out)
        assertEquals(listOf("gemini-3.8-flash-high", "gemini-3.8-pro-low"), models.map { it.id })
        assertEquals(listOf("Gemini 3.8 Flash (High)", "Gemini 3.8 Pro (Low)"), models.map { it.name })
    }

    @Test
    fun skipsLinesWithoutTab() {
        val out = "Fetching available models…\nError: Please sign in to view available models.\n\n"
        assertTrue(AntigravityCli.parseModels(out).isEmpty())
    }

    @Test
    fun keepsFirstOfDuplicates() {
        val out = "a-model\tFirst\na-model\tSecond\nb-model\tOther\n"
        assertEquals(
            listOf(AntigravityCli.Model("a-model", "First"), AntigravityCli.Model("b-model", "Other")),
            AntigravityCli.parseModels(out),
        )
    }

    @Test
    fun emptyOutputHasNoModels() {
        assertTrue(AntigravityCli.parseModels("").isEmpty())
    }

    @Test
    fun findsLoginUrlAndDropsTrailingPunctuation() {
        val out = listOf(
            "Open this URL in your browser:",
            "https://accounts.google.com/o/oauth2/v2/auth?client_id=abc&scope=openid",
            "Then paste the code here:",
        ).joinToString("\n")
        assertEquals(
            "https://accounts.google.com/o/oauth2/v2/auth?client_id=abc&scope=openid",
            AntigravityCli.urlFrom(out),
        )
        assertEquals("https://example.com/a", AntigravityCli.urlFrom("(see https://example.com/a)."))
        assertEquals(null, AntigravityCli.urlFrom("no links here"))
    }

    @Test
    fun explainsRegionAndCpuErrors() {
        assertEquals(AntigravityCli.REGION_HINT, AntigravityCli.regionHint("PERMISSION_DENIED (code 403) reason: UNSUPPORTED_LOCATION"))
        assertEquals(AntigravityCli.REGION_HINT, AntigravityCli.regionHint("Your current account is not eligible ... not currently available in your location"))
        assertEquals(AntigravityCli.REGION_HINT, AntigravityCli.regionHint("User location is not supported for the API use"))
        assertEquals(null, AntigravityCli.regionHint("network timeout"))
        assertTrue(AntigravityCli.immHint("bash: line 240: 31853 Illegal instruction")?.contains("qemu-aarch64") == true)
        assertEquals(null, AntigravityCli.immHint("all good"))
    }

    @Test
    fun regionNoteNamesEveryCheck() {
        val note = AntigravityCli.REGION_NOTE
        assertTrue(note.contains("policies.google.com/terms"))
        assertTrue(note.contains("pay.google.com"))
        assertTrue(note.contains("age-verification"))
        assertTrue(note.contains("IP"))
    }

    @Test
    fun unlockerPatchRenamesIneligibleInPlace() {
        val f = java.io.File.createTempFile("agy-patch", ".bin")
        try {
            val src = ByteArray(1024) { 0x7f } + "xxineligibleyyineligible_tierszz".toByteArray() + byteArrayOf(0, 1, 2)
            f.writeBytes(src)
            assertEquals(AgUnlocker.Result.Patched(2), AgUnlocker.patchFile(f))
            val out = f.readBytes()
            assertEquals(src.size, out.size)
            val text = String(out, Charsets.ISO_8859_1)
            assertTrue(text.contains("xxinexigibleyyinexigible_tierszz"))
            assertTrue(!text.contains("ineligible"))
            assertEquals(AgUnlocker.Result.AlreadyPatched, AgUnlocker.patchFile(f))
            assertEquals(src.size.toLong(), f.length())
        } finally {
            f.delete()
        }
    }

    @Test
    fun unlockerPatchHandlesChunkBoundaryAndMissingSignature() {
        val f = java.io.File.createTempFile("agy-patch-edge", ".bin")
        try {
            val head = ByteArray((1 shl 20) - 5) { 'a'.code.toByte() }
            val data = head + "ineligible".toByteArray() + " tail".toByteArray()
            f.writeBytes(data)
            assertEquals(AgUnlocker.Result.Patched(1), AgUnlocker.patchFile(f))
            assertEquals(data.size.toLong(), f.length())
            val text = String(f.readBytes(), Charsets.ISO_8859_1)
            assertTrue(text.endsWith("inexigible tail"))
            val empty = java.io.File.createTempFile("agy-patch-none", ".bin")
            try {
                empty.writeText("no signature here")
                assertEquals(AgUnlocker.Result.SignatureMissing, AgUnlocker.patchFile(empty))
            } finally {
                empty.delete()
            }
        } finally {
            f.delete()
        }
    }

    @Test
    fun unlockerNoteNamesSourceAndLimits() {
        assertTrue(AgUnlocker.NOTE.contains("github.com/confeden/Antigravity"))
        assertTrue(AgUnlocker.LINK.startsWith("https://github.com/confeden/Antigravity"))
        assertTrue(AgUnlocker.NOTE.contains("inexigible"))
        assertTrue(AgUnlocker.NOTE.contains("VPN"))
    }
}
