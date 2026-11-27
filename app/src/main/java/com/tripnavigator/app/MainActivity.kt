package com.tripnavigator.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.tripnavigator.app.ui.AppNav
import com.tripnavigator.app.ui.ExternalRequest
import com.tripnavigator.app.ui.theme.TripNavigatorTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val requests = MutableStateFlow<ExternalRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            TripNavigatorTheme {
                val request by requests.collectAsStateWithLifecycle()
                AppNav(request, onRequestHandled = { requests.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** A plan shared or opened from another app, or a tap on a trip notification. */
    private fun handle(intent: Intent?) {
        intent ?: return
        val tripId = intent.getLongExtra(EXTRA_TRIP_ID, -1)
        if (tripId > 0) {
            requests.value = ExternalRequest.Trip(tripId)
            return
        }
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            else -> null
        }
        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (uri == null && sharedText.isNullOrBlank()) return

        lifecycleScope.launch {
            runCatching {
                if (uri != null) container.planLoader.load(uri)
                else container.planLoader.fromSharedText(sharedText!!, intent.getStringExtra(Intent.EXTRA_SUBJECT))
            }.onSuccess {
                container.importSession.start(it)
                requests.value = ExternalRequest.Review
            }.onFailure {
                Toast.makeText(this@MainActivity, it.message ?: "Couldn't read the plan", Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        const val EXTRA_TRIP_ID = "tripId"
    }
}
