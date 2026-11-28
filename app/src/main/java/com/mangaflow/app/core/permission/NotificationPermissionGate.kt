package com.mangaflow.app.core.permission

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.content.ContextCompat

/**
 * Whether background download notifications may be shown. Always true below Android 13,
 * where `POST_NOTIFICATIONS` is not a runtime permission.
 */
fun isNotificationPermissionGranted(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

/**
 * Gate that only lets a download-starting action run once notifications are permitted.
 * When denied, a rationale dialog offers a shortcut to the app notification settings.
 */
class NotificationPermissionGate internal constructor(
    private val isGranted: () -> Boolean,
    private val requestPermission: () -> Unit,
    private val setPending: (() -> Unit)?.() -> Unit
) {
    fun run(action: () -> Unit) {
        if (isGranted()) {
            action()
        } else {
            setPending.invoke(action)
            requestPermission()
        }
    }
}

@Composable
fun rememberNotificationPermissionGate(): NotificationPermissionGate {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showDenied by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pending
        pending = null
        if (granted && action != null) {
            action()
        } else if (!granted) {
            showDenied = true
        }
    }

    if (showDenied) {
        AlertDialog(
            onDismissRequest = { showDenied = false },
            modifier = Modifier.testTag("notification_permission_denied_dialog"),
            title = { Text(text = "Notification permission required") },
            text = {
                Text(
                    text = "Downloads run in the background and show their progress in a notification. " +
                        "Allow notifications for MangaFlow to start downloading."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDenied = false
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                    modifier = Modifier.testTag("notification_permission_open_settings_button")
                ) { Text(text = "Open Settings") }
            },
            dismissButton = {
                TextButton(onClick = { showDenied = false }) { Text(text = "Not now") }
            }
        )
    }

    return remember(context) {
        NotificationPermissionGate(
            isGranted = { isNotificationPermissionGranted(context) },
            requestPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            setPending = { pending = this }
        )
    }
}
