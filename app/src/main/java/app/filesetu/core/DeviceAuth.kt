package app.filesetu.core

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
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
 * - When a screen lock is configured, strictly requires [Activity.RESULT_OK] before running [onSuccess].
 * - Never silently bypasses verification if launching the system credential prompt fails.
 */
@Composable
fun rememberDeviceAuthGuard(): (title: String, subtitle: String, onSuccess: () -> Unit) -> Unit {
    val ctx = LocalContext.current
    val lang = LocalLang.current
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val action = pendingAction
        pendingAction = null
        if (result.resultCode == Activity.RESULT_OK) {
            action?.invoke()
        } else if (action != null) {
            Toast.makeText(
                ctx,
                trFor(lang, "फ़ोन PIN सत्यापन रद्द किया गया", "Phone PIN verification cancelled"),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    return remember(ctx, lang) {
        { title, subtitle, onSuccess ->
            val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            if (km == null || !km.isDeviceSecure) {
                onSuccess()
            } else {
                @Suppress("DEPRECATION")
                val intent: Intent? = km.createConfirmDeviceCredentialIntent(title, subtitle)
                if (intent == null) {
                    Toast.makeText(
                        ctx,
                        trFor(
                            lang,
                            "फ़ोन स्क्रीन लॉक सत्यापन उपलब्ध नहीं हो सका।",
                            "Could not open phone screen lock verification.",
                        ),
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    pendingAction = onSuccess
                    runCatching { launcher.launch(intent) }.onFailure {
                        pendingAction = null
                        Toast.makeText(
                            ctx,
                            trFor(
                                lang,
                                "फ़ोन स्क्रीन लॉक खोलने में त्रुटि हुई।",
                                "Failed to launch phone screen lock prompt.",
                            ),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }
    }
}
