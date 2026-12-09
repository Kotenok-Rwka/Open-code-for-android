package com.pocketcode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SecretsTest {
    @Test
    fun masksKnownTokenShapes() {
        assertEquals("ключ *** тут", Secrets.mask("ключ sk-abc123def456ghi789jkl тут"))
        assertEquals("***", Secrets.mask("ghp_abcdefghijklmnopqrstuvwx"))
    }

    @Test
    fun masksWholeQuotedValue() {
        val out = Secrets.mask("""password: "hunter2 secret"""")
        assertFalse("хвост секрета не должен оставаться", out.contains("secret"))
        assertEquals("password: ***", out)
    }

    @Test
    fun keepsPlainText() {
        assertEquals("обычный текст", Secrets.mask("обычный текст"))
    }
}
