package cl.frabarz.hacam.ui.live

import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import cl.frabarz.hacam.gl.GravityLeveler
import cl.frabarz.hacam.gl.PanoRenderer
import cl.frabarz.hacam.gl.PanoTouch

private class PanoHolder {
    var view: GLSurfaceView? = null
    var renderer: PanoRenderer? = null
    var leveler: GravityLeveler? = null
    var onSurfaceReady: (Surface?) -> Unit = {}
}

@Composable
fun PanoPreview(
    uiState: LiveUiState,
    onSurfaceReady: (Surface?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val holder = remember { PanoHolder() }
    holder.onSurfaceReady = onSurfaceReady

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val view = GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(2)
                preserveEGLContextOnPause = true
            }
            val renderer = PanoRenderer(view) { surface -> holder.onSurfaceReady(surface) }
            renderer.state = renderer.state.projected(uiState.projection)
            view.setRenderer(renderer)
            view.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            PanoTouch(view, renderer).attach()
            val sensors = ctx.getSystemService(SensorManager::class.java)
            val leveler = if (sensors != null) GravityLeveler(sensors, renderer, view) else null
            leveler?.enabled = uiState.levelEnabled
            holder.view = view
            holder.renderer = renderer
            holder.leveler = leveler
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                view.onResume()
                leveler?.start()
            }
            view
        },
        update = { view ->
            holder.renderer?.let { renderer ->
                if (renderer.state.projection != uiState.projection) {
                    renderer.state = renderer.state.projected(uiState.projection)
                    view.requestRender()
                }
            }
            holder.leveler?.enabled = uiState.levelEnabled
        },
    )

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    holder.view?.onResume()
                    holder.leveler?.start()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    holder.leveler?.stop()
                    holder.view?.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            holder.leveler?.stop()
            holder.view?.queueEvent { holder.renderer?.release() }
            holder.onSurfaceReady(null)
        }
    }
}
