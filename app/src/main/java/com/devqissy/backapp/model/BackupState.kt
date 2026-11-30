package com.devqissy.backapp.model

sealed class BackupState {
    object Idle : BackupState()
    data class InProgress(val progress: Float) : BackupState()
    object Complete : BackupState()
    data class Error(val message: String) : BackupState()
}