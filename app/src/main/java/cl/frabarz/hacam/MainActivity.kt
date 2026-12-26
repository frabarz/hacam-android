package cl.frabarz.hacam

import android.Manifest
import android.graphics.Color
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import android.view.Surface
import cl.frabarz.hacam.camera.PhotoOrientation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.content.ContextCompat
import cl.frabarz.hacam.di.AppContainerProvider
import cl.frabarz.hacam.media.MediaViewer
import cl.frabarz.hacam.orientation.PortraitOrientation
import cl.frabarz.hacam.orientation.PortraitOrientationSensor
import cl.frabarz.hacam.ui.live.LiveScreen
import cl.frabarz.hacam.ui.live.LiveViewModel
import cl.frabarz.hacam.ui.live.LiveViewModelFactory
import cl.frabarz.hacam.ui.settings.SettingsScreen
import cl.frabarz.hacam.ui.settings.SettingsViewModel
import cl.frabarz.hacam.ui.settings.SettingsViewModelFactory
import cl.frabarz.hacam.ui.theme.HaCamTheme
import cl.frabarz.hacam.usb.UsbEvent
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container by lazy { (application as AppContainerProvider).container }
    private val portraitOrientationSensor by lazy {
        PortraitOrientationSensor(this) { orientation ->
            requestedOrientation = orientation.requestedOrientation()
        }
    }
    private val viewModel: LiveViewModel by viewModels {
        LiveViewModelFactory(
            container.cameraSession,
            mediaSink = container.mediaSink,
            recorderFactory = container.videoRecorderFactory,
            createRecordingFile = container.createRecordingFile,
            capturePreferences = container.capturePreferences,
            locationSource = container.locationSource,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = PortraitOrientation.NORMAL.requestedOrientation()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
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
                    val view = LocalView.current
                    val context = LocalContext.current
                    val recordPermission = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestPermission(),
                    ) { granted -> viewModel.toggleRecording(granted) }
                    var showSettings by rememberSaveable { mutableStateOf(false) }
                    if (showSettings) {
                        val settingsViewModel: SettingsViewModel = viewModel(
                            factory = SettingsViewModelFactory(
                                container.cameraSession,
                                container.capturePreferences,
                            ),
                        )
                        val settingsState by settingsViewModel.state.collectAsStateWithLifecycle()
                        val locationPermission = rememberLauncherForActivityResult(
                            ActivityResultContracts.RequestMultiplePermissions(),
                        ) { grants ->
                            val fine = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true
                            val coarse = grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
                            if (fine || coarse) {
                                settingsViewModel.setSaveLocation(true)
                            } else {
                                settingsViewModel.reportLocationPermissionDenied()
                            }
                        }
                        LaunchedEffect(Unit) { settingsViewModel.load() }
                        SettingsScreen(
                            uiState = settingsState,
                            onSettingChange = settingsViewModel::update,
                            onPhotosPerShutterChange = settingsViewModel::setPhotosPerShutter,
                            onSaveLocationChange = { enabled ->
                                when {
                                    !enabled -> settingsViewModel.setSaveLocation(false)
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                    ) == PackageManager.PERMISSION_GRANTED ||
                                        ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                        ) == PackageManager.PERMISSION_GRANTED ->
                                        settingsViewModel.setSaveLocation(true)
                                    else -> locationPermission.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                        ),
                                    )
                                }
                            },
                            onSyncTime = settingsViewModel::syncTime,
                            onPowerOff = {
                                showSettings = false
                                viewModel.powerOff()
                            },
                            onBack = { showSettings = false },
                        )
                    } else {
                        LiveScreen(
                            uiState = uiState,
                            onConnect = { connectOrRequest() },
                            onSurfaceReady = viewModel::onSurfaceReady,
                            onStartLive = { viewModel.startLive() },
                            onCycleResolution = viewModel::cycleResolution,
                            onCycleProjection = viewModel::cycleProjection,
                            onToggleLeveling = viewModel::toggleLeveling,
                            onCapturePhoto = {
                                val rotation = view.display?.rotation ?: Surface.ROTATION_0
                                viewModel.capturePhoto(PhotoOrientation.fromDisplayRotation(rotation))
                            },
                            onToggleRecording = {
                                if (uiState.isRecording ||
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                ) {
                                    viewModel.toggleRecording(true)
                                } else {
                                    recordPermission.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            onOpenSettings = { showSettings = true },
                            onCycleTimer = viewModel::cycleTimer,
                            onCancelCountdown = viewModel::cancelCountdown,
                            onViewSaved = { saved ->
                                try {
                                    startActivity(MediaViewer.intent(saved))
                                } catch (e: ActivityNotFoundException) {
                                    viewModel.openFailed()
                                }
                            },
                            onDismissMessage = viewModel::dismissMessage,
                        )
                    }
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

    override fun onResume() {
        super.onResume()
        portraitOrientationSensor.start()
    }

    override fun onPause() {
        portraitOrientationSensor.stop()
        super.onPause()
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
