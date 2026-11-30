package com.devqissy.backapp.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.devqissy.backapp.R
import com.devqissy.backapp.model.AppFilter
import com.devqissy.backapp.model.AppInfo
import com.devqissy.backapp.model.BackupState
import com.devqissy.backapp.ui.theme.GlassColors
import com.devqissy.backapp.ui.theme.glassColors
import com.devqissy.backapp.viewmodel.AppBackupViewModel
import com.devqissy.backapp.viewmodel.InstallState

enum class PermissionStep {
    NONE,
    INSTALL_PERMISSION,
    STORAGE_PERMISSION,
    COMPLETED
}

@Composable
fun GlassSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    glassColors: GlassColors,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            glassColors.surfaceGlassLighter,
                            glassColors.surfaceGlass,
                            glassColors.surfaceGlassLighter
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    color = if (isFocused) glassColors.borderFocused else glassColors.borderGlass,
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = if (isFocused) glassColors.accent else glassColors.textTertiary,
                modifier = Modifier.size(20.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            BasicTextField(
                value = query,
                onValueChange = {
                    onQueryChange(it)
                    isFocused = it.isNotEmpty()
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = glassColors.textPrimary
                ),
                cursorBrush = SolidColor(glassColors.accent),
                decorationBox = { innerTextField ->
                    Box {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.search_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = glassColors.textTertiary
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier.weight(1f)
            )

            if (query.isNotEmpty()) {
                IconButton(
                    onClick = {
                        onQueryChange("")
                        isFocused = false
                    },
                    modifier = Modifier.size(20.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.clear_search),
                        tint = glassColors.textTertiary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun GlassPathBar(
    path: String,
    glassColors: GlassColors,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            glassColors.surfaceGlassLighter,
                            glassColors.surfaceGlass,
                            glassColors.surfaceGlassLighter
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    color = glassColors.successColor.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Folder,
                contentDescription = null,
                tint = glassColors.successColor.copy(alpha = 0.8f),
                modifier = Modifier.size(20.dp)
            )

            Spacer(modifier = Modifier.width(12.dp))

            Text(
                text = path,
                style = MaterialTheme.typography.bodyMedium,
                color = glassColors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun GlassChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    glassColors: GlassColors,
    modifier: Modifier = Modifier,
    isBackupChip: Boolean = false,
    hasNewBackup: Boolean = false
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) {
            if (isBackupChip) glassColors.successColor.copy(alpha = 0.15f)
            else glassColors.primaryGlass
        } else {
            glassColors.surfaceGlassLight
        },
        border = if (selected) {
            androidx.compose.foundation.BorderStroke(
                1.dp,
                if (isBackupChip) glassColors.successColor.copy(alpha = 0.3f)
                else glassColors.accent.copy(alpha = 0.3f)
            )
        } else {
            androidx.compose.foundation.BorderStroke(1.dp, glassColors.borderGlass)
        },
        onClick = onClick
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) {
                    if (isBackupChip) glassColors.successColor
                    else glassColors.accent
                } else {
                    glassColors.textSecondary
                },
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false
            )

            if (hasNewBackup && !selected) {
                Surface(
                    modifier = Modifier
                        .size(8.dp)
                        .align(Alignment.TopEnd)
                        .offset(x = 6.dp, y = (-6).dp),
                    shape = RoundedCornerShape(4.dp),
                    color = glassColors.successColor
                ) {}
            }
        }
    }
}

@Composable
fun GlassTopBar(
    onHelpClick: () -> Unit,
    onSupportClick: () -> Unit,
    onRateClick: () -> Unit,
    glassColors: GlassColors,
    modifier: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        glassColors.surfaceGlass,
                        glassColors.surfaceGlassLighter,
                        Color.Transparent
                    )
                )
            )
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = stringResource(R.string.app_name),
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = glassColors.textPrimary,
            modifier = Modifier.weight(1f)
        )

        Box {
            IconButton(onClick = { showMenu = true }) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.menu_more),
                    tint = glassColors.textSecondary
                )
            }

            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_help)) },
                    onClick = {
                        showMenu = false
                        onHelpClick()
                    }
                )

                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_support)) },
                    onClick = {
                        showMenu = false
                        onSupportClick()
                    }
                )

                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_rate)) },
                    onClick = {
                        showMenu = false
                        onRateClick()
                    }
                )
            }
        }
    }
}

@Composable
fun GlassDivider(
    glassColors: GlassColors,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        glassColors.borderGlass,
                        Color.Transparent
                    )
                )
            )
    )
}

@Composable
private fun HelpSection(
    icon: ImageVector,
    title: String,
    description: String,
    glassColors: GlassColors,
    isWarning: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (isWarning) Color(0xFFFFB74D) else glassColors.accent,
            modifier = Modifier.size(20.dp)
        )

        Spacer(modifier = Modifier.width(10.dp))

        Column {
            Text(
                text = title,
                color = glassColors.textPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                color = glassColors.textSecondary,
                fontSize = 13.sp,
                lineHeight = 20.sp
            )
        }
    }
}

private fun openMyketForRating(context: android.content.Context) {
    try {
        val packageName = context.packageName
        val myketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("myket://comment?id=$packageName"))
        context.startActivity(myketIntent)
    } catch (e: Exception) {
        try {
            val fallbackIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://myket.ir/app/${context.packageName}")
            )
            context.startActivity(fallbackIntent)
        } catch (e2: Exception) {
            Toast.makeText(context, context.getString(R.string.rate_myket_not_installed), Toast.LENGTH_SHORT).show()
        }
    }
}

fun openUnknownSourcesSettings(context: android.content.Context): Boolean {
    fun launch(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: Exception) {
        Log.w("AppBackuper", "Cannot open settings: ${e.message}")
        false
    }

    return launch(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    ) || launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)) ||
            launch(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppBackupScreen(
    modifier: Modifier = Modifier,
    viewModel: AppBackupViewModel
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val glassColors = glassColors(isDark)

    LaunchedEffect(Unit) {
        viewModel.setContext(context)
    }

    LaunchedEffect(Unit) {
        viewModel.toastMessage.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    var currentPermissionStep by remember { mutableStateOf(PermissionStep.NONE) }

    var appFilter by remember { mutableStateOf(AppFilter.ALL) }
    val backupStates = viewModel.backupStates
    val externalInstall = viewModel.externalInstall
    var showHelpDialog by remember { mutableStateOf(false) }
    var showSupportDialog by remember { mutableStateOf(false) }
    var showRateDialog by remember { mutableStateOf(false) }
    var showInstallPermissionDialog by remember { mutableStateOf(false) }
    var hasNewBackup by remember { mutableStateOf(false) }
    var previousBackupCount by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        viewModel.installPermissionRequests.collect {
            showInstallPermissionDialog = true
        }
    }

    BackHandler(enabled = true) {
        when {
            currentPermissionStep == PermissionStep.INSTALL_PERMISSION ||
                    currentPermissionStep == PermissionStep.STORAGE_PERMISSION -> {
                (context as? android.app.Activity)?.finish()
            }
            viewModel.isMultiSelectMode -> {
                viewModel.exitMultiSelectMode()
            }
            else -> {
                (context as? android.app.Activity)?.finish()
            }
        }
    }

    var storagePermissionRequestId by remember { mutableStateOf(0) }
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { storagePermissionRequestId++ }

    fun requestLegacyStoragePermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return false
        val needed = arrayOf(
            android.Manifest.permission.READ_EXTERNAL_STORAGE,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        ).filter {
            context.checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (needed.isEmpty()) return false
        return try {
            storagePermissionLauncher.launch(needed.toTypedArray())
            true
        } catch (e: Exception) {
            Log.w("AppBackuper", "Cannot request storage permission: ${e.message}")
            false
        }
    }

    fun openPermissionSettings() {
        fun launch(intent: Intent): Boolean = try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w("AppBackuper", "Cannot open settings: ${e.message}")
            false
        }

        val opened = when (currentPermissionStep) {
            PermissionStep.INSTALL_PERMISSION -> openUnknownSourcesSettings(context)

            PermissionStep.STORAGE_PERMISSION -> {
                if (requestLegacyStoragePermission()) {
                    return
                }
                val appSpecific = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                val allFiles = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    launch(appSpecific) || launch(allFiles)
                } else {
                    launch(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                    )
                }
            }

            else -> false
        }

        if (!opened) {
            Toast.makeText(
                context,
                context.getString(R.string.permission_settings_unavailable),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    var legacyStorageAsked by remember { mutableStateOf(false) }

    var storageSkipped by remember { mutableStateOf(false) }

    fun checkPermissionsInOrder() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!context.packageManager.canRequestPackageInstalls()) {
                currentPermissionStep = PermissionStep.INSTALL_PERMISSION
                return
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager() && !storageSkipped) {
                currentPermissionStep = PermissionStep.STORAGE_PERMISSION
                return
            }
        } else {
            val granted = arrayOf(
                android.Manifest.permission.READ_EXTERNAL_STORAGE,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ).all {
                context.checkSelfPermission(it) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            if (!granted && !storageSkipped) {
                currentPermissionStep = PermissionStep.STORAGE_PERMISSION
                if (!legacyStorageAsked) {
                    legacyStorageAsked = true
                    requestLegacyStoragePermission()
                }
                return
            }
        }

        currentPermissionStep = PermissionStep.COMPLETED
        viewModel.loadApps(context)
    }

    DisposableEffect(context) {
        val activity = context as? android.app.Activity
        val listener = object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: android.app.Activity) {
                if (currentPermissionStep != PermissionStep.COMPLETED &&
                    currentPermissionStep != PermissionStep.NONE) {
                    checkPermissionsInOrder()
                }
                // The user may have gone to settings to grant install
                // permission; resume the install we parked earlier.
                if (viewModel.hasPendingInstall() &&
                    context.packageManager.canRequestPackageInstalls()
                ) {
                    showInstallPermissionDialog = false
                    viewModel.resumePendingInstall(context)
                }
            }
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivityStopped(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
            override fun onActivityStarted(activity: android.app.Activity) {}
        }
        activity?.application?.registerActivityLifecycleCallbacks(listener)
        onDispose {
            activity?.application?.unregisterActivityLifecycleCallbacks(listener)
        }
    }

    LaunchedEffect(Unit) {
        checkPermissionsInOrder()
    }

    LaunchedEffect(storagePermissionRequestId) {
        if (storagePermissionRequestId > 0) checkPermissionsInOrder()
    }

    LaunchedEffect(viewModel.backupFiles.size) {
        if (viewModel.backupFiles.size > previousBackupCount && previousBackupCount > 0) {
            hasNewBackup = true
        }
        previousBackupCount = viewModel.backupFiles.size
    }

    if (currentPermissionStep == PermissionStep.INSTALL_PERMISSION) {
        AlertDialog(
            onDismissRequest = {
                (context as? android.app.Activity)?.finish()
            },
            containerColor = glassColors.surfaceGlass.copy(alpha = 0.95f),
            shape = RoundedCornerShape(24.dp),
            properties = DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = false
            ),
            title = {
                Text(
                    stringResource(R.string.permission_install_title),
                    color = glassColors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.permission_install_message),
                    color = glassColors.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 22.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { openPermissionSettings() }) {
                    Text(
                        stringResource(R.string.permission_settings_button),
                        color = glassColors.accent,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            dismissButton = null
        )
    }

    if (currentPermissionStep == PermissionStep.STORAGE_PERMISSION &&
        externalInstall == null && !showInstallPermissionDialog
    ) {
        AlertDialog(
            onDismissRequest = {
                (context as? android.app.Activity)?.finish()
            },
            containerColor = glassColors.surfaceGlass.copy(alpha = 0.95f),
            shape = RoundedCornerShape(24.dp),
            properties = DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = false
            ),
            title = {
                Text(
                    stringResource(R.string.permission_storage_title),
                    color = glassColors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.permission_storage_message),
                    color = glassColors.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 22.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { openPermissionSettings() }) {
                    Text(
                        stringResource(R.string.permission_settings_button),
                        color = glassColors.accent,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        storageSkipped = true
                        checkPermissionsInOrder()
                    }
                ) {
                    Text(
                        stringResource(R.string.permission_continue_without),
                        color = glassColors.textTertiary
                    )
                }
            }
        )
    }

    if (showInstallPermissionDialog) {
        AlertDialog(
            onDismissRequest = {
                showInstallPermissionDialog = false
                viewModel.cancelPendingInstall()
            },
            containerColor = glassColors.surfaceGlass.copy(alpha = 0.98f),
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    stringResource(R.string.install_permission_dialog_title),
                    color = glassColors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.install_permission_dialog_message),
                    color = glassColors.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 22.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showInstallPermissionDialog = false
                        if (!openUnknownSourcesSettings(context)) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.permission_settings_unavailable),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                ) {
                    Text(
                        stringResource(R.string.permission_settings_button),
                        color = glassColors.accent,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showInstallPermissionDialog = false
                        viewModel.cancelPendingInstall()
                    }
                ) {
                    Text(
                        stringResource(R.string.delete_cancel),
                        color = glassColors.textTertiary
                    )
                }
            }
        )
    }

    if (externalInstall != null) {
        val state = externalInstall.state
        val busy = state is InstallState.Preparing || state is InstallState.Installing
        AlertDialog(
            onDismissRequest = { if (!busy) viewModel.dismissExternalInstall() },
            containerColor = glassColors.surfaceGlass.copy(alpha = 0.98f),
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    stringResource(R.string.external_install_title),
                    color = glassColors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Column {
                    Text(
                        text = externalInstall.fileName.ifBlank {
                            stringResource(R.string.external_install_subtitle)
                        },
                        color = glassColors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    when (state) {
                        is InstallState.Preparing -> Text(
                            text = state.message,
                            color = glassColors.textSecondary,
                            fontSize = 12.sp
                        )

                        is InstallState.Installing -> {
                            LinearProgressIndicator(
                                progress = { state.progress },
                                modifier = Modifier.fillMaxWidth(),
                                color = glassColors.accent,
                                trackColor = glassColors.surfaceGlassLight
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = state.currentFile,
                                color = glassColors.textSecondary,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        is InstallState.Success -> Text(
                            text = state.message,
                            color = glassColors.successColor,
                            fontSize = 13.sp
                        )

                        is InstallState.Error -> Text(
                            text = state.message,
                            color = glassColors.errorColor,
                            fontSize = 13.sp
                        )

                        else -> Unit
                    }
                }
            },
            confirmButton = {
                if (!busy) {
                    TextButton(onClick = { viewModel.dismissExternalInstall() }) {
                        Text(
                            stringResource(R.string.help_confirm_button),
                            color = glassColors.accent,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        )
    }

    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            containerColor = glassColors.surfaceGlass.copy(alpha = 1f),
            shape = RoundedCornerShape(24.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(stringResource(R.string.help_title), color = glassColors.textPrimary, fontWeight = FontWeight.SemiBold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HelpSection(
                        icon = Icons.Default.Backup,
                        title = stringResource(R.string.help_section_backup_title),
                        description = stringResource(R.string.help_section_backup_desc),
                        glassColors = glassColors
                    )
                    HelpSection(
                        icon = Icons.Default.TouchApp,
                        title = stringResource(R.string.help_section_multi_title),
                        description = stringResource(R.string.help_section_multi_desc),
                        glassColors = glassColors
                    )
                    HelpSection(
                        icon = Icons.Default.FolderOpen,
                        title = stringResource(R.string.help_section_versions_title),
                        description = stringResource(R.string.help_section_versions_desc),
                        glassColors = glassColors
                    )
                    HelpSection(
                        icon = Icons.Default.Inventory2,
                        title = stringResource(R.string.help_section_format_title),
                        description = stringResource(R.string.help_section_format_desc),
                        glassColors = glassColors
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showHelpDialog = false }) {
                    Text(stringResource(R.string.help_confirm_button), color = glassColors.accent, fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    if (showSupportDialog) {
        AlertDialog(
            onDismissRequest = { showSupportDialog = false },
            containerColor = glassColors.surfaceGlass.copy(alpha = 1f),
            shape = RoundedCornerShape(24.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(stringResource(R.string.support_title), color = glassColors.textPrimary, fontWeight = FontWeight.SemiBold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.support_message),
                        color = glassColors.textSecondary,
                        fontSize = 14.sp,
                        lineHeight = 22.sp
                    )
                }
            },
            confirmButton = {
                val emailSubject = context.getString(R.string.support_email_subject)

                TextButton(
                    onClick = {
                        showSupportDialog = false
                        val intent = Intent(Intent.ACTION_SENDTO).apply {
                            data = Uri.parse("mailto:")
                            putExtra(Intent.EXTRA_EMAIL, arrayOf("dev.qissy@gmail.com"))
                            putExtra(Intent.EXTRA_SUBJECT, emailSubject)
                        }
                        context.startActivity(intent)
                    }
                ) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.support_continue_button), color = glassColors.accent, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSupportDialog = false }) {
                    Text(stringResource(R.string.support_cancel_button), color = glassColors.textTertiary)
                }
            }
        )
    }

    if (showRateDialog) {
        AlertDialog(
            onDismissRequest = { showRateDialog = false },
            containerColor = glassColors.surfaceGlass.copy(alpha = 1f),
            shape = RoundedCornerShape(24.dp),
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        stringResource(R.string.rate_dialog_title),
                        color = glassColors.textPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            text = {
                Text(
                    text = stringResource(R.string.rate_dialog_message),
                    color = glassColors.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 22.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRateDialog = false
                        openMyketForRating(context)
                    }
                ) {
                    Text(
                        stringResource(R.string.rate_confirm_button),
                        color = glassColors.accent,
                        fontWeight = FontWeight.Medium
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRateDialog = false }) {
                    Text(
                        stringResource(R.string.rate_cancel_button),
                        color = glassColors.textTertiary
                    )
                }
            }
        )
    }

    if (currentPermissionStep == PermissionStep.COMPLETED) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(
                    brush = Brush.verticalGradient(colors = glassColors.backgroundGradient)
                )
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                GlassTopBar(
                    onHelpClick = { showHelpDialog = true },
                    onSupportClick = { showSupportDialog = true },
                    onRateClick = { showRateDialog = true },
                    glassColors = glassColors
                )

                if (viewModel.isMultiSelectMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp)),
                            shape = RoundedCornerShape(12.dp),
                            color = glassColors.surfaceGlass,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                glassColors.borderGlass
                            ),
                            onClick = { viewModel.exitMultiSelectMode() }
                        ) {
                            Row(
                                modifier = Modifier
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.multi_select_cancel),
                                    color = glassColors.textSecondary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = if (viewModel.isBackingUpMultiple) {
                                glassColors.surfaceGlassLight
                            } else {
                                glassColors.accent.copy(alpha = 0.2f)
                            },
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (viewModel.isBackingUpMultiple) glassColors.borderGlass
                                else glassColors.accent.copy(alpha = 0.4f)
                            ),
                            onClick = {
                                if (!viewModel.isBackingUpMultiple && viewModel.selectedApps.isNotEmpty()) {
                                    viewModel.backupSelectedApps(context)
                                }
                            },
                            enabled = !viewModel.isBackingUpMultiple
                        ) {
                            Row(
                                modifier = Modifier
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                if (viewModel.isBackingUpMultiple) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = glassColors.accent
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (viewModel.isBackingUpMultiple) {
                                        stringResource(R.string.multi_select_backing_up)
                                    } else {
                                        "${stringResource(R.string.multi_select_backup)} (${viewModel.selectedApps.size})"
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (viewModel.isBackingUpMultiple) glassColors.textSecondary else glassColors.accent,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }

                    if (viewModel.isBackingUpMultiple) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.multi_select_backing_up),
                                fontSize = 11.sp,
                                color = glassColors.textTertiary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { viewModel.multiBackupProgress },
                                modifier = Modifier.fillMaxWidth(),
                                color = glassColors.accent,
                                trackColor = glassColors.surfaceGlass
                            )
                        }
                    }
                } else if (appFilter == AppFilter.BACKUPS) {
                    GlassPathBar(
                        path = viewModel.backupDirPath.ifBlank {
                            stringResource(R.string.backup_path)
                        },
                        glassColors = glassColors
                    )
                } else {
                    GlassSearchBar(
                        query = viewModel.searchQuery,
                        onQueryChange = { viewModel.filterApps(it) },
                        glassColors = glassColors
                    )
                }

                val allApps: List<AppInfo> = viewModel.filteredApps
                val userCount: Int = allApps.count { !it.isSystemApp }
                val sysCount: Int = allApps.count { it.isSystemApp }
                val allCount: Int = allApps.size
                val backupCount: Int = viewModel.backupFiles.size

                val displayApps: List<AppInfo> = when (appFilter) {
                    AppFilter.ALL -> allApps
                    AppFilter.USER -> allApps.filter { app: AppInfo -> !app.isSystemApp }
                    AppFilter.SYSTEM -> allApps.filter { app: AppInfo -> app.isSystemApp }
                    AppFilter.BACKUPS -> emptyList()
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GlassChip(
                        text = "${stringResource(R.string.chip_all)} $allCount",
                        selected = appFilter == AppFilter.ALL,
                        onClick = {
                            appFilter = AppFilter.ALL
                            if (viewModel.isMultiSelectMode) viewModel.exitMultiSelectMode()
                        },
                        glassColors = glassColors,
                        modifier = Modifier.weight(1f)
                    )

                    GlassChip(
                        text = "${stringResource(R.string.chip_user)} $userCount",
                        selected = appFilter == AppFilter.USER,
                        onClick = {
                            appFilter = AppFilter.USER
                            if (viewModel.isMultiSelectMode) viewModel.exitMultiSelectMode()
                        },
                        glassColors = glassColors,
                        modifier = Modifier.weight(1f)
                    )

                    GlassChip(
                        text = "${stringResource(R.string.chip_system)} $sysCount",
                        selected = appFilter == AppFilter.SYSTEM,
                        onClick = {
                            appFilter = AppFilter.SYSTEM
                            if (viewModel.isMultiSelectMode) viewModel.exitMultiSelectMode()
                        },
                        glassColors = glassColors,
                        modifier = Modifier.weight(1f)
                    )

                    GlassChip(
                        text = "${stringResource(R.string.chip_backups)} $backupCount",
                        selected = appFilter == AppFilter.BACKUPS,
                        onClick = {
                            appFilter = AppFilter.BACKUPS
                            hasNewBackup = false
                            viewModel.loadBackupFiles()
                            if (viewModel.isMultiSelectMode) viewModel.exitMultiSelectMode()
                        },
                        glassColors = glassColors,
                        modifier = Modifier.weight(1f),
                        isBackupChip = true,
                        hasNewBackup = hasNewBackup
                    )
                }

                GlassDivider(glassColors = glassColors, modifier = Modifier.padding(vertical = 4.dp))

                if (viewModel.isLoading) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = glassColors.accent)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(stringResource(R.string.loading_text), color = glassColors.textSecondary, fontSize = 14.sp)
                        }
                    }
                } else if (appFilter == AppFilter.BACKUPS && !viewModel.isMultiSelectMode) {
                    if (viewModel.backupFiles.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = glassColors.textTertiary,
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(stringResource(R.string.empty_backups_title), color = glassColors.textSecondary, fontSize = 14.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(stringResource(R.string.empty_backups_subtitle), color = glassColors.textTertiary, fontSize = 12.sp)
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = viewModel.backupFiles,
                                // Full path is unique; the same file name can
                                // exist in both the public and the private dir,
                                // and a duplicate key crashes LazyColumn.
                                key = { it.file.absolutePath }
                            ) { backupFile ->
                                BackupFileCard(
                                    backupFile = backupFile,
                                    glassColors = glassColors,
                                    onInstall = { viewModel.installBackupFile(context, backupFile) },
                                    onShare = { viewModel.shareBackupFile(context, backupFile) },
                                    onDelete = { viewModel.deleteBackupFile(context, backupFile) },
                                    installState = viewModel.getInstallState(backupFile.fileName)
                                )
                            }
                            item { Spacer(modifier = Modifier.height(16.dp)) }
                        }
                    }
                } else if (displayApps.isEmpty() && !viewModel.isMultiSelectMode) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                tint = glassColors.textTertiary,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = when {
                                    viewModel.searchQuery.isNotEmpty() -> stringResource(R.string.empty_search_result)
                                    appFilter == AppFilter.USER -> stringResource(R.string.empty_user_apps)
                                    appFilter == AppFilter.SYSTEM -> stringResource(R.string.empty_system_apps)
                                    else -> stringResource(R.string.empty_apps)
                                },
                                color = glassColors.textSecondary
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = displayApps,
                            key = { app: AppInfo -> app.packageName }
                        ) { app: AppInfo ->
                            AppCardGlass(
                                app = app,
                                backupState = backupStates[app.packageName] ?: BackupState.Idle,
                                isMultiSelectMode = viewModel.isMultiSelectMode,
                                isSelected = viewModel.isAppSelected(app.packageName),
                                onBackup = { viewModel.backupApp(context, app) },
                                onClearError = { viewModel.clearErrorState(app.packageName) },
                                onLongPress = { viewModel.enterMultiSelectMode(app.packageName) },
                                onToggleSelection = { viewModel.toggleAppSelection(app.packageName) },
                                glassColors = glassColors
                            )
                        }
                        item { Spacer(modifier = Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }
}