package com.devqissy.backapp.viewmodel

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devqissy.backapp.R
import com.devqissy.backapp.model.AppInfo
import com.devqissy.backapp.model.BackupFileInfo
import com.devqissy.backapp.model.BackupState
import com.devqissy.backapp.util.ApkInstaller
import com.devqissy.backapp.util.BackupStorage
import com.devqissy.backapp.util.InstallEventBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

sealed class InstallState {
    object Idle : InstallState()
    data class Preparing(val message: String) : InstallState()
    data class Installing(val progress: Float, val currentFile: String) : InstallState()
    data class Success(val message: String) : InstallState()
    data class Error(val message: String) : InstallState()
}

data class ExternalInstall(
    val fileName: String,
    val state: InstallState
)

class AppBackupViewModel : ViewModel() {

    var apps by mutableStateOf<List<AppInfo>>(emptyList())
        private set
    var filteredApps by mutableStateOf<List<AppInfo>>(emptyList())
        private set
    var searchQuery by mutableStateOf("")
        private set
    var isLoading by mutableStateOf(false)
        private set
    var backupFiles by mutableStateOf<List<BackupFileInfo>>(emptyList())
        private set

    // May point to the public or the app-private backup dir; UI shows whichever
    // is currently writable.
    var backupDirPath by mutableStateOf("")
        private set

    var isMultiSelectMode by mutableStateOf(false)
        private set
    val selectedApps = mutableStateListOf<String>()
    var isBackingUpMultiple by mutableStateOf(false)
        private set
    var multiBackupProgress by mutableStateOf(0f)
        private set
    var multiBackupCurrentApp by mutableStateOf("")
        private set

    private val _backupStates = mutableStateMapOf<String, BackupState>()
    val backupStates: Map<String, BackupState> get() = _backupStates

    private val _installStates = mutableStateMapOf<String, InstallState>()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toastMessage = _toastMessage.asSharedFlow()

    private val _installPermissionRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val installPermissionRequests = _installPermissionRequests.asSharedFlow()

    var externalInstall by mutableStateOf<ExternalInstall?>(null)
        private set

    private var appContext: Context? = null
    private var loadBackupJob: Job? = null

    private var pendingInstallFile: BackupFileInfo? = null
    private val installAttempts = HashMap<String, Int>()

    // The system may broadcast the same install result more than once; this set
    // ensures each final outcome is surfaced to the user only a single time.
    private val finishedInstalls = HashSet<String>()

    // Same dedup as above, but keyed by session id — the install key can be
    // lost across activity recreation while sessionId is always broadcast.
    private val handledSessions = HashSet<Int>()

    // Throttles toasts for install results whose file has already left the list.
    private var lastUnmatchedReport: Pair<String, Long>? = null

    private var externalFile: File? = null
    private var externalFileName: String = ""
    private var externalAttempt = 0
    private var externalFinished = false
    private var pendingExternal: Pair<File, String>? = null
    private var lastIncomingUri: String? = null
    private var lastIncomingAt = 0L

    private companion object {
        const val TAG = "AppBackuper"
        const val INSTALL_TIMEOUT_MS = 8 * 60 * 1000L
        const val SUCCESS_VISIBLE_MS = 2500L
        const val ERROR_VISIBLE_MS = 7000L
        const val EXTERNAL_KEY_PREFIX = "external:"
        const val INCOMING_DIR = "incoming"
        const val INCOMING_MAX_AGE_MS = 24 * 60 * 60 * 1000L
    }

    fun setContext(context: Context) {
        appContext = context.applicationContext
    }

    private fun showToast(message: String) {
        _toastMessage.tryEmit(message)
    }

    init {
        viewModelScope.launch {
            InstallEventBus.events.collect { event -> handleInstallEvent(event) }
        }
    }

    private fun handleInstallEvent(event: InstallEventBus.InstallEvent) {
        if (event.key.startsWith(EXTERNAL_KEY_PREFIX)) {
            handleExternalInstallEvent(event)
            return
        }

        // Intermediate state, not a final result — safe to process repeatedly.
        if (event is InstallEventBus.InstallEvent.PendingUserAction) {
            val key = resolveInstallKey(event.key) ?: return
            _installStates[key] = InstallState.Installing(
                progress = 0.95f,
                currentFile = contextString(R.string.install_waiting_user_confirmation)
            )
            return
        }

        if (event.sessionId >= 0 && !handledSessions.add(event.sessionId)) {
            Log.d(TAG, "Ignoring duplicate result for session ${event.sessionId}")
            return
        }

        val key = resolveInstallKey(event.key)
        if (key == null) {
            // The row is gone (e.g. activity recreated), but the user still
            // deserves to see the outcome once.
            Log.d(TAG, "Install event for an unknown key: ${event.key}")
            reportUnmatchedEvent(event)
            return
        }

        if (!finishedInstalls.add(key)) {
            Log.d(TAG, "Ignoring duplicate install event for $key")
            return
        }

        when (event) {
            is InstallEventBus.InstallEvent.Success -> {
                _installStates[key] = InstallState.Success(contextString(R.string.install_success_single))
                scheduleStateCleanup(key, SUCCESS_VISIBLE_MS)
            }

            is InstallEventBus.InstallEvent.Cancelled -> {
                // Cancellation isn't an error — reset the card and toast briefly.
                _installStates.remove(key)
                showToast(contextString(R.string.install_cancelled))
            }

            is InstallEventBus.InstallEvent.Error -> {
                _installStates[key] = InstallState.Error(event.message)
                showToast(event.message)
                scheduleStateCleanup(key, ERROR_VISIBLE_MS)
            }

            is InstallEventBus.InstallEvent.PendingUserAction -> Unit
        }
    }

    private fun reportUnmatchedEvent(event: InstallEventBus.InstallEvent) {
        val message = when (event) {
            is InstallEventBus.InstallEvent.Error -> event.message
            is InstallEventBus.InstallEvent.Cancelled -> contextString(R.string.install_cancelled)
            is InstallEventBus.InstallEvent.Success -> contextString(R.string.install_success_single)
            is InstallEventBus.InstallEvent.PendingUserAction -> return
        }
        if (message.isBlank()) return

        val now = System.currentTimeMillis()
        val last = lastUnmatchedReport
        if (last != null && last.first == message && now - last.second < 3000L) return
        lastUnmatchedReport = message to now
        showToast(message)
    }

    private fun scheduleStateCleanup(key: String, delayMs: Long) {
        viewModelScope.launch {
            delay(delayMs)
            when (_installStates[key]) {
                is InstallState.Success, is InstallState.Error -> _installStates.remove(key)
                else -> Unit
            }
        }
    }

    // If the receiver didn't include a key, only guess when there's exactly one
    // install in flight — otherwise the result could be attributed to the wrong file.
    private fun resolveInstallKey(key: String): String? {
        if (key.isNotEmpty() && _installStates.containsKey(key)) return key
        val inProgress = _installStates.entries.filter {
            it.value is InstallState.Installing || it.value is InstallState.Preparing
        }
        return if (inProgress.size == 1) inProgress.first().key else null
    }

    fun getInstallState(fileName: String): InstallState =
        _installStates[fileName] ?: InstallState.Idle

    fun installBackupFile(context: Context, backupFile: BackupFileInfo) {
        val key = backupFile.fileName
        val current = _installStates[key]
        if (current is InstallState.Preparing || current is InstallState.Installing) {
            showToast(context.getString(R.string.install_already_running))
            return
        }

        if (!backupFile.file.isFile || backupFile.file.length() <= 0L) {
            failInstall(context, key, context.getString(R.string.file_corrupted))
            return
        }

        if (!context.packageManager.canRequestPackageInstalls()) {
            // Hold the file instead of dead-ending; UI will nudge the user
            // through the system settings screen.
            pendingInstallFile = backupFile
            _installStates.remove(key)
            _installPermissionRequests.tryEmit(Unit)
            showToast(context.getString(R.string.install_permission_missing))
            return
        }

        pendingInstallFile = null
        startInstall(context, backupFile)
    }

    fun hasPendingInstall(): Boolean = pendingInstallFile != null || pendingExternal != null

    fun cancelPendingInstall() {
        pendingInstallFile = null
        pendingExternal = null
    }

    fun resumePendingInstall(context: Context) {
        if (!context.packageManager.canRequestPackageInstalls()) return

        pendingInstallFile?.let { pending ->
            pendingInstallFile = null
            startInstall(context, pending)
            return
        }

        pendingExternal?.let { (file, name) ->
            pendingExternal = null
            externalFile = file
            externalFileName = name
            startExternalInstall(context, file, name)
        }
    }

    private fun startInstall(context: Context, backupFile: BackupFileInfo) {
        val key = backupFile.fileName
        val attempt = (installAttempts[key] ?: 0) + 1
        installAttempts[key] = attempt
        finishedInstalls.remove(key)

        _installStates[key] = InstallState.Preparing(context.getString(R.string.preparing_file))

        ApkInstaller.installApk(
            context = context,
            apkFile = backupFile.file,
            installKey = key,
            onProgress = { progress, message ->
                if (installAttempts[key] == attempt && !finishedInstalls.contains(key)) {
                    val current = _installStates[key]
                    if (current == null || current is InstallState.Preparing || current is InstallState.Installing) {
                        _installStates[key] = InstallState.Installing(progress, message)
                    }
                }
            },
            onError = { message ->
                if (installAttempts[key] == attempt) {
                    failInstall(context, key, message)
                }
            }
        )

        // Safety net: if the system never broadcasts a result, don't leave the
        // row stuck in "installing" forever.
        viewModelScope.launch {
            delay(INSTALL_TIMEOUT_MS)
            if (installAttempts[key] != attempt) return@launch
            val state = _installStates[key]
            if (state is InstallState.Preparing || state is InstallState.Installing) {
                failInstall(context, key, context.getString(R.string.install_timeout))
            }
        }
    }

    private fun failInstall(context: Context, key: String, message: String) {
        // A local failure is a final outcome; a later system broadcast for the
        // same install must not surface again.
        if (!finishedInstalls.add(key)) {
            Log.d(TAG, "Ignoring duplicate failure for $key")
            return
        }
        _installStates[key] = InstallState.Error(message)
        showToast(message)
        scheduleStateCleanup(key, ERROR_VISIBLE_MS)
    }

    fun handleIncomingUri(context: Context, uri: Uri) {
        val id = uri.toString()
        val now = System.currentTimeMillis()

        // Same intent can arrive twice (onCreate + onNewIntent); ignore only
        // when very close in time so deliberate retries still work.
        if (lastIncomingUri == id && now - lastIncomingAt < 2000L) {
            Log.d(TAG, "Ignoring duplicate incoming intent: $id")
            return
        }
        lastIncomingUri = id
        lastIncomingAt = now

        externalInstall = ExternalInstall(
            "",
            InstallState.Preparing(context.getString(R.string.import_reading_file))
        )

        viewModelScope.launch {
            val imported = try {
                withContext(Dispatchers.IO) { importToCache(context, uri) }
            } catch (e: UnsupportedFileException) {
                // Not an installable file (image, video, document, ...) — skip
                // both the copy and the install, just surface a clear message.
                Log.d(TAG, "Unsupported incoming file: $uri")
                externalInstall = null
                showToast(context.getString(R.string.unsupported_file_type))
                return@launch
            } catch (e: Exception) {
                Log.e(TAG, "Import failed for $uri", e)
                externalInstall = ExternalInstall(
                    "",
                    InstallState.Error(context.getString(R.string.import_failed, e.message ?: ""))
                )
                scheduleExternalCleanup(ERROR_VISIBLE_MS)
                return@launch
            }

            externalFile = imported.first
            externalFileName = imported.second
            externalInstall = ExternalInstall(
                imported.second,
                InstallState.Preparing(context.getString(R.string.preparing_file))
            )

            if (!context.packageManager.canRequestPackageInstalls()) {
                pendingExternal = imported
                externalInstall = null
                _installPermissionRequests.tryEmit(Unit)
                showToast(context.getString(R.string.install_permission_missing))
                return@launch
            }

            startExternalInstall(context, imported.first, imported.second)
        }
    }

    private fun startExternalInstall(context: Context, file: File, name: String) {
        externalAttempt++
        val attempt = externalAttempt
        externalFinished = false
        val key = EXTERNAL_KEY_PREFIX + file.name

        externalInstall = ExternalInstall(
            name,
            InstallState.Preparing(context.getString(R.string.preparing_file))
        )

        ApkInstaller.installApk(
            context = context,
            apkFile = file,
            installKey = key,
            onProgress = { progress, message ->
                if (externalAttempt == attempt) {
                    externalInstall = ExternalInstall(name, InstallState.Installing(progress, message))
                }
            },
            onError = { message ->
                if (externalAttempt == attempt) {
                    externalInstall = null
                    showToast(message)
                    deleteExternalFile()
                }
            }
        )

        viewModelScope.launch {
            delay(INSTALL_TIMEOUT_MS)
            if (externalAttempt != attempt) return@launch
            val state = externalInstall?.state
            if (state is InstallState.Preparing || state is InstallState.Installing) {
                externalInstall = ExternalInstall(
                    name,
                    InstallState.Error(context.getString(R.string.install_timeout))
                )
                scheduleExternalCleanup(ERROR_VISIBLE_MS)
                deleteExternalFile()
            }
        }
    }

    private fun handleExternalInstallEvent(event: InstallEventBus.InstallEvent) {
        val name = externalFileName.ifBlank { externalFile?.name ?: "" }

        // If the user opened a different file meanwhile, a stale result must
        // not leak into the new install.
        val currentKey = externalFile?.let { EXTERNAL_KEY_PREFIX + it.name }
        if (currentKey != null && event.key != currentKey) {
            Log.d(TAG, "Ignoring stale external event ${event.key} (current=$currentKey)")
            return
        }

        if (event is InstallEventBus.InstallEvent.PendingUserAction) {
            externalInstall = ExternalInstall(
                name,
                InstallState.Installing(
                    0.95f,
                    contextString(R.string.install_waiting_user_confirmation)
                )
            )
            return
        }

        if (externalFinished) {
            Log.d(TAG, "Ignoring duplicate external install event")
            return
        }
        externalFinished = true

        when (event) {
            is InstallEventBus.InstallEvent.Success -> {
                externalInstall = ExternalInstall(
                    name,
                    InstallState.Success(contextString(R.string.install_success_single))
                )
                scheduleExternalCleanup(SUCCESS_VISIBLE_MS)
                deleteExternalFile()
            }

            is InstallEventBus.InstallEvent.Cancelled -> {
                // Cancellation is not an error; just close the dialog with a toast.
                externalInstall = null
                showToast(contextString(R.string.install_cancelled))
                deleteExternalFile()
            }

            is InstallEventBus.InstallEvent.Error -> {
                // Toast only — showing the error both in the dialog and a toast
                // looked like two separate failures to the user.
                externalInstall = null
                showToast(event.message)
                deleteExternalFile()
            }

            is InstallEventBus.InstallEvent.PendingUserAction -> Unit
        }
    }

    fun dismissExternalInstall() {
        val state = externalInstall?.state
        if (state is InstallState.Preparing || state is InstallState.Installing) return
        externalInstall = null
    }

    private fun scheduleExternalCleanup(delayMs: Long) {
        viewModelScope.launch {
            delay(delayMs)
            val state = externalInstall?.state
            if (state is InstallState.Success || state is InstallState.Error) {
                externalInstall = null
            }
        }
    }

    private fun deleteExternalFile() {
        val file = externalFile ?: return
        runCatching {
            if (file.delete()) Log.d(TAG, "Removed incoming file: ${file.name}")
        }
        externalFile = null
    }

    // PackageInstaller needs random-access reads (ZipFile) on split packages,
    // so the incoming URI must be copied to a real file first.
    private fun importToCache(context: Context, uri: Uri): Pair<File, String> {
        val displayName = resolveDisplayName(context, uri)
            ?: "incoming_${System.currentTimeMillis()}"

        val extension = normalizeExtension(displayName)
            ?: apkExtensionFromMime(context, uri)
            ?: throw UnsupportedFileException()
        val baseName = displayName.substringBeforeLast('.', displayName)
        val safeName = BackupStorage.sanitizeSegment(baseName, "incoming", 40) + ".$extension"

        val cacheRoot = context.getExternalCacheDir() ?: context.cacheDir
        val dir = File(cacheRoot, INCOMING_DIR)
        if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory) {
            throw IOException("cache directory is not available")
        }

        // Sweep leftovers from earlier failed installs.
        dir.listFiles()?.forEach { old ->
            if (System.currentTimeMillis() - old.lastModified() > INCOMING_MAX_AGE_MS) {
                runCatching { old.delete() }
            }
        }

        val dest = File(dir, safeName)
        if (dest.exists()) dest.delete()

        context.contentResolver.openInputStream(uri).use { input ->
            if (input == null) throw IOException("cannot open the selected file")
            FileOutputStream(dest).use { output ->
                input.copyTo(output, 256 * 1024)
                output.flush()
                runCatching { output.fd.sync() }
            }
        }

        if (!dest.isFile || dest.length() <= 0L) {
            runCatching { dest.delete() }
            throw IOException("the selected file is empty")
        }

        Log.d(TAG, "Imported incoming file: ${dest.name} (${dest.length()} bytes)")
        return dest to displayName
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index >= 0) {
                            val name = cursor.getString(index)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Display name query failed: ${e.message}")
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun normalizeExtension(fileName: String): String? {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".apks") -> "apks"
            lower.endsWith(".apkm") -> "apkm"
            lower.endsWith(".xapk") -> "xapk"
            lower.endsWith(".apk") -> "apk"
            else -> null
        }
    }

    // Some providers omit the suffix from the URI path but still report the
    // right MIME type; treat those as APKs.
    private fun apkExtensionFromMime(context: Context, uri: Uri): String? {
        val type = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        return if (type == "application/vnd.android.package-archive") "apk" else null
    }

    private class UnsupportedFileException : Exception("unsupported file type")

    fun loadApps(context: Context) {
        setContext(context)
        isLoading = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val pm = context.packageManager
                val appList = mutableListOf<AppInfo>()
                val installedApps = pm.getInstalledApplications(PackageManager.GET_META_DATA)

                Log.d(TAG, "Found ${installedApps.size} packages")

                for (appInfo in installedApps) {
                    try {
                        val packageName = appInfo.packageName
                        val packageInfo = try {
                            pm.getPackageInfo(packageName, 0)
                        } catch (e: PackageManager.NameNotFoundException) {
                            null
                        }

                        val isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

                        val sourceDir = appInfo.sourceDir ?: appInfo.publicSourceDir

                        val splitDirs = (appInfo.splitSourceDirs ?: emptyArray())
                            .filterNotNull()
                            .filter { it.isNotBlank() }
                            .toList()

                        val splitCount = packageInfo?.splitNames?.size ?: splitDirs.size

                        val appName = try {
                            pm.getApplicationLabel(appInfo).toString()
                        } catch (e: Exception) {
                            packageName
                        }

                        appList.add(
                            AppInfo(
                                packageName = packageName,
                                appName = appName,
                                versionName = packageInfo?.versionName ?: "Unknown",
                                sourceDir = sourceDir,
                                isSystemApp = isSystemApp,
                                splitSourceDirs = splitDirs,
                                splitCount = splitCount
                            )
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "Skipping package: ${e.message}")
                    }
                }

                val sortedList = appList.distinctBy { it.packageName }
                    .sortedBy { it.appName.lowercase() }

                withContext(Dispatchers.Main) {
                    apps = sortedList
                    filterApps(searchQuery)
                    isLoading = false
                }
                loadBackupFiles()
            } catch (e: Exception) {
                Log.e(TAG, "Error loading apps", e)
                withContext(Dispatchers.Main) {
                    isLoading = false
                    showToast(context.getString(R.string.error_loading_apps, e.message ?: ""))
                }
            }
        }
    }

    fun filterApps(query: String) {
        searchQuery = query
        filteredApps = if (query.isBlank()) {
            apps
        } else {
            apps.filter {
                it.appName.contains(query, ignoreCase = true) ||
                        it.packageName.contains(query, ignoreCase = true)
            }
        }
    }

    fun enterMultiSelectMode(packageName: String) {
        isMultiSelectMode = true
        if (!selectedApps.contains(packageName)) selectedApps.add(packageName)
    }

    fun exitMultiSelectMode() {
        isMultiSelectMode = false
        selectedApps.clear()
    }

    fun toggleAppSelection(packageName: String) {
        if (selectedApps.contains(packageName)) {
            selectedApps.remove(packageName)
            if (selectedApps.isEmpty()) exitMultiSelectMode()
        } else {
            selectedApps.add(packageName)
        }
    }

    fun isAppSelected(packageName: String): Boolean = selectedApps.contains(packageName)

    private fun requireBackupDir(context: Context): File =
        BackupStorage.resolveWritableDir(context)
            ?: throw IOException(
                context.getString(
                    R.string.backup_dir_unavailable,
                    BackupStorage.publicBackupDir().absolutePath
                )
            )

    // base.apk must be kept separate: the split install path requires it.
    private data class ApkSet(val base: File, val splits: List<File>) {
        val all: List<File> get() = listOf(base) + splits
        val totalSize: Long get() = all.sumOf { it.length() }
        val isSplit: Boolean get() = splits.isNotEmpty()
    }

    private fun resolveApkSet(app: AppInfo): ApkSet? {
        val base = app.sourceDir
            ?.let(::File)
            ?.takeIf { it.isFile && it.length() > 0L }

        val splits = app.splitSourceDirs
            .map(::File)
            .filter { it.isFile && it.length() > 0L }
            .filter { it.absolutePath != base?.absolutePath }
            .distinctBy { it.absolutePath }

        // Without base.apk there's no installable backup to produce.
        return base?.let { ApkSet(it, splits) }
    }

    private suspend fun backupAppFiles(
        context: Context,
        app: AppInfo,
        onProgress: (Float) -> Unit
    ) {
        val set = resolveApkSet(app)
        if (set == null) {
            val message = if (app.hasSplits || app.splitCount > 0) {
                context.getString(R.string.backup_split_base_missing)
            } else {
                context.getString(R.string.backup_source_not_found, app.appName)
            }
            throw IOException(message)
        }

        val dir = requireBackupDir(context)
        if (!BackupStorage.hasEnoughSpace(dir, set.totalSize)) {
            throw IOException(context.getString(R.string.backup_not_enough_space))
        }

        if (set.isSplit) {
            backupAsApks(context, app, set, dir, onProgress)
        } else {
            backupAsApk(context, app, set.base, dir, onProgress)
        }
    }

    private fun backupAsApk(
        context: Context,
        app: AppInfo,
        sourceFile: File,
        dir: File,
        onProgress: (Float) -> Unit
    ) {
        val destFile = File(
            dir,
            BackupStorage.buildFileName(app.appName, app.versionName, app.packageName, "apk")
        )
        val tempFile = File(dir, "${destFile.name}.tmp")
        tempFile.delete()

        try {
            copyWithProgress(sourceFile, tempFile, onProgress)
            replaceAtomically(tempFile, destFile)
            removeCounterpart(destFile, "apks")
            removeLegacyDuplicates(dir, app, destFile)
            onProgress(1f)
            Log.d(TAG, "Single APK backup completed: ${destFile.name}")
        } catch (e: Exception) {
            runCatching { tempFile.delete() }
            throw if (e is IOException) e else IOException(
                context.getString(R.string.backup_failed, e.message ?: ""),
                e
            )
        }
    }

    // Entries are written with STORED (no compression) — the APKs are already
    // compressed, so this makes the backup several times faster and gives us
    // an exact final size to verify against. base.apk must be the first entry
    // named "base.apk" so the system recognizes it as the base on install.
    private fun backupAsApks(
        context: Context,
        app: AppInfo,
        set: ApkSet,
        dir: File,
        onProgress: (Float) -> Unit
    ) {
        val destFile = File(
            dir,
            BackupStorage.buildFileName(app.appName, app.versionName, app.packageName, "apks")
        )
        val tempFile = File(dir, "${destFile.name}.tmp")
        tempFile.delete()

        val entries = buildList {
            add(set.base to "base.apk")
            val used = hashSetOf("base.apk")
            set.splits.forEach { split ->
                var name = split.name.ifBlank { "split.apk" }
                var index = 2
                while (!used.add(name)) {
                    name = "${split.nameWithoutExtension}_$index.apk"
                    index++
                }
                add(split to name)
            }
        }

        val totalSize = entries.sumOf { it.first.length() }.coerceAtLeast(1L)
        var copied = 0L
        var lastProgress = -1f

        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(tempFile), 512 * 1024)).use { zip ->
                for ((apkFile, entryName) in entries) {
                    val size = apkFile.length()
                    val crc = computeCrc(apkFile)

                    val entry = ZipEntry(entryName).apply {
                        method = ZipEntry.STORED
                        this.size = size
                        compressedSize = size
                        this.crc = crc
                    }
                    zip.putNextEntry(entry)

                    FileInputStream(apkFile).use { input ->
                        val buffer = ByteArray(256 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            zip.write(buffer, 0, read)
                            copied += read

                            val progress = (copied.toFloat() / totalSize).coerceIn(0f, 1f)
                            if (progress - lastProgress >= 0.01f) {
                                lastProgress = progress
                                onProgress(progress)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }

            verifyApksArchive(context, tempFile, entries)
            replaceAtomically(tempFile, destFile)
            removeCounterpart(destFile, "apk")
            removeLegacyDuplicates(dir, app, destFile)
            onProgress(1f)
            Log.d(TAG, "Split APKS backup completed: ${destFile.name} (${entries.size} apk)")
        } catch (e: Exception) {
            runCatching { tempFile.delete() }
            throw if (e is IOException) e else IOException(
                context.getString(R.string.backup_failed, e.message ?: ""),
                e
            )
        }
    }

    private fun computeCrc(file: File): Long {
        val crc = CRC32()
        FileInputStream(file).use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                crc.update(buffer, 0, read)
            }
        }
        return crc.value
    }

    private fun replaceAtomically(tempFile: File, destFile: File) {
        if (!tempFile.renameTo(destFile)) {
            // Some filesystems refuse rename onto an existing file.
            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                throw IOException("Could not finalize backup file: ${destFile.name}")
            }
        }
    }

    private fun removeCounterpart(file: File, otherExtension: String) {
        val other = File(file.parentFile, "${file.nameWithoutExtension}.$otherExtension")
        if (other.exists() && other.absolutePath != file.absolutePath) {
            runCatching { other.delete() }
        }
    }

    // Backups created under the older "name_version.apk" scheme show up as
    // duplicates and let the user pick a non-installable file again.
    private fun removeLegacyDuplicates(dir: File, app: AppInfo, keep: File) {
        runCatching {
            dir.listFiles()?.forEach { file ->
                if (!file.isFile || file.name == keep.name) return@forEach
                if (!file.name.endsWith(".apk", true) && !file.name.endsWith(".apks", true)) {
                    return@forEach
                }
                val parsed = BackupStorage.parseFileName(file.name)
                if (parsed.packageName.isBlank() &&
                    parsed.appName.equals(app.appName, ignoreCase = true) &&
                    parsed.versionName.equals(app.versionName, ignoreCase = true)
                ) {
                    if (file.delete()) Log.d(TAG, "Removed legacy duplicate: ${file.name}")
                }
            }
        }
    }

    // A truncated or uninstallable archive must never surface in the backup list.
    private fun verifyApksArchive(
        context: Context,
        file: File,
        expected: List<Pair<File, String>>
    ) {
        if (!file.isFile || file.length() <= 0L) {
            throw IOException(context.getString(R.string.backup_failed, "empty archive"))
        }

        try {
            ZipFile(file).use { zip ->
                var apkCount = 0
                var hasBase = false
                val expectedSizes = expected.associate { it.second to it.first.length() }

                val zipEntries = zip.entries()
                while (zipEntries.hasMoreElements()) {
                    val entry = zipEntries.nextElement()
                    if (entry.isDirectory || !entry.name.endsWith(".apk", ignoreCase = true)) continue
                    apkCount++
                    if (entry.name.equals("base.apk", ignoreCase = true)) hasBase = true

                    val expectedSize = expectedSizes[entry.name]
                    if (expectedSize != null && entry.size != expectedSize) {
                        throw IOException(
                            context.getString(R.string.backup_failed, "size mismatch: ${entry.name}")
                        )
                    }
                }

                if (apkCount == 0) {
                    throw IOException(context.getString(R.string.install_no_apk_in_archive))
                }
                if (!hasBase) {
                    throw IOException(context.getString(R.string.backup_split_base_missing))
                }
                if (apkCount != expected.size) {
                    throw IOException(
                        context.getString(R.string.backup_failed, "entry count mismatch")
                    )
                }
            }
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException(context.getString(R.string.backup_failed, e.message ?: ""), e)
        }
    }

    private fun copyWithProgress(sourceFile: File, destFile: File, onProgress: (Float) -> Unit) {
        val totalSize = sourceFile.length()
        if (totalSize <= 0L) {
            throw IOException("Empty source file: ${sourceFile.name}")
        }

        try {
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    var copied = 0L
                    var lastProgress = -1f

                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        copied += read

                        val progress = (copied.toFloat() / totalSize).coerceIn(0f, 1f)
                        if (progress - lastProgress >= 0.01f) {
                            lastProgress = progress
                            onProgress(progress)
                        }
                    }

                    output.flush()
                    runCatching { output.fd.sync() }
                }
            }
        } catch (e: Exception) {
            runCatching { destFile.delete() }
            throw if (e is IOException) e else IOException(e.message, e)
        }

        if (destFile.length() != totalSize) {
            runCatching { destFile.delete() }
            throw IOException("File size mismatch after copy: ${destFile.name}")
        }
    }

    fun backupSelectedApps(context: Context) {
        if (selectedApps.isEmpty() || isBackingUpMultiple) return

        val appsToBackup = apps.filter { selectedApps.contains(it.packageName) }
        if (appsToBackup.isEmpty()) return

        isBackingUpMultiple = true
        multiBackupProgress = 0f
        multiBackupCurrentApp = context.getString(R.string.backup_starting)

        viewModelScope.launch(Dispatchers.IO) {
            var successCount = 0
            var failCount = 0

            appsToBackup.forEachIndexed { index, app ->
                _backupStates[app.packageName] = BackupState.InProgress(0f)
                multiBackupCurrentApp = app.appName
                multiBackupProgress = index.toFloat() / appsToBackup.size

                try {
                    backupAppFiles(context, app) { progress ->
                        _backupStates[app.packageName] = BackupState.InProgress(progress)
                    }
                    successCount++
                    _backupStates[app.packageName] = BackupState.Complete
                    Log.d(TAG, "Backup success: ${app.appName}")
                } catch (e: Exception) {
                    failCount++
                    Log.e(TAG, "Backup failed for ${app.appName}: ${e.message}", e)
                    _backupStates[app.packageName] = BackupState.Error(
                        e.message ?: context.getString(R.string.error_occurred, "")
                    )
                }
            }

            multiBackupProgress = 1f
            isBackingUpMultiple = false
            withContext(Dispatchers.Main) {
                exitMultiSelectMode()
                loadBackupFiles()
                showToast(
                    context.getString(R.string.backup_complete_summary, successCount, failCount)
                )
                Log.d(TAG, "Batch backup: $successCount succeeded, $failCount failed")
            }
        }
    }

    fun backupApp(context: Context, app: AppInfo) {
        if (_backupStates[app.packageName] is BackupState.InProgress) return

        viewModelScope.launch(Dispatchers.IO) {
            _backupStates[app.packageName] = BackupState.InProgress(0f)
            try {
                backupAppFiles(context, app) { progress ->
                    _backupStates[app.packageName] = BackupState.InProgress(progress)
                }

                _backupStates[app.packageName] = BackupState.Complete
                withContext(Dispatchers.Main) {
                    loadBackupFiles()
                    showToast(context.getString(R.string.backup_success_toast, app.appName))
                }
                Log.d(TAG, "Backup success: ${app.appName}")
            } catch (e: Exception) {
                Log.e(TAG, "Backup error for ${app.appName}: ${e.message}", e)
                val message = e.message ?: context.getString(R.string.error_occurred, "")
                _backupStates[app.packageName] = BackupState.Error(message)
                withContext(Dispatchers.Main) {
                    showToast(context.getString(R.string.error_occurred, message))
                }
                delay(5000)
                if (_backupStates[app.packageName] is BackupState.Error) {
                    _backupStates[app.packageName] = BackupState.Idle
                }
            }
        }
    }

    fun clearErrorState(packageName: String) {
        if (_backupStates[packageName] is BackupState.Error) {
            _backupStates[packageName] = BackupState.Idle
        }
    }

    fun shareApk(context: Context, app: AppInfo) {
        val apksName = BackupStorage.buildFileName(app.appName, app.versionName, app.packageName, "apks")
        val apkName = BackupStorage.buildFileName(app.appName, app.versionName, app.packageName, "apk")

        // The backup may live in either the public or the app-private dir;
        // checking only the currently-writable one hid backups taken before
        // storage permission was later granted.
        val existing = BackupStorage.readableDirs(context)
            .flatMap { dir -> listOf(File(dir, apksName), File(dir, apkName)) }
            .filter { it.isFile }
            .maxByOrNull { it.lastModified() }

        if (existing == null) {
            showToast(context.getString(R.string.please_backup_first))
            return
        }
        shareFile(context, existing)
    }

    fun shareBackupFile(context: Context, backupFile: BackupFileInfo) {
        shareFile(context, backupFile.file)
    }

    private fun shareFile(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            // apks/apkm/xapk are installer packages; sending them as zip makes
            // the receiving app treat them as non-installable.
            val mimeType = "application/vnd.android.package-archive"

            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(intent, context.getString(R.string.share_action)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Log.d(TAG, "Sharing file: ${file.name}")
        } catch (e: Exception) {
            Log.e(TAG, "Share error: ${e.message}", e)
            showToast(context.getString(R.string.share_error, e.message ?: ""))
        }
    }

    fun deleteBackupFile(context: Context, backupFile: BackupFileInfo) {
        try {
            if (backupFile.file.delete()) {
                _installStates.remove(backupFile.fileName)
                loadBackupFiles()
                showToast(context.getString(R.string.delete_success_toast))
            } else {
                showToast(context.getString(R.string.delete_failed))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Delete error: ${e.message}")
            showToast(context.getString(R.string.error_occurred, e.message ?: ""))
        }
    }

    fun loadBackupFiles() {
        val context = appContext ?: run {
            Log.w(TAG, "loadBackupFiles called before context was set")
            return
        }

        loadBackupJob?.cancel()
        loadBackupJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                BackupStorage.cleanupTempFiles(context)

                val writableDir = BackupStorage.resolveWritableDir(context)
                val dirPath = writableDir?.absolutePath.orEmpty()

                val dirs = BackupStorage.readableDirs(context)
                if (dirs.isEmpty()) {
                    withContext(Dispatchers.Main) {
                        backupDirPath = dirPath
                        backupFiles = emptyList()
                    }
                    return@launch
                }

                val found = mutableListOf<BackupFileInfo>()

                dirs.forEach { dir ->
                    val files = dir.listFiles { file ->
                        file.isFile && (
                                file.name.endsWith(".apk", ignoreCase = true) ||
                                        file.name.endsWith(".apks", ignoreCase = true) ||
                                        file.name.endsWith(".apkm", ignoreCase = true) ||
                                        file.name.endsWith(".xapk", ignoreCase = true)
                                )
                    } ?: return@forEach

                    files.forEach { file ->
                        if (file.length() <= 0L) return@forEach
                        val parsed = BackupStorage.parseFileName(file.name)
                        found.add(
                            BackupFileInfo(
                                fileName = file.name,
                                appName = parsed.appName,
                                versionName = parsed.versionName,
                                packageName = parsed.packageName,
                                fileSize = file.length(),
                                lastModified = file.lastModified(),
                                file = file
                            )
                        )
                    }
                }

                // The same package can appear in both the public and the private
                // dir; keep only the newest copy of each version.
                val sorted = found
                    .groupBy { info ->
                        if (info.packageName.isNotBlank()) {
                            "${info.packageName}|${info.versionName}"
                        } else {
                            "${info.fileName}|${info.file.parentFile?.absolutePath}"
                        }
                    }
                    .map { (_, group) -> group.maxByOrNull { it.lastModified }!! }
                    .sortedByDescending { it.lastModified }

                withContext(Dispatchers.Main) {
                    backupDirPath = dirPath
                    backupFiles = sorted
                }
                Log.d(TAG, "Loaded ${sorted.size} backup files from ${dirs.size} dir(s)")
            } catch (e: Exception) {
                Log.e(TAG, "Load backup files failed: ${e.message}", e)
                withContext(Dispatchers.Main) { backupFiles = emptyList() }
            }
        }
    }

    private fun contextString(resId: Int): String = appContext?.getString(resId) ?: ""

    override fun onCleared() {
        super.onCleared()
        loadBackupJob?.cancel()
        _backupStates.clear()
        _installStates.clear()
        installAttempts.clear()
        finishedInstalls.clear()
        handledSessions.clear()
        lastUnmatchedReport = null
        pendingInstallFile = null
        pendingExternal = null
        externalFile = null
        externalInstall = null
        appContext = null
        Log.d(TAG, "ViewModel cleared")
    }
}