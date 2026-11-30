package com.devqissy.backapp.model

import java.io.File

data class BackupFileInfo(
    val fileName: String,
    val appName: String,
    val versionName: String,
    val packageName: String,
    val fileSize: Long,
    val lastModified: Long,
    val file: File
) {
    val isSplitArchive: Boolean
        get() = file.name.endsWith(".apks", ignoreCase = true) ||
                file.name.endsWith(".apkm", ignoreCase = true) ||
                file.name.endsWith(".xapk", ignoreCase = true)
}
