package app.filesetu.core

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Verifies the user via the Android device screen lock (PIN / Pattern / Password).
 * If no screen lock is configured on the device, runs the guarded action directly.
 */
@Composable
fun rememberDeviceAuthGuard(): (title: String, subtitle: String, onSuccess: () -> Unit) -> Unit {
    val ctx = LocalContext.current
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val action = pendingAction
        pendingAction = null
        if (result.resultCode == Activity.RESULT_OK) {
            action?.invoke()
        }
    }

    return remember(ctx) {
        { title, subtitle, onSuccess ->
            val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            if (km == null || !km.isDeviceSecure) {
                onSuccess()
            } else {
                @Suppress("DEPRECATION")
                val intent: Intent? = km.createConfirmDeviceCredentialIntent(title, subtitle)
                if (intent == null) {
                    onSuccess()
                } else {
                    pendingAction = onSuccess
                    launcher.launch(intent)
                }
            }
        }
    }
}
