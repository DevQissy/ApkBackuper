package com.devqissy.backapp.ui

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devqissy.backapp.R
import com.devqissy.backapp.model.BackupFileInfo
import com.devqissy.backapp.ui.theme.GlassColors
import com.devqissy.backapp.viewmodel.InstallState

@Composable
fun BackupFileCard(
    backupFile: BackupFileInfo,
    glassColors: GlassColors,
    onInstall: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    installState: InstallState,
    modifier: Modifier = Modifier
) {
    var showDeleteDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = glassColors.surfaceGlass,
        border = androidx.compose.foundation.BorderStroke(1.dp, glassColors.borderGlass)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (installState is InstallState.Installing || installState is InstallState.Preparing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(42.dp),
                        strokeWidth = 3.dp,
                        color = glassColors.accent
                    )
                } else {
                    val accentColor = when (installState) {
                        is InstallState.Error -> glassColors.errorColor
                        is InstallState.Success -> glassColors.successColor
                        else -> glassColors.accent
                    }
                    Surface(
                        modifier = Modifier.size(42.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = accentColor.copy(alpha = 0.15f)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when (installState) {
                                    is InstallState.Error -> Icons.Default.ErrorOutline
                                    is InstallState.Success -> Icons.Default.CheckCircle
                                    else -> Icons.Default.Inventory2
                                },
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = backupFile.appName,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = glassColors.textPrimary,
                            maxLines = 1,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        if (backupFile.isSplitArchive) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = glassColors.accent.copy(alpha = 0.15f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    glassColors.accent.copy(alpha = 0.3f)
                                )
                            ) {
                                Text(
                                    text = stringResource(R.string.badge_split),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = glassColors.accent,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    when (installState) {
                        is InstallState.Preparing -> {
                            Text(
                                text = installState.message,
                                fontSize = 11.sp,
                                color = glassColors.accent
                            )
                        }
                        is InstallState.Installing -> {
                            Text(
                                text = installState.currentFile,
                                fontSize = 11.sp,
                                color = glassColors.accent
                            )
                        }
                        is InstallState.Success -> {
                            Text(
                                text = installState.message,
                                fontSize = 11.sp,
                                color = glassColors.successColor,
                                maxLines = 1
                            )
                        }
                        is InstallState.Error -> {
                            Text(
                                text = installState.message,
                                fontSize = 11.sp,
                                color = glassColors.errorColor,
                                maxLines = 2
                            )
                        }
                        else -> {
                            Text(
                                text = stringResource(
                                    R.string.version_format,
                                    backupFile.versionName,
                                    formatFileSize(backupFile.fileSize, context)
                                ),
                                fontSize = 11.sp,
                                color = glassColors.textTertiary,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (installState !is InstallState.Installing && installState !is InstallState.Preparing) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.size(34.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = glassColors.primaryGlass,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                glassColors.accent.copy(alpha = 0.3f)
                            ),
                            onClick = onInstall
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.InstallMobile,
                                    contentDescription = stringResource(R.string.install_action),
                                    tint = glassColors.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier.size(34.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = glassColors.successColor.copy(alpha = 0.15f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                glassColors.successColor.copy(alpha = 0.3f)
                            ),
                            onClick = onShare
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Share,
                                    contentDescription = stringResource(R.string.share_action),
                                    tint = glassColors.successColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier.size(34.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = glassColors.errorColor.copy(alpha = 0.15f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                glassColors.errorColor.copy(alpha = 0.3f)
                            ),
                            onClick = { showDeleteDialog = true }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = stringResource(R.string.delete_action),
                                    tint = glassColors.errorColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (installState is InstallState.Installing) {
                LinearProgressIndicator(
                    progress = { installState.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    color = glassColors.accent,
                    trackColor = glassColors.surfaceGlassLight
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = {
                Text(
                    stringResource(R.string.delete_dialog_title),
                    color = glassColors.textPrimary
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.delete_dialog_message, backupFile.appName),
                    color = glassColors.textSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    onDelete()
                }) {
                    Text(
                        stringResource(R.string.delete_confirm),
                        color = glassColors.errorColor
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(
                        stringResource(R.string.delete_cancel),
                        color = glassColors.textSecondary
                    )
                }
            },
            containerColor = glassColors.surfaceGlass.copy(alpha = 1f)
        )
    }
}

private fun formatFileSize(size: Long, context: Context): String {
    return Formatter.formatFileSize(context, size)
}