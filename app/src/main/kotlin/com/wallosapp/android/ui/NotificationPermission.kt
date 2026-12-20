package com.wallosapp.android.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.wallosapp.android.canNotify

class NotificationPermission(val granted: Boolean, val request: () -> Unit)

private fun openNotificationSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
    )
}

/**
 * [fallBackToSettings]: open the system page when it will not ask any more,
 * for a button the person pressed to get notifications.
 */
@Composable
fun rememberNotificationPermission(fallBackToSettings: Boolean = false): NotificationPermission {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(canNotify(context)) }
    // It may have changed in the system settings.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = canNotify(context) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = canNotify(context)
        if (!granted && fallBackToSettings) openNotificationSettings(context)
    }
    return NotificationPermission(granted) {
        if (granted) return@NotificationPermission
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (fallBackToSettings) {
            openNotificationSettings(context)
        }
    }
}
