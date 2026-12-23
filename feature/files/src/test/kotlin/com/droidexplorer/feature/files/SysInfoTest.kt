package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SysInfoTest {
    @Test fun memoryIsReadFromMeminfo() {
        val text = "MemTotal:        4194304 kB\nMemFree:          100000 kB\nMemAvailable:    2097152 kB\nSwapTotal:       1048576 kB\nSwapFree:         524288 kB\n"
        val rows = SysInfo.memory(text)!!
        assertEquals("memory  total ${formatBytes(4L * 1024 * 1024 * 1024)}  used ${formatBytes(2L * 1024 * 1024 * 1024)}  available ${formatBytes(2L * 1024 * 1024 * 1024)}", rows[0])
        assertEquals("swap    total ${formatBytes(1024L * 1024 * 1024)}  used ${formatBytes(512L * 1024 * 1024)}", rows[1])
        assertNull(SysInfo.memory("nothing"))
    }

    @Test fun uptimeIsWrittenInPlainUnits() {
        assertEquals("up 3 h 25 min", SysInfo.uptime("12345.67 8910.11"))
        assertEquals("up 1 d 2 h 0 min", SysInfo.uptime("93600.00 1.0"))
        assertEquals("up 5 min", SysInfo.uptime("300 1"))
        assertNull(SysInfo.uptime("abc"))
    }
}
