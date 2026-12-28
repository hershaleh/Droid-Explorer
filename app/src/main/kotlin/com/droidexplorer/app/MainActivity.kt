package com.droidexplorer.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.droidexplorer.feature.files.LocalLockGate
import com.droidexplorer.feature.files.LockGate
import com.droidexplorer.feature.files.LockPolicy
import com.droidexplorer.feature.files.SplitExplorerScreen
import com.droidexplorer.feature.files.ConnectionStore
import com.droidexplorer.feature.files.PrefsSettings
import com.droidexplorer.feature.files.VolumeInfo
import com.droidexplorer.storage.network.NetworkAwareProvider
import com.droidexplorer.storage.archive.ArchiveAwareProvider
import com.droidexplorer.storage.local.LocalRecycleBin
import com.droidexplorer.storage.local.LocalStorageProvider
import com.droidexplorer.ui.design.DroidExplorerTheme
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ButtonStyle
import com.droidexplorer.ui.design.controls.FluentButton

/** Every build on main is published here by CI; see .github/workflows/ci.yml. */
private const val UPDATE_MANIFEST_URL = "https://github.com/hershaleh/Droid-Explorer/releases/download/latest/version.json"

class MainActivity : ComponentActivity() {
    /** The language chosen in the first-run guide (or in the phone's settings when "follow the phone"). */
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(AppPrefs.wrap(newBase)) }

    /** The folder a home-screen shortcut asked for, if it still exists. */
    private var shortcutStart: String? = null

    /** Reads the shortcut's folder once, so turning the phone or changing the theme does not jump back to it. */
    private fun takeShortcutFolder(): String? {
        val key = com.droidexplorer.feature.files.Shortcuts.EXTRA_PATH
        val path = intent?.getStringExtra(key)
        intent?.removeExtra(key)
        return path?.takeIf { File(it).isDirectory }
    }

    /** The app is already open (singleTask): start over so the shortcut's folder is shown. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.hasExtra(com.droidexplorer.feature.files.Shortcuts.EXTRA_PATH)) recreate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shortcutStart = takeShortcutFolder()
        setContent {
            val appPrefs = remember { AppPrefs(this) }
            var themeChoice by remember { mutableStateOf(appPrefs.theme) }
            var guideDone by remember { mutableStateOf(appPrefs.onboardingDone) }
            val accentSettings = remember { PrefsSettings(this@MainActivity) }
            var accentKey by remember { mutableStateOf(accentSettings.text("accent")) }
            DroidExplorerTheme(accent = com.droidexplorer.ui.design.AccentPalette.color(accentKey), darkTheme = when (themeChoice) { "dark" -> true; "light" -> false; else -> androidx.compose.foundation.isSystemInDarkTheme() }) {
                if (!guideDone) {
                    GuideWithAccess(
                        appPrefs, onTheme = { themeChoice = it }, onLanguage = { recreate() },
                        onFinish = { appPrefs.onboardingDone = true; guideDone = true },
                    )
                    return@DroidExplorerTheme
                }
                AppLock(appPrefsSettings = remember { PrefsSettings(this@MainActivity) }) {
                StorageGate {
                    val context = LocalContext.current
                    val connections = remember { ConnectionStore(PrefsSettings(context)) }
                    val provider = remember { NetworkAwareProvider(ArchiveAwareProvider(LocalStorageProvider()), connections::all) }
                    val volumes = remember { context.storageVolumes() }
                    SplitExplorerScreen(
                        provider = provider,
                        rootPath = shortcutStart ?: appPrefs.startPath(volumes.first().path),
                        volumes = volumes,
                        onOpenFile = { context.openFile(it) },
                        onShare = { context.shareFiles(it) },
                        onOpenWith = { context.openWith(it) },
                        onOpenTerminal = if (context.hasTermux()) { folder -> context.openTermux(folder) } else null,
                        updater = remember { HttpAppUpdater(context, UPDATE_MANIFEST_URL) },
                        bin = remember(volumes) { LocalRecycleBin(volumes.map { it.path }) },
                        connections = connections,
                        accent = accentKey,
                        onAccent = { accentKey = it; accentSettings.putText("accent", it) },
                    )
                }
                }
            }
        }
    }
}

/** Internal storage first, then SD cards and USB drives that are currently mounted. */
private fun android.content.Context.storageVolumes(): List<VolumeInfo> {
    val primary = Environment.getExternalStorageDirectory().path
    val sm = getSystemService(android.os.storage.StorageManager::class.java)
    val roots = getExternalFilesDirs(null).filterNotNull()
        .map { it.path.substringBefore("/Android/data") }
        .filter { it != primary && File(it).isDirectory }
        .distinct()
    val result = mutableListOf(VolumeInfo(getString(R.string.volume_internal), primary))
    roots.forEach { root ->
        val vol = try { sm?.getStorageVolume(File(root)) } catch (_: Exception) { null }
        result += VolumeInfo(vol?.getDescription(this) ?: File(root).name, root, removable = true)
    }
    return result
}

private fun android.content.Context.uriFor(path: String): Uri =
    FileProvider.getUriForFile(this, "$packageName.fileprovider", File(path))

private fun mimeOf(path: String): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(File(path).extension.lowercase()) ?: "*/*"

private fun android.content.Context.openFile(path: String) {
    try {
        val isApk = File(path).extension.equals("apk", ignoreCase = true)
        if (isApk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            // Android blocks installs until the person allows this app to install apps.
            android.widget.Toast.makeText(this, getString(R.string.install_permission_needed), android.widget.Toast.LENGTH_LONG).show()
            startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uriFor(path), if (isApk) "application/vnd.android.package-archive" else mimeOf(path))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    } catch (_: android.content.ActivityNotFoundException) {
        android.widget.Toast.makeText(this, getString(R.string.no_app_to_open), android.widget.Toast.LENGTH_LONG).show()
    } catch (e: Exception) {
        // Show the real reason instead of failing silently.
        android.widget.Toast.makeText(this, "${getString(R.string.open_failed)}: ${e.javaClass.simpleName} ${e.message}", android.widget.Toast.LENGTH_LONG).show()
    }
}

/** "Open with": always shows the app chooser, even if a default app exists. */
private fun android.content.Context.openWith(path: String) {
    if (!File(path).isFile) return
    try {
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uriFor(path), mimeOf(path))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: android.content.ActivityNotFoundException) {
        android.widget.Toast.makeText(this, getString(R.string.no_app_to_open), android.widget.Toast.LENGTH_LONG).show()
    }
}

private fun android.content.Context.hasTermux(): Boolean =
    packageManager.getLaunchIntentForPackage("com.termux") != null

/**
 * Termux cannot be told to start in a folder without its special RUN_COMMAND permission, so this opens Termux
 * and puts a `cd` command for the folder on the clipboard to paste.
 */
private fun android.content.Context.openTermux(folder: String) {
    val intent = packageManager.getLaunchIntentForPackage("com.termux") ?: return
    val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    cm.setPrimaryClip(android.content.ClipData.newPlainText("cd", "cd \"" + folder + "\""))
    android.widget.Toast.makeText(this, getString(R.string.terminal_cd_copied), android.widget.Toast.LENGTH_LONG).show()
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun android.content.Context.shareFiles(paths: List<String>) {
    if (paths.isEmpty()) return
    val files = paths.filter { File(it).isFile }
    if (files.isEmpty()) {
        android.widget.Toast.makeText(this, getString(R.string.share_files_only), android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    val intent = if (files.size == 1) {
        Intent(Intent.ACTION_SEND).setType(mimeOf(files[0])).putExtra(Intent.EXTRA_STREAM, uriFor(files[0]))
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files.map { uriFor(it) }))
    }
    startActivity(Intent.createChooser(intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
}

private fun hasStorageAccess(context: android.content.Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
    }

/** The first-run guide, aware of whether file access has been granted (it can be asked for at its own step). */
@Composable
private fun GuideWithAccess(prefs: AppPrefs, onTheme: (String) -> Unit, onLanguage: (String) -> Unit, onFinish: () -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasStorageAccess(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) granted = hasStorageAccess(context) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val legacyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = hasStorageAccess(context) }
    val backups = remember(granted) {
        if (!granted) emptyList()
        else {
            val root = android.os.Environment.getExternalStorageDirectory()
            (com.droidexplorer.feature.files.SettingsBackup.findIn(root) + com.droidexplorer.feature.files.SettingsBackup.findIn(java.io.File(root, "Download")))
                .sortedByDescending { it.lastModified() }
        }
    }
    FirstRunWizard(
        backups = backups.size,
        onRestore = { backups.firstOrNull()?.let { com.droidexplorer.feature.files.SettingsBackup.restore(PrefsSettings(context), it) } ?: false },
        prefs = prefs, hasAccess = granted,
        onRequestAccess = { requestStorageAccess(context) { legacyLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)) } },
        onLanguage = onLanguage, onTheme = onTheme, onFinish = onFinish,
    )
}

private fun requestStorageAccess(context: android.content.Context, legacy: () -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")))
        } catch (_: Exception) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    } else legacy()
}

/** Shows [content] once file access is granted; otherwise explains why it is needed and opens the right screen. */
@Composable
private fun StorageGate(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasStorageAccess(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = hasStorageAccess(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val legacyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasStorageAccess(context)
    }
    if (granted) {
        content()
        return
    }
    val c = FluentTheme.colors
    Column(
        Modifier.fillMaxSize().background(c.layer).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.perm_title), style = FluentTheme.typography.subtitle, color = c.textPrimary)
        Text(stringResource(R.string.perm_body), style = FluentTheme.typography.body, color = c.textSecondary)
        FluentButton(
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:${context.packageName}"),
                    )
                    try {
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                } else {
                    legacyLauncher.launch(
                        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    )
                }
            },
            style = ButtonStyle.Accent,
        ) { Text(stringResource(R.string.perm_button)) }
    }
}
