package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Test

class CopyNameTest {
    @Test fun namesAreTheLastPathPartOnePerLine() {
        assertEquals("a.txt\nMy Folder", copyNamesText(listOf("/sdcard/x/a.txt", "/sdcard/My Folder/")))
    }
}
