package com.devqissy.backapp.util

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.devqissy.backapp.R
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Installs APKs and split archives (apks/apkm/xapk/zip) via PackageInstaller.
 *
 * Things this implementation deliberately does:
 *  1) Streams straight into the install session (no intermediate copy) and
 *     counts bytes so we can detect truncation.
 *  2) Writes base.apk first — split installs fail with MISSING_SPLIT otherwise.
 *  3) Uses an explicit, mutable PendingIntent with a unique requestCode per
 *     install.
 *  4) Validates only what's certain (non-empty, ZIP signature). Anything
 *     stricter risks rejecting a valid file; the system does the real check.
 *  5) Abandons the session on failure and maps system error codes to user
 *     messages.
 */
object ApkInstaller {

    private const val TAG = "ApkInstaller"

    const val ACTION_INSTALL_COMPLETE = "com.devqissy.backapp.INSTALL_COMPLETE"
    const val EXTRA_INSTALL_KEY = "com.devqissy.backapp.extra.INSTALL_KEY"

    private const val BUFFER_SIZE = 256 * 1024
    private const val PROGRESS_STEP = 0.01f

    private val ARCHIVE_EXTENSIONS = listOf(".apks", ".apkm", ".xapk", ".zip")

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ApkInstallerThread").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val requestCode = AtomicInteger(4000)

    fun installApk(
        context: Context,
        apkFile: File,
        installKey: String,
        onProgress: (Float, String) -> Unit = { _, _ -> },
        onError: (String) -> Unit = {}
    ) {
        val appContext = context.applicationContext
        executor.execute {
            try {
                performInstall(appContext, apkFile, installKey, onProgress, onError)
            } catch (t: Throwable) {
                Log.e(TAG, "Unexpected install failure for ${apkFile.name}", t)
                postError(appContext, onError, describeThrowable(appContext, t))
            }
        }
    }

    fun isArchive(fileName: String): Boolean =
        ARCHIVE_EXTENSIONS.any { fileName.endsWith(it, ignoreCase = true) }

    private fun performInstall(
        context: Context,
        file: File,
        installKey: String,
        onProgress: (Float, String) -> Unit,
        onError: (String) -> Unit
    ) {
        var sessionId = -1

        try {
            postProgress(context, onProgress, 0.03f, R.string.install_starting)

            if (!file.isFile || file.length() <= 0L) {
                throw IOException(context.getString(R.string.file_corrupted))
            }

            if (!canInstallPackages(context)) {
                throw SecurityException(context.getString(R.string.install_permission_missing))
            }

            if (!looksLikeZip(file)) {
                throw IOException(context.getString(R.string.install_corrupted_file))
            }

            val archive = isArchive(file.name)
            val packageInstaller = context.packageManager.packageInstaller

            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply {
                setInstallerPackageName(context.packageName)
            }

            sessionId = packageInstaller.createSession(params)
            Log.d(TAG, "Created session $sessionId for ${file.name} (archive=$archive)")

            packageInstaller.openSession(sessionId).use { session ->
                if (archive) {
                    writeSplitArchive(context, session, file, onProgress)
                } else {
                    writeSingleApk(context, session, file, onProgress)
                }

                postProgress(context, onProgress, 0.9f, R.string.install_committing)

                val pendingIntent = createResultPendingIntent(context, installKey)
                session.commit(pendingIntent.intentSender)
            }

            postProgress(context, onProgress, 0.95f, R.string.install_waiting_system)
            Log.d(TAG, "Session $sessionId committed")
        } catch (t: Throwable) {
            Log.e(TAG, "Install failed for ${file.name}", t)
            if (sessionId >= 0) {
                runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
            }
            postError(context, onError, describeThrowable(context, t))
        }
    }

    private fun canInstallPackages(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    // Cheap and decisive: the file must begin with a ZIP signature.
    private fun looksLikeZip(file: File): Boolean {
        return try {
            FileInputStream(file).use { input ->
                val header = ByteArray(4)
                val read = input.read(header)
                read == 4 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte() &&
                        ((header[2] == 3.toByte() && header[3] == 4.toByte()) ||
                                (header[2] == 5.toByte() && header[3] == 6.toByte()) ||
                                (header[2] == 7.toByte() && header[3] == 8.toByte()))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Header check failed for ${file.name}: ${e.message}")
            false
        }
    }

    private fun writeSingleApk(
        context: Context,
        session: PackageInstaller.Session,
        apkFile: File,
        onProgress: (Float, String) -> Unit
    ) {
        postProgress(context, onProgress, 0.15f, R.string.install_writing_apk)

        val total = apkFile.length()
        var copied = 0L
        var lastProgress = -1f

        session.openWrite("base.apk", 0, total).use { output ->
            FileInputStream(apkFile).use { input ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    copied += read

                    val progress = 0.15f + 0.7f * (copied.toFloat() / total.toFloat())
                    if (progress - lastProgress >= PROGRESS_STEP) {
                        lastProgress = progress
                        val percent = ((copied * 100) / total).toInt().coerceIn(0, 100)
                        postProgress(
                            context,
                            onProgress,
                            progress,
                            context.getString(R.string.install_copying_file, percent)
                        )
                    }
                }
            }
            session.fsync(output)
        }

        if (copied != total) {
            throw IOException(context.getString(R.string.file_corrupted))
        }
    }

    private data class ApkEntry(val entry: ZipEntry, val isBase: Boolean)

    private fun writeSplitArchive(
        context: Context,
        session: PackageInstaller.Session,
        apksFile: File,
        onProgress: (Float, String) -> Unit
    ) {
        postProgress(context, onProgress, 0.08f, R.string.install_extracting_archive)

        ZipFile(apksFile).use { zip ->
            val apkEntries = mutableListOf<ApkEntry>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val name = entry.name
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                if (name.startsWith("__MACOSX/") || name.contains("/._")) continue
                if (entry.size <= 0L) continue
                apkEntries.add(ApkEntry(entry, isBaseEntry(name)))
            }

            if (apkEntries.isEmpty()) {
                throw IOException(context.getString(R.string.install_no_apk_in_archive))
            }

            // base.apk must be written first or the system treats the install
            // as a set of orphaned splits.
            apkEntries.sortWith(
                compareByDescending<ApkEntry> { it.isBase }
                    .thenBy { it.entry.name }
            )

            if (apkEntries.none { it.isBase } && apkEntries.size > 1) {
                Log.w(TAG, "No base entry found by name in ${apksFile.name}; using largest entry")
            }

            val totalSize = apkEntries.sumOf { it.entry.size }.coerceAtLeast(1L)
            var copied = 0L
            var lastProgress = -1f
            val usedNames = HashSet<String>()

            apkEntries.forEachIndexed { index, apkEntry ->
                val rawName = apkEntry.entry.name
                val entryName = if (index == 0 && apkEntry.isBase) {
                    usedNames.add("base.apk")
                    "base.apk"
                } else {
                    uniqueEntryName(sanitizeEntryName(rawName, apkEntry.isBase), usedNames)
                }

                session.openWrite(entryName, 0, apkEntry.entry.size).use { output ->
                    zip.getInputStream(apkEntry.entry).use { input ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var entryBytes = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            copied += read
                            entryBytes += read

                            val progress = 0.1f + 0.78f * (copied.toFloat() / totalSize)
                            if (progress - lastProgress >= PROGRESS_STEP) {
                                lastProgress = progress
                                postProgress(
                                    context,
                                    onProgress,
                                    progress,
                                    context.getString(R.string.install_staging_file, entryName)
                                )
                            }
                        }
                        if (entryBytes != apkEntry.entry.size) {
                            throw IOException(context.getString(R.string.install_corrupted_file))
                        }
                    }
                    session.fsync(output)
                }
            }

            Log.d(TAG, "Staged ${apkEntries.size} apk(s) from ${apksFile.name}")
        }
    }

    private fun isBaseEntry(entryName: String): Boolean {
        val name = entryName.substringAfterLast('/').lowercase()
        if (name == "base.apk" || name == "base-master.apk") return true
        val looksLikeSplit = name.contains("split") || name.contains("config") ||
                name.contains("master_") || name.contains(".config.")
        return name.startsWith("base") && !looksLikeSplit
    }

    private fun sanitizeEntryName(rawName: String, isBase: Boolean): String {
        val baseName = rawName.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = baseName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return when {
            cleaned.endsWith(".apk", ignoreCase = true) && cleaned.length > 4 -> cleaned
            isBase -> "base.apk"
            else -> "split_${cleaned.ifBlank { "unnamed" }}.apk"
        }
    }

    private fun uniqueEntryName(name: String, used: MutableSet<String>): String {
        if (used.add(name)) return name
        val base = name.removeSuffix(".apk")
        var index = 2
        while (true) {
            val candidate = "${base}_$index.apk"
            if (used.add(candidate)) return candidate
            index++
        }
    }

    private fun createResultPendingIntent(context: Context, installKey: String): PendingIntent {
        val intent = Intent(ACTION_INSTALL_COMPLETE).apply {
            setClassName(context.packageName, InstallResultReceiver::class.java.name)
            setPackage(context.packageName)
            putExtra(EXTRA_INSTALL_KEY, installKey)
        }

        // Since Android 12 mutability is mandatory, and the PendingIntent must
        // be mutable so the system can fill in the confirm/result intents.
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags = flags or PendingIntent.FLAG_MUTABLE
        }

        return PendingIntent.getBroadcast(
            context,
            requestCode.incrementAndGet(),
            intent,
            flags
        )
    }

    private fun describeThrowable(context: Context, t: Throwable): String {
        val message = t.message?.takeIf { it.isNotBlank() }
        return when (t) {
            is SecurityException -> message ?: context.getString(R.string.install_permission_missing)
            is IOException -> message ?: context.getString(R.string.install_corrupted_file)
            else -> message ?: context.getString(R.string.install_failed_unknown)
        }
    }

    private fun postProgress(
        context: Context,
        onProgress: (Float, String) -> Unit,
        progress: Float,
        message: String
    ) {
        mainHandler.post { onProgress(progress.coerceIn(0f, 1f), message) }
    }

    private fun postProgress(
        context: Context,
        onProgress: (Float, String) -> Unit,
        progress: Float,
        messageRes: Int
    ) {
        postProgress(context, onProgress, progress, context.getString(messageRes))
    }

    private fun postError(context: Context, onError: (String) -> Unit, message: String) {
        mainHandler.post { onError(message) }
    }

    // Status code alone loses detail (e.g. MISSING_SPLIT vs a generic
    // INVALID), so the raw system message is checked first.
    private fun statusToMessage(context: Context, status: Int, rawMessage: String?): String {
        val detail = rawMessage?.trim()?.takeIf { it.isNotEmpty() }
        val upper = detail?.uppercase().orEmpty()

        when {
            upper.contains("MISSING_SPLIT") ->
                return context.getString(R.string.install_failed_missing_split)

            upper.contains("INSTALL_FAILED_USER_RESTRICTED") ->
                return context.getString(R.string.install_failed_user_restricted)

            upper.contains("INSTALL_FAILED_TEST_ONLY") ->
                return context.getString(R.string.install_failed_test_only)

            upper.contains("INSTALL_FAILED_NO_MATCHING_ABIS") ||
                    upper.contains("INSTALL_FAILED_CPU_ABI_INCOMPATIBLE") ->
                return context.getString(R.string.install_failed_incompatible)

            upper.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE") ||
                    upper.contains("INSTALL_FAILED_ALREADY_EXISTS") ||
                    upper.contains("INSTALL_FAILED_VERSION_DOWNGRADE") ||
                    upper.contains("INSTALL_FAILED_DUPLICATE_PERMISSION") ->
                return context.getString(R.string.install_failed_conflict)

            upper.contains("INSTALL_FAILED_INSUFFICIENT_STORAGE") ->
                return context.getString(R.string.install_failed_storage)

            upper.contains("INSTALL_PARSE_FAILED") ||
                    upper.contains("INSTALL_FAILED_INVALID_APK") ->
                return context.getString(R.string.install_corrupted_file)

            upper.contains("INSTALL_FAILED_OLDER_SDK") ->
                return context.getString(R.string.install_failed_incompatible)
        }

        val base = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> context.getString(R.string.install_cancelled)
            PackageInstaller.STATUS_FAILURE_BLOCKED -> context.getString(R.string.install_failed_blocked)
            PackageInstaller.STATUS_FAILURE_CONFLICT -> context.getString(R.string.install_failed_conflict)
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> context.getString(R.string.install_failed_incompatible)
            PackageInstaller.STATUS_FAILURE_INVALID -> context.getString(R.string.install_corrupted_file)
            PackageInstaller.STATUS_FAILURE_STORAGE -> context.getString(R.string.install_failed_storage)
            else -> context.getString(R.string.install_failed_unknown)
        }

        return if (detail == null) base else "$base ($detail)"
    }

    /**
     * Registered in the manifest and invoked via an explicit PendingIntent,
     * so the result reaches the UI (or a toast) even when no activity is open.
     */
    class InstallResultReceiver : BroadcastReceiver() {

        // A session has exactly one final result, but the system sometimes
        // redelivers the same broadcast (abandoned session, re-delivered
        // PendingIntent). This set ensures we report each outcome once.
        private val reportedResults: MutableSet<String> =
            java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

        override fun onReceive(context: Context, intent: Intent) {
            val appContext = context.applicationContext
            val installKey = intent.getStringExtra(EXTRA_INSTALL_KEY).orEmpty()
            val sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)

            // Some broadcasts (e.g. for abandoned sessions) carry no status.
            // They used to be reported as "unknown error", which spammed the
            // user with extra toasts for a single operation.
            if (!intent.hasExtra(PackageInstaller.EXTRA_STATUS)) {
                Log.d(TAG, "Ignoring result broadcast without status (key=$installKey)")
                return
            }

            val status = intent.getIntExtra(
                PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE
            )
            val rawMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

            Log.d(
                TAG,
                "Install result: status=$status session=$sessionId key=$installKey msg=$rawMessage"
            )

            // Only final results are deduped; PendingUserAction is intermediate
            // and may legitimately repeat.
            if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
                val resultId = if (sessionId >= 0) "s:$sessionId" else "k:$installKey"
                if (!reportedResults.add(resultId)) {
                    Log.d(TAG, "Ignoring duplicate result for $resultId (status=$status)")
                    return
                }
                if (reportedResults.size > 512) reportedResults.clear()
            }

            when (status) {
                PackageInstaller.STATUS_SUCCESS -> {
                    InstallEventBus.emit(
                        InstallEventBus.InstallEvent.Success(installKey, sessionId)
                    )
                    toastIfNoUi(appContext, appContext.getString(R.string.install_success_single))
                }

                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    InstallEventBus.emit(
                        InstallEventBus.InstallEvent.PendingUserAction(installKey, sessionId)
                    )
                    val confirmIntent = extractConfirmIntent(intent)
                    if (confirmIntent == null) {
                        val message = appContext.getString(R.string.install_confirm_missing)
                        InstallEventBus.emit(
                            InstallEventBus.InstallEvent.Error(installKey, sessionId, message)
                        )
                        toastIfNoUi(appContext, message)
                        return
                    }
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { appContext.startActivity(confirmIntent) }
                        .onFailure { error ->
                            Log.e(TAG, "Could not open installer UI", error)
                            val message = appContext.getString(
                                R.string.install_confirm_open_failed,
                                error.message ?: ""
                            )
                            InstallEventBus.emit(
                                InstallEventBus.InstallEvent.Error(installKey, sessionId, message)
                            )
                            toastIfNoUi(appContext, message)
                        }
                }

                // User-initiated cancel: not an error, reported as its own
                // event so the UI doesn't flash an error state.
                PackageInstaller.STATUS_FAILURE_ABORTED -> {
                    InstallEventBus.emit(
                        InstallEventBus.InstallEvent.Cancelled(installKey, sessionId)
                    )
                    toastIfNoUi(appContext, appContext.getString(R.string.install_cancelled))
                }

                else -> {
                    val message = statusToMessage(appContext, status, rawMessage)
                    InstallEventBus.emit(
                        InstallEventBus.InstallEvent.Error(installKey, sessionId, message)
                    )
                    toastIfNoUi(appContext, message)
                }
            }
        }

        @Suppress("DEPRECATION")
        private fun extractConfirmIntent(intent: Intent): Intent? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                intent.getParcelableExtra(Intent.EXTRA_INTENT)
            }
        }

        // A live ViewModel already surfaces this message; toasting here too
        // would show the user two reports for the same event.
        private fun toastIfNoUi(context: Context, message: String) {
            if (InstallEventBus.hasActiveCollector) return
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
}