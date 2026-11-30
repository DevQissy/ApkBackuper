package com.devqissy.backapp.model

data class AppInfo(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val sourceDir: String?,
    val isSystemApp: Boolean,
    val splitSourceDirs: List<String> = emptyList(),
    val splitCount: Int = 0
) {
    val hasSplits: Boolean get() = splitSourceDirs.isNotEmpty()
}
