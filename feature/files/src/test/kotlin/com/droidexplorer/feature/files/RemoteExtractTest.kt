package com.droidexplorer.feature.files

import android.content.Intent
import android.os.Messenger
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.ConflictDecision
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TransferResult
import com.droidexplorer.storage.archive.ArchiveError
import com.droidexplorer.storage.archive.ArchiveException
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** The unpacking service is driven through its real Messenger protocol, in this process (the process split itself is for the device test). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RemoteExtractTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val timeout: Timeout = Timeout.seconds(60)
    private val original = ExtractService.extractor

    @After fun restore() { ExtractService.extractor = original }

    private fun connector(): ExtractConnector {
        val service = Robolectric.setupService(ExtractService::class.java)
        return object : ExtractConnector {
            override fun connect() = Messenger(service.onBind(Intent()))
            override fun disconnect() {}
        }
    }

    private fun zip(vararg entries: Pair<String, String>): File {
        val f = File(tmp.root, "a.zip")
        ZipOutputStream(f.outputStream()).use { z -> entries.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
        return f
    }

    @Test fun anArchiveIsUnpackedThroughTheService() {
        val dest = tmp.newFolder("out")
        val r = RemoteExtract.extract(connector(), zip("one.txt" to "1", "dir/two.txt" to "22"), dest, object : TransferListener {}, null)
        assertEquals("1", File(dest, "one.txt").readText())
        assertEquals("22", File(dest, "dir/two.txt").readText())
        assertTrue(r.created.isNotEmpty() && !r.cancelled)
    }

    @Test fun aNameConflictIsAskedInTheAppAndTheAnswerIsUsed() {
        val dest = tmp.newFolder("out2")
        File(dest, "one.txt").writeText("old")
        var asked: Conflict? = null
        RemoteExtract.extract(connector(), zip("one.txt" to "new"), dest, object : TransferListener {
            override fun onConflict(conflict: Conflict): ConflictDecision { asked = conflict; return ConflictDecision(ConflictChoice.REPLACE) }
        }, null)
        assertEquals("one.txt", asked!!.source.name)
        assertEquals("new", File(dest, "one.txt").readText())
    }

    @Test fun anArchiveErrorKeepsItsKind() {
        ExtractService.extractor = { _, _, _, _ -> throw ArchiveException(ArchiveError.WRONG_PASSWORD, "a.zip") }
        try { RemoteExtract.extract(connector(), zip("x" to "y"), tmp.newFolder("o3"), object : TransferListener {}, "pw"); fail() }
        catch (e: ArchiveException) { assertEquals(ArchiveError.WRONG_PASSWORD, e.error); assertEquals("a.zip", e.detail) }
    }

    @Test fun otherFailuresBecomeIoErrors() {
        ExtractService.extractor = { _, _, _, _ -> throw IllegalStateException("boom") }
        try { RemoteExtract.extract(connector(), zip("x" to "y"), tmp.newFolder("o4"), object : TransferListener {}, null); fail() }
        catch (e: java.io.IOException) { assertTrue(e.message!!.contains("boom")) }
    }

    @Test fun cancellingStopsTheUnpacking() {
        ExtractService.extractor = { _, _, l, _ ->
            val end = System.currentTimeMillis() + 20_000
            while (!l.isCancelled() && System.currentTimeMillis() < end) Thread.sleep(20)
            TransferResult(emptyList(), 0, l.isCancelled())
        }
        val start = System.currentTimeMillis()
        val r = RemoteExtract.extract(connector(), zip("x" to "y"), tmp.newFolder("o5"), object : TransferListener {
            override fun isCancelled() = System.currentTimeMillis() - start > 500
        }, null)
        assertTrue(r.cancelled)
    }

    @Test fun withoutTheServiceTheUnpackingRunsInThisProcess() {
        val dest = tmp.newFolder("o6")
        val none = object : ExtractConnector { override fun connect(): Messenger? = null; override fun disconnect() {} }
        RemoteExtract.extract(none, zip("f.txt" to "local"), dest, object : TransferListener {}, null)
        assertEquals("local", File(dest, "f.txt").readText())
    }
}
