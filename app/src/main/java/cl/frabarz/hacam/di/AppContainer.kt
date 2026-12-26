package cl.frabarz.hacam.di

import android.content.Context
import cl.frabarz.hacam.camera.CameraSession
import cl.frabarz.hacam.camera.RustCameraEngine
import cl.frabarz.hacam.location.AndroidLocationSource
import cl.frabarz.hacam.location.LocationSource
import cl.frabarz.hacam.media.AndroidMediaSink
import cl.frabarz.hacam.media.MediaSink
import cl.frabarz.hacam.prefs.CapturePreferences
import cl.frabarz.hacam.prefs.SharedCapturePreferences
import cl.frabarz.hacam.video.MediaMuxerVideoRecorder
import cl.frabarz.hacam.video.VideoRecorderFactory
import java.io.File
import cl.frabarz.hacam.usb.UsbAccess
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher

interface AppContainer {
    val cameraSession: CameraSession
    val usbAccess: UsbAccess
    val mediaSink: MediaSink
    val videoRecorderFactory: VideoRecorderFactory
    val createRecordingFile: () -> File
    val capturePreferences: CapturePreferences
    val locationSource: LocationSource
}

interface AppContainerProvider {
    val container: AppContainer
}

class DefaultAppContainer(context: Context) : AppContainer {
    private val cameraDispatcher = Executors.newSingleThreadExecutor { thread ->
        Thread(thread, "hacam-camera").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = RustCameraEngine()
    override val cameraSession: CameraSession = CameraSession(engine, appScope, cameraDispatcher)
    override val usbAccess: UsbAccess = UsbAccess(context.applicationContext)
    override val mediaSink: MediaSink = AndroidMediaSink(context.applicationContext)
    override val videoRecorderFactory: VideoRecorderFactory = VideoRecorderFactory { MediaMuxerVideoRecorder(it) }
    override val createRecordingFile: () -> File = {
        File(context.applicationContext.cacheDir, "recording-${System.currentTimeMillis()}.mp4")
    }
    override val capturePreferences: CapturePreferences =
        SharedCapturePreferences(context.applicationContext)
    override val locationSource: LocationSource =
        AndroidLocationSource(context.applicationContext)
}
