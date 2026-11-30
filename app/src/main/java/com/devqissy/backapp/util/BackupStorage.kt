package com.devqissy.backapp.util

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.util.Log
import java.io.File

/**
 * Central place for backup storage paths and file naming.
 *
 * Two problems this exists to solve:
 *  - Writing only to Download/BackApp fails on Android 11+ without
 *    MANAGE_EXTERNAL_STORAGE, so we fall back to the app-private dir.
 *  - The old "name_version" scheme let two apps with the same display name
 *    overwrite each other's backups; the package name is now part of the
 *    file name.
 */
object BackupStorage {

    private const val TAG = "BackupStorage"

    const val DIR_NAME = "BackApp"

    private val INVALID_CHARS = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]")
    private val MULTI_SPACE = Regex("\\s+")

    private const val MIN_FREE_SPACE_MARGIN = 32L * 1024 * 1024

    @Volatile
    private var cachedDir: File? = null

    fun publicBackupDir(): File = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        DIR_NAME
    )

    fun privateBackupDir(context: Context): File? =
        try {
            context.getExternalFilesDir(DIR_NAME)
        } catch (e: Exception) {
            Log.w(TAG, "privateBackupDir failed: ${e.message}")
            null
        }

    /**
     * Prefer the public dir so the user can reach the files; fall back to the
     * private dir when we lack permission.
     *
     * The public dir is re-checked on every call. Earlier we cached the private
     * fallback and a later "all files" grant was ignored until app restart.
     */
    fun resolveWritableDir(context: Context): File? {
        ensureWritableDir(publicBackupDir())?.let { return it }

        cachedDir?.let { if (it.isDirectory && it.canWrite()) return it }

        val fallback = ensureWritableDir(privateBackupDir(context)) ?: return null
        cachedDir = fallback
        Log.d(TAG, "Using backup dir: ${fallback.absolutePath}")
        return fallback
    }

    private fun ensureWritableDir(dir: File?): File? {
        if (dir == null) return null
        return try {
            if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory) {
                Log.w(TAG, "Cannot create ${dir.absolutePath}")
                return null
            }
            if (!dir.isDirectory || !dir.canWrite()) {
                Log.w(TAG, "Not writable: ${dir.absolutePath}")
                return null
            }
            dir
        } catch (e: Exception) {
            Log.w(TAG, "Dir check failed for ${dir.absolutePath}: ${e.message}")
            null
        }
    }

    fun readableDirs(context: Context): List<File> =
        listOfNotNull(publicBackupDir(), privateBackupDir(context))
            .filter { it.isDirectory && it.canRead() }
            .distinctBy { it.absolutePath }

    fun availableBytes(dir: File): Long = try {
        val stat = StatFs(dir.absolutePath)
        stat.availableBlocksLong * stat.blockSizeLong
    } catch (e: Exception) {
        Log.w(TAG, "StatFs failed: ${e.message}")
        -1L
    }

    fun hasEnoughSpace(dir: File, neededBytes: Long): Boolean {
        val available = availableBytes(dir)
        if (available < 0L) return true // StatFs failed — don't block the backup on that.
        return available > neededBytes + MIN_FREE_SPACE_MARGIN
    }

    fun sanitizeSegment(value: String, fallback: String, maxLength: Int = 60): String {
        val cleaned = value
            .replace(INVALID_CHARS, "_")
            .replace(MULTI_SPACE, " ")
            .trim()
            .trim('.', ' ')
            .take(maxLength)
            .trim('.', ' ')
        return cleaned.ifBlank { fallback }
    }

    // Fixed marker so a package name that itself contains underscores still
    // parses unambiguously.
    private const val PKG_MARKER = "__pkg_"

    fun buildFileName(
        appName: String,
        versionName: String,
        packageName: String,
        extension: String
    ): String {
        val name = sanitizeSegment(appName, packageName, maxLength = 40)
        val version = sanitizeSegment(versionName, "unknown", maxLength = 24)
        val pkg = sanitizeSegment(packageName, "package", maxLength = 80)
        return "${name}_${version}$PKG_MARKER${pkg}.$extension"
    }

    data class ParsedName(
        val appName: String,
        val versionName: String,
        val packageName: String
    )

    /**
     * Parses both the current "name_version__pkg_pkg.apk" scheme and the
     * legacy "name_version.apk" one.
     */
    fun parseFileName(fileName: String): ParsedName {
        val stem = fileName.substringBeforeLast('.', fileName)

        if (stem.contains(PKG_MARKER)) {
            val pkg = stem.substringAfterLast(PKG_MARKER)
            val head = stem.substringBeforeLast(PKG_MARKER)
            val separator = head.lastIndexOf('_')
            val appName = if (separator > 0) head.substring(0, separator) else head
            val version = if (separator > 0) head.substring(separator + 1) else "Unknown"
            return ParsedName(
                appName = appName.ifBlank { pkg },
                versionName = version.ifBlank { "Unknown" },
                packageName = pkg
            )
        }

        val parts = stem.split('_').filter { it.isNotEmpty() }
        return when {
            parts.size >= 2 -> ParsedName(
                appName = parts.dropLast(1).joinToString("_"),
                versionName = parts.last(),
                packageName = ""
            )
            else -> ParsedName(
                appName = stem.ifBlank { fileName },
                versionName = "Unknown",
                packageName = ""
            )
        }
    }

    // Only touch .tmp files older than 10 minutes, so an in-progress backup
    // that is still writing its temp file isn't deleted.
    fun cleanupTempFiles(context: Context) {
        val threshold = System.currentTimeMillis() - 10 * 60 * 1000L
        readableDirs(context).forEach { dir ->
            runCatching {
                dir.listFiles { f -> f.isFile && f.name.endsWith(".tmp", true) }
                    ?.forEach { stale ->
                        if (stale.lastModified() < threshold && stale.delete()) {
                            Log.d(TAG, "Removed stale temp: ${stale.name}")
                        }
                    }
            }
        }
    }
}