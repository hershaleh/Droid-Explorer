package com.droidexplorer.feature.files

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

enum class DownloadState { QUEUED, RUNNING, PAUSED, DONE, FAILED, CANCELLED }

class DownloadItem(val id: Int, val url: String, val dir: String) {
    var state by mutableStateOf(DownloadState.QUEUED)
    var done by mutableLongStateOf(0L)
    var total by mutableLongStateOf(-1L)
    var name by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    var result by mutableStateOf<String?>(null)
    internal var control = DownloadControl()
}

/** A list of downloads that runs up to [maxParallel] at a time, with an optional speed limit shared per download. */
class DownloadQueue(private val scope: CoroutineScope, var maxParallel: Int = 2, var limitBytesPerSec: Long = 0, private val backoffMs: Long = 1000, private val onFinished: (DownloadItem) -> Unit = {}) {
    val items = mutableStateListOf<DownloadItem>()
    private var nextId = 1

    fun add(url: String, dir: String): DownloadItem {
        val item = DownloadItem(nextId++, url.trim(), dir)
        item.name = Downloader.fileNameFor(item.url, null)
        items += item
        pump()
        return item
    }

    fun pause(item: DownloadItem) {
        if (item.state == DownloadState.RUNNING) item.control.paused = true
        else if (item.state == DownloadState.QUEUED) item.state = DownloadState.PAUSED
    }

    fun resume(item: DownloadItem) {
        if (item.state == DownloadState.PAUSED || item.state == DownloadState.FAILED) {
            item.error = null; item.state = DownloadState.QUEUED; pump()
        }
    }

    fun cancel(item: DownloadItem) {
        when (item.state) {
            DownloadState.RUNNING -> item.control.cancelled = true
            DownloadState.QUEUED, DownloadState.PAUSED, DownloadState.FAILED -> {
                Downloader.partFile(File(item.dir), item.url).delete(); item.state = DownloadState.CANCELLED
            }
            else -> {}
        }
    }

    fun clearFinished() { items.removeAll { it.state == DownloadState.DONE || it.state == DownloadState.CANCELLED } }

    /** One URL per line, as text; the other way round is [importUrls]. */
    fun exportUrls(): String = items.filter { it.state != DownloadState.DONE && it.state != DownloadState.CANCELLED }.joinToString("\n") { it.url }

    fun importUrls(text: String, dir: String): Int =
        text.lines().map { it.trim() }.filter { it.startsWith("http://", true) || it.startsWith("https://", true) }.onEach { add(it, dir) }.size

    private fun pump() {
        while (items.count { it.state == DownloadState.RUNNING } < maxParallel) {
            val next = items.firstOrNull { it.state == DownloadState.QUEUED } ?: return
            start(next)
        }
    }

    private fun start(item: DownloadItem) {
        item.control = DownloadControl()
        item.state = DownloadState.RUNNING
        val control = item.control
        scope.launch(Dispatchers.IO) {
            val out = Downloader.download(
                item.url, File(item.dir), control, limitBytesPerSec, backoffMs = backoffMs,
                onName = { item.name = it }, onProgress = { d, t -> item.done = d; item.total = t },
            )
            when {
                out.ok -> { val saved = out.file!!; item.result = saved.path; item.name = saved.name; item.state = DownloadState.DONE }
                out.error == Downloader.PAUSED -> item.state = DownloadState.PAUSED
                out.error == Downloader.CANCELLED -> item.state = DownloadState.CANCELLED
                else -> { item.error = out.error; item.state = DownloadState.FAILED }
            }
            onFinished(item)
            pump()
        }
    }
}
