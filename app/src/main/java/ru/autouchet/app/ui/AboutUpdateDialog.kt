package ru.autouchet.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ru.autouchet.app.update.UpdateInfo
import ru.autouchet.app.update.UpdateState

/**
 * Окно «О программе»: версия, кнопка «Обновить», подпись автора.
 * В зависимости от состояния показывает проверку, предложение обновиться,
 * загрузку или кнопку «Установить».
 */
@Composable
fun AboutUpdateDialog(
    currentVersion: String,
    state: UpdateState,
    onDismiss: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (state) {
                    is UpdateState.Available -> AvailableContent(
                        info = state.info,
                        currentVersion = currentVersion,
                        onDownloadUpdate = onDownloadUpdate,
                        onDismiss = onDismiss
                    )

                    is UpdateState.Downloading -> DownloadingContent(
                        state = state,
                        onCancel = onDismiss
                    )

                    is UpdateState.ReadyToInstall -> ReadyContent(
                        info = state.info,
                        needsPermission = false,
                        onInstallUpdate = onInstallUpdate,
                        onDismiss = onDismiss
                    )

                    is UpdateState.NeedsInstallPermission -> ReadyContent(
                        info = state.info,
                        needsPermission = true,
                        onInstallUpdate = onInstallUpdate,
                        onDismiss = onDismiss
                    )

                    else -> AboutContent(
                        currentVersion = currentVersion,
                        state = state,
                        onCheckUpdates = onCheckUpdates
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutContent(
    currentVersion: String,
    state: UpdateState,
    onCheckUpdates: () -> Unit
) {
    val checking = state is UpdateState.Checking
    IconBadge(icon = Icons.Default.DirectionsCar)
    Spacer(Modifier.height(10.dp))
    Text(
        text = "АвтоУчёт",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold
    )
    Spacer(Modifier.height(2.dp))
    Text(
        text = "Версия $currentVersion",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(20.dp))
    Button(
        onClick = onCheckUpdates,
        enabled = !checking,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.primaryContainer,
            disabledContentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        if (checking) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Проверяем обновления…",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        } else {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Обновить",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
    when (state) {
        is UpdateState.UpToDate -> StatusNote(
            icon = Icons.Default.CheckCircle,
            text = "У вас последняя версия",
            tint = MaterialTheme.colorScheme.tertiary
        )

        is UpdateState.Failed -> StatusNote(
            icon = Icons.Default.ErrorOutline,
            text = state.message,
            tint = MaterialTheme.colorScheme.error
        )

        else -> Unit
    }
    SignatureFooter()
}

@Composable
private fun AvailableContent(
    info: UpdateInfo,
    currentVersion: String,
    onDownloadUpdate: () -> Unit,
    onDismiss: () -> Unit
) {
    IconBadge(icon = Icons.Default.Download)
    Spacer(Modifier.height(12.dp))
    Text(
        text = "Доступно обновление",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = "Версия ${info.version}",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(4.dp))
    Text(
        text = "У вас установлена версия $currentVersion. Обновить приложение до новой версии?",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(20.dp))
    Button(
        onClick = onDownloadUpdate,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = RoundedCornerShape(14.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Download,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Обновить",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
    Spacer(Modifier.height(4.dp))
    TextButton(onClick = onDismiss) { Text("Позже") }
    SignatureFooter()
}

@Composable
private fun DownloadingContent(
    state: UpdateState.Downloading,
    onCancel: () -> Unit
) {
    IconBadge(icon = Icons.Default.Download)
    Spacer(Modifier.height(12.dp))
    Text(
        text = "Загрузка обновления",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(6.dp))
    Text(
        text = "Версия ${state.info.version}",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(20.dp))
    val progressModifier = Modifier
        .fillMaxWidth()
        .height(8.dp)
        .clip(RoundedCornerShape(50))
    if (state.progress > 0) {
        LinearProgressIndicator(
            progress = { state.progress / 100f },
            modifier = progressModifier,
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    } else {
        LinearProgressIndicator(
            modifier = progressModifier,
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
    Spacer(Modifier.height(10.dp))
    Text(
        text = if (state.progress > 0) "${state.progress}%" else "Подготовка…",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold
    )
    Spacer(Modifier.height(16.dp))
    TextButton(onClick = onCancel) { Text("Отмена") }
    SignatureFooter()
}

@Composable
private fun ReadyContent(
    info: UpdateInfo,
    needsPermission: Boolean,
    onInstallUpdate: () -> Unit,
    onDismiss: () -> Unit
) {
    IconBadge(
        icon = Icons.Default.CheckCircle,
        container = MaterialTheme.colorScheme.tertiaryContainer,
        tint = MaterialTheme.colorScheme.onTertiaryContainer
    )
    Spacer(Modifier.height(12.dp))
    Text(
        text = "Обновление загружено",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = "Версия ${info.version} скачана. Нажмите «Установить», чтобы завершить обновление.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )
    if (needsPermission) {
        Spacer(Modifier.height(16.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Text(
                text = "Разрешите установку приложений из этого источника в настройках, затем вернитесь и нажмите «Установить».",
                modifier = Modifier.padding(12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
    Spacer(Modifier.height(20.dp))
    Button(
        onClick = onInstallUpdate,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = RoundedCornerShape(14.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Download,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Установить",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
    Spacer(Modifier.height(4.dp))
    TextButton(onClick = onDismiss) { Text("Позже") }
    SignatureFooter()
}

@Composable
private fun IconBadge(
    icon: ImageVector,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    tint: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Surface(
        modifier = Modifier.size(64.dp),
        shape = CircleShape,
        color = container
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(30.dp)
            )
        }
    }
}

@Composable
private fun StatusNote(
    icon: ImageVector,
    text: String,
    tint: Color
) {
    Spacer(Modifier.height(12.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SignatureFooter() {
    Spacer(Modifier.height(20.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f))
    Spacer(Modifier.height(12.dp))
    Text(
        text = "by AlexKam",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
