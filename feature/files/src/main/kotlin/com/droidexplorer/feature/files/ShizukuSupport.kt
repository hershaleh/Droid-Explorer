package com.droidexplorer.feature.files

import java.io.IOException
import rikka.shizuku.Shizuku

/**
 * Access to the Shizuku app, which lets this app run shell commands with shell permissions (no root). The file
 * operations themselves are the same shell commands the root client uses; only the way a command is started differs.
 */
object ShizukuSupport {
    enum class Status { NOT_RUNNING, OLD_VERSION, NEEDS_PERMISSION, DENIED, READY }

    private const val REQUEST_CODE = 4711

    fun status(): Status = try {
        when {
            !Shizuku.pingBinder() -> Status.NOT_RUNNING
            Shizuku.isPreV11() -> Status.OLD_VERSION
            Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED -> Status.READY
            Shizuku.shouldShowRequestPermissionRationale() -> Status.DENIED
            else -> Status.NEEDS_PERMISSION
        }
    } catch (_: Throwable) {
        Status.NOT_RUNNING
    }

    /** Asks Shizuku for permission; [onResult] is told whether it was granted. */
    fun request(onResult: (Boolean) -> Unit) {
        val listener = object : Shizuku.OnRequestPermissionResultListener {
            override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                if (requestCode != REQUEST_CODE) return
                Shizuku.removeRequestPermissionResultListener(this)
                onResult(grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED)
            }
        }
        try {
            Shizuku.addRequestPermissionResultListener(listener)
            Shizuku.requestPermission(REQUEST_CODE)
        } catch (_: Throwable) {
            Shizuku.removeRequestPermissionResultListener(listener)
            onResult(false)
        }
    }

    /** Starts "sh -c script" through Shizuku. (Shizuku keeps its process starter private, so it is reached by reflection, as other apps do.) */
    val launcher: (String) -> Process = { script ->
        try {
            val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
            m.isAccessible = true
            m.invoke(null, arrayOf("sh", "-c", script), null, null) as Process
        } catch (e: java.lang.reflect.InvocationTargetException) {
            throw IOException(e.targetException?.message ?: "Shizuku refused the command", e.targetException)
        } catch (e: Exception) {
            throw IOException(e.message ?: "Shizuku is not available", e)
        }
    }
}
