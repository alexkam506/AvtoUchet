package ru.autouchet.app.update

import java.io.File

/** Состояние окна «О программе» и процесса обновления. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val latestVersion: String) : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Int) : UpdateState
    data class ReadyToInstall(val info: UpdateInfo, val file: File) : UpdateState
    data class NeedsInstallPermission(val info: UpdateInfo, val file: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}
