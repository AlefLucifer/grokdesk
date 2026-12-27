package ir.morvarid.desk

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import ir.morvarid.desk.data.seed.Seeder
import ir.morvarid.desk.notify.ReminderReceiver
import ir.morvarid.desk.notify.ScoutService
import ir.morvarid.desk.ui.theme.MorvaridAppRoot
import ir.morvarid.desk.ui.theme.MorvaridTheme
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {

    private var startScout by mutableStateOf(true)

    private val permissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (startScout && result.values.any { it }) {
            ScoutService.start(this)
            ReminderReceiver.scheduleReminders(this, intervalMin = 5)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as MorvaridApp).container
        setContent {
            MorvaridAppRoot(container = container)
        }
        requestRuntimePermissions()
    }

    private fun requestRuntimePermissions() {
        val wanted = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) wanted += Manifest.permission.POST_NOTIFICATIONS
        }
        if (Build.VERSION.SDK_INT >= 31) {
            if (!android.provider.Settings.canDrawOverlays(this)) {
                // The bubble needs an explicit user grant; the app still works without it.
                runCatching {
                    startActivity(
                        android.content.Intent(
                            android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            android.net.Uri.parse("package:$packageName")
                        )
                    )
                }
            }
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) wanted += Manifest.permission.READ_PHONE_STATE

        if (wanted.isNotEmpty()) {
            permissions.launch(wanted.toTypedArray())
        } else {
            startScout = true
            ScoutService.start(this)
            ReminderReceiver.scheduleReminders(this, intervalMin = 5)
        }
    }
}
