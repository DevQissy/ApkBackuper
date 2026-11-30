package com.devqissy.backapp.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devqissy.backapp.R
import com.devqissy.backapp.model.AppInfo
import com.devqissy.backapp.model.BackupState
import com.devqissy.backapp.ui.theme.GlassColors
import com.devqissy.backapp.util.AppIconLoader

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppCardGlass(
    app: AppInfo,
    backupState: BackupState,
    isMultiSelectMode: Boolean,
    isSelected: Boolean,
    onBackup: () -> Unit,
    onClearError: () -> Unit,
    onLongPress: () -> Unit,
    onToggleSelection: () -> Unit,
    glassColors: GlassColors,
    modifier: Modifier = Modifier
) {

    val context = LocalContext.current

    // Seed from the cache so an already-loaded icon paints on the first frame;
    // the async load only runs on a cache miss.
    var icon by remember(app.packageName) {
        mutableStateOf<ImageBitmap?>(AppIconLoader.peek(app.packageName))
    }
    LaunchedEffect(app.packageName) {
        if (icon == null) {
            icon = AppIconLoader.load(context, app.packageName)
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {
                    if (isMultiSelectMode) {
                        onToggleSelection()
                    }
                },
                onLongClick = {
                    if (!isMultiSelectMode) {
                        onLongPress()
                    }
                }
            ),
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) {
            glassColors.accent.copy(alpha = 0.2f)
        } else {
            glassColors.surfaceGlass
        },
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (isSelected) glassColors.accent.copy(alpha = 0.5f) else glassColors.borderGlass
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Image(
                    bitmap = icon!!,
                    contentDescription = null,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    glassColors.accent.copy(alpha = 0.3f),
                                    glassColors.accent.copy(alpha = 0.1f)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = app.appName.firstOrNull()?.uppercase() ?: "?",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = glassColors.accent.copy(alpha = 0.8f)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appName,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = glassColors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = app.packageName,
                    fontSize = 11.sp,
                    color = glassColors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            if (!isMultiSelectMode) {
                ActionButtonGlass(
                    backupState = backupState,
                    onBackup = onBackup,
                    onClearError = onClearError,
                    glassColors = glassColors
                )
            } else {
                if (isSelected) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = stringResource(R.string.app_selected),
                        tint = glassColors.accent,
                        modifier = Modifier.size(28.dp)
                    )
                } else {
                    Icon(
                        Icons.Default.RadioButtonUnchecked,
                        contentDescription = stringResource(R.string.app_select),
                        tint = glassColors.textTertiary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionButtonGlass(
    backupState: BackupState,
    onBackup: () -> Unit,
    onClearError: () -> Unit,
    glassColors: GlassColors
) {
    when (backupState) {
        is BackupState.Idle, is BackupState.Complete -> {
            Surface(
                modifier = Modifier.size(34.dp),
                shape = RoundedCornerShape(8.dp),
                color = glassColors.primaryGlass,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    glassColors.accent.copy(alpha = 0.3f)
                ),
                onClick = onBackup
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Backup,
                        contentDescription = stringResource(R.string.backup_action),
                        tint = glassColors.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        is BackupState.InProgress -> {
            Surface(
                modifier = Modifier.size(34.dp),
                shape = RoundedCornerShape(8.dp),
                color = glassColors.surfaceGlassLight,
                border = androidx.compose.foundation.BorderStroke(1.dp, glassColors.borderGlass)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { backupState.progress },
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp,
                        color = glassColors.accent,
                        trackColor = glassColors.surfaceGlass
                    )
                    val progressPercent = (backupState.progress * 100).toInt()
                    Text(
                        text = progressPercent.toString(),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = glassColors.textSecondary
                    )
                }
            }
        }

        is BackupState.Error -> {
            Surface(
                modifier = Modifier.size(34.dp),
                shape = RoundedCornerShape(8.dp),
                color = glassColors.errorColor.copy(alpha = 0.15f),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    glassColors.errorColor.copy(alpha = 0.3f)
                ),
                // Without this onClick the error state gets stuck on the card
                // forever — the user can't dismiss it.
                onClick = onClearError
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.error_action),
                        tint = glassColors.errorColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}