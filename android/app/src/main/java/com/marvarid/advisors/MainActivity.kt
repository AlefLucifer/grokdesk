package com.marvarid.advisors

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import com.marvarid.advisors.notify.DeepLink
import com.marvarid.advisors.notify.Notifications
import com.marvarid.advisors.notify.OpenKind
import com.marvarid.advisors.notify.OpenTarget
import com.marvarid.advisors.ui.MarvaridTheme
import com.marvarid.advisors.ui.Root
import com.marvarid.advisors.work.MonitorWorker

class MainActivity : ComponentActivity() {

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* the app works without it; alerts simply stay silent */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as MarvaridApp
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        MonitorWorker.schedule(this)
        handleIntent(intent)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MarvaridTheme {
                    Root(repo = app.repository, auth = app.auth)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val id = intent?.getStringExtra(Notifications.EXTRA_ID) ?: return
        val kind = runCatching { OpenKind.valueOf(intent.getStringExtra(Notifications.EXTRA_KIND).orEmpty()) }
            .getOrNull() ?: return
        DeepLink.post(OpenTarget(kind, id))
        intent.removeExtra(Notifications.EXTRA_ID)
    }
}
