package com.pravdatv.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.pravdatv.core.Parental
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.coroutines.resume

/**
 * everything about the kid's photo, on the device only: the exif check, the face, the age.
 * nothing here touches the network, and the photo is never written anywhere by this class.
 *
 * the face is found with ml kit's bundled model. the age needs an age-regression model in
 * assets/age_model.tflite (input: one face crop, float rgb 0..1, any square size; output: one
 * number, the age in years or 0..1 scaled to 0..116). without one, [Result.age] is null and the
 * birthdate alone decides.
 */
class AgeEstimator(private val context: Context) {
    data class Result(val faces: Int, val age: Double?)

    fun meta(uri: Uri): Parental.PhotoMeta = context.contentResolver.openInputStream(uri)!!.use { s ->
        val e = ExifInterface(s)
        Parental.PhotoMeta(
            make = e.getAttribute(ExifInterface.TAG_MAKE),
            model = e.getAttribute(ExifInterface.TAG_MODEL),
            takenAt = e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: e.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED),
            software = e.getAttribute(ExifInterface.TAG_SOFTWARE),
        )
    }

    suspend fun analyze(uri: Uri): Result = withContext(Dispatchers.Default) {
        val bmp = load(uri) ?: return@withContext Result(0, null)
        try {
            val detector = FaceDetection.getClient(
                FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE).setMinFaceSize(0.15f).build()
            )
            val faces = suspendCancellableCoroutine { cont ->
                detector.process(InputImage.fromBitmap(bmp, 0))
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resume(emptyList()) }
            }
            detector.close()
            if (faces.size != 1) return@withContext Result(faces.size, null)
            Result(1, estimate(bmp, faces[0].boundingBox))
        } finally {
            bmp.recycle()
        }
    }

    private fun estimate(bmp: Bitmap, box: Rect): Double? {
        val model = runCatching { context.assets.openFd(MODEL) }.getOrNull() ?: return null
        val buffer = model.use { fd ->
            FileInputStream(fd.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
        }
        val interpreter = Interpreter(buffer)
        try {
            val shape = interpreter.getInputTensor(0).shape() // [1, h, w, 3]
            val size = shape[1]
            // the face with a fifth around it, square
            val m = (maxOf(box.width(), box.height()) * 0.2f).toInt()
            val side = maxOf(box.width(), box.height()) + 2 * m
            val l = (box.centerX() - side / 2).coerceIn(0, maxOf(0, bmp.width - 1))
            val t = (box.centerY() - side / 2).coerceIn(0, maxOf(0, bmp.height - 1))
            val crop = Bitmap.createBitmap(bmp, l, t, minOf(side, bmp.width - l), minOf(side, bmp.height - t))
            val scaled = Bitmap.createScaledBitmap(crop, size, size, true)
            val input = ByteBuffer.allocateDirect(4 * size * size * 3).order(ByteOrder.nativeOrder())
            val px = IntArray(size * size)
            scaled.getPixels(px, 0, size, 0, 0, size, size)
            for (c in px) {
                input.putFloat(((c shr 16) and 0xff) / 255f)
                input.putFloat(((c shr 8) and 0xff) / 255f)
                input.putFloat((c and 0xff) / 255f)
            }
            if (scaled != crop) scaled.recycle()
            if (crop != bmp) crop.recycle()
            val out = Array(1) { FloatArray(1) }
            interpreter.run(input, out)
            val v = out[0][0].toDouble()
            return if (v <= 1.5) v * 116 else v
        } finally {
            interpreter.close()
        }
    }

    /** decodes at most ~1600 px and turns it upright by its exif orientation */
    private fun load(uri: Uri): Bitmap? {
        val cr = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val rot = cr.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
        if (rot == 0) return bmp
        val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
        if (r != bmp) bmp.recycle()
        return r
    }

    companion object {
        const val MODEL = "age_model.tflite"
        fun hasModel(context: Context) = runCatching { context.assets.openFd(MODEL).close(); true }.getOrDefault(false)
    }
}
