package com.fluffball.sim.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** holds the bound ImageCapture use case so the pet can grab frames from the preview's camera. */
class PetCamera {
    var imageCapture: ImageCapture? by mutableStateOf(null)
        internal set

    val ready: Boolean get() = imageCapture != null

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()

    suspend fun capture(): Bitmap {
        val ic = imageCapture ?: throw IllegalStateException("the camera isn't ready yet")
        return suspendCancellableCoroutine { cont ->
            ic.takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val bmp = image.toBitmap()
                        val rot = image.imageInfo.rotationDegrees
                        val out = if (rot != 0) {
                            val m = Matrix().apply { postRotate(rot.toFloat()) }
                            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also {
                                if (it !== bmp) bmp.recycle()
                            }
                        } else bmp
                        if (cont.isActive) cont.resume(out) else out.recycle()
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(e)
                    } catch (e: OutOfMemoryError) {
                        if (cont.isActive) cont.resumeWithException(IllegalStateException("not enough memory for the frame"))
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    if (cont.isActive) cont.resumeWithException(IllegalStateException(exception.message ?: "capture failed"))
                }
            })
        }
    }

    fun shutdown() = executor.shutdown()
}

@Composable
fun CameraPreview(
    petCamera: PetCamera,
    useFront: Boolean,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val errorCb by rememberUpdatedState(onError)
    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    DisposableEffect(useFront, owner) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var disposed = false
        future.addListener({
            if (disposed) return@addListener
            try {
                val p = future.get()
                provider = p
                val wanted = if (useFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val other = if (useFront) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                val selector = when {
                    hasCamera(p, wanted) -> wanted
                    hasCamera(p, other) -> other
                    else -> {
                        errorCb("no camera found on this device")
                        return@addListener
                    }
                }
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
                            )
                            .build()
                    )
                    .build()
                p.unbindAll()
                p.bindToLifecycle(owner, selector, preview, capture)
                petCamera.imageCapture = capture
            } catch (e: Exception) {
                petCamera.imageCapture = null
                errorCb("couldn't start the camera: ${e.message ?: "unknown error"}")
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            disposed = true
            petCamera.imageCapture = null
            try {
                provider?.unbindAll()
            } catch (_: Exception) {
            }
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

private fun hasCamera(p: ProcessCameraProvider, s: CameraSelector): Boolean =
    try {
        p.hasCamera(s)
    } catch (_: Exception) {
        false
    }

fun Context.findActivity(): android.app.Activity? {
    var c: Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}
