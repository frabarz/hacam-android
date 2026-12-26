package cl.frabarz.hacam

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import cl.frabarz.hacam.di.AppContainerProvider
import cl.frabarz.hacam.ui.live.LiveScreen
import cl.frabarz.hacam.ui.live.LiveViewModel
import cl.frabarz.hacam.ui.live.LiveViewModelFactory
import cl.frabarz.hacam.ui.theme.HaCamTheme
import cl.frabarz.hacam.usb.UsbEvent
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container by lazy { (application as AppContainerProvider).container }
    private val viewModel: LiveViewModel by viewModels {
        LiveViewModelFactory(container.cameraSession)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.onCameraChanged(container.usbAccess.findCamera() != null)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.usbAccess.events.collect { event ->
                    when (event) {
                        is UsbEvent.Attached -> {
                            viewModel.onCameraChanged(true)
                            connectIfPermitted()
                        }
                        is UsbEvent.Detached -> {
                            viewModel.onCameraChanged(false)
                            viewModel.disconnect()
                        }
                        is UsbEvent.PermissionResult -> {
                            if (event.granted) viewModel.connect(container.usbAccess.open(event.device))
                            else viewModel.onPermissionDenied()
                        }
                    }
                }
            }
        }

        setContent {
            HaCamTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val uiState by viewModel.state.collectAsStateWithLifecycle()
                    LiveScreen(
                        uiState = uiState,
                        onConnect = { connectOrRequest() },
                        onDisconnect = { viewModel.disconnect() },
                        onSurfaceReady = viewModel::onSurfaceReady,
                        onStartLive = { viewModel.startLive() },
                        onCycleResolution = viewModel::cycleResolution,
                        onCycleProjection = viewModel::cycleProjection,
                        onToggleLeveling = viewModel::toggleLeveling,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.onCameraChanged(container.usbAccess.findCamera() != null)
        connectIfPermitted()
    }

    override fun onStart() {
        super.onStart()
        container.usbAccess.register()
    }

    override fun onStop() {
        container.usbAccess.unregister()
        super.onStop()
    }

    override fun onDestroy() {
        viewModel.shutdown()
        super.onDestroy()
    }

    private fun connectOrRequest() {
        val device = container.usbAccess.findCamera()
        if (device == null) {
            viewModel.onCameraChanged(false)
            return
        }
        viewModel.onCameraChanged(true)
        if (container.usbAccess.hasPermission(device)) {
            viewModel.connect(container.usbAccess.open(device))
        } else {
            container.usbAccess.requestPermission(device)
        }
    }

    private fun connectIfPermitted() {
        val device = container.usbAccess.findCamera() ?: return
        if (container.usbAccess.hasPermission(device)) {
            viewModel.connect(container.usbAccess.open(device))
        }
    }
}
