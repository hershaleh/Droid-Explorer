package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionPasswordsTest {
    @Test fun rememberedPerArchiveAndForgotten() {
        val p = SessionPasswords()
        assertNull(p.get("/a.zip"))
        p.put("/a.zip", "secret"); p.put("/b.7z", "other"); p.put("/c.zip", "")
        assertEquals("secret", p.get("/a.zip"))
        assertEquals(2, p.size)
        p.forget("/a.zip")
        assertNull(p.get("/a.zip"))
        assertEquals("other", p.get("/b.7z"))
        p.clear()
        assertEquals(0, p.size)
    }
}
